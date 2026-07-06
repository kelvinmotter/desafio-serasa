# Plan: relatorios

Referência: `specs/relatorios/spec.md`. Stack fixada pela constitution (`.claude/rules/tech-stack.md`).
As três agregações são **puramente de leitura** sobre tabelas já existentes (`weighing_record`,
`transport_transaction`, `branch`, `grain_type`, `supplier`) — sem entidade nova, sem migration, sem
escrita. Este plano fecha onde a query mora, o formato de saída e a validação de parâmetros.

## Abordagens consideradas (onde mora a agregação)

### Opção A: Reaproveitar `WeighingRecordRepository` (módulo `transaction`), como fez `precificacao`
- Prós: reutiliza o padrão já validado (`sumNetWeightByGrainTypeAndBranch`); um único repositório de
  agregação sobre `WeighingRecord`.
- Contras: `relatorios` precisaria depender de método público em `transaction`, e as queries de
  relatório fazem *join* com `Branch`/`GrainType`/`Supplier` (para nomes) que `transaction` hoje não
  conhece — misturaria responsabilidade de "estoque para precificação" com "leitura administrativa
  agregada", inflando um repositório que não é dono desse conceito.

### Opção B: Repositório próprio em `relatorios/repository`, JPQL cross-entity com projeções (ESCOLHIDA)
- Prós: `relatorios` é uma feature de leitura administrativa, dona do seu próprio contrato de saída;
  isola queries que juntam `WeighingRecord` + `TransportTransaction` + cadastro (nome) sem forçar
  `transaction`/`registration` a saber de "relatório". Segue o mesmo estilo JPQL multi-entidade (`from
  A a, B b where a.x = b.id`) já usado em `WeighingRecordRepository`, só que com mais um `join`
  implícito para o nome do cadastro. Projeções por interface (`getX()`), como `GrainAvailability`
  já existente — evita o risco de `avg()` não casar tipo com constructor expression.
- Contras: replica o padrão de filtro `FINISHED` + `deletedAt is null` já usado em `transaction`
  (aceito: são só 3 queries, e manter o filtro visível localmente documenta a decisão de negócio em
  cada relatório, em vez de escondê-la atrás de um método genérico).

## Decisão
Opção B. Repositório único `ReportRepository` (interface `Repository<WeighingRecord, Long>` — sem
CRUD, só as 3 consultas), cada uma com sua projeção por interface, no pacote `relatorios/repository`.
`ReportService` orquestra validação de parâmetros e conversão para os records de saída (arredondamento
de margem/preço, numeração do ranking); `ReportController` expõe os 3 `GET`.

## Modelo de dados
Nenhuma migration nova. As três consultas leem apenas colunas já existentes:
- `weighing_volume-by-branch`: `Branch.id/name`, `TransportTransaction.branchId/status/deletedAt`,
  `WeighingRecord.transportTransactionId/netWeight/weighedAt/deletedAt`.
- `average-margin-by-grain`: `GrainType.id/name`, `TransportTransaction.grainTypeId` (via
  `WeighingRecord.grainTypeId`, que já é o snapshot imutável do grão — não precisa juntar
  `TransportTransaction` pelo grão), `WeighingRecord.appliedMarginPercent/sellingPricePerTon`.
- `supplier-ranking`: `Supplier.id/name`, `TransportTransaction.supplierId/status/deletedAt`,
  `WeighingRecord.transportTransactionId/netWeight`.

## Fluxo (camadas)
1. **Controller** (`relatorios/controller/ReportController`) — 3 `@GetMapping` sob `/reports`:
   `/weighing-volume`, `/average-margin-by-grain`, `/supplier-ranking`. `@RequestParam(required =
   false)` para `startDate`/`endDate` (`Instant`, conversão nativa do Spring Boot) e `limit`
   (`Integer`). Sem lógica de negócio; delega ao service.
2. **Service** (`relatorios/service/ReportService`) — `@Transactional(readOnly = true)`:
   - Valida `startDate <= endDate` quando ambos presentes; senão `UnprocessableEntityException` (422,
     já mapeada no `GlobalExceptionHandler` — reaproveita o vocabulário de erro existente, sem exceção
     nova).
   - Valida `limit == null || limit > 0`; senão 422 (mesma exceção).
   - Chama o `ReportRepository`, mapeia as projeções para os records de saída, arredondando
     `averageMarginPercent`/`averageSellingPricePerTon` para escala 2 HALF_UP (consistente com
     `loadCost`/`sellingPricePerTon` já persistidos nessa escala).
   - No ranking, aplica `limit` (corta a lista já ordenada pelo repositório) e numera `position`
     (1-based) na iteração — não delega `LIMIT`/paginação ao banco para manter a numeração e o corte
     num único lugar auditável (volume esperado de fornecedores é pequeno; sem custo real).
3. **Repository** (`relatorios/repository/ReportRepository`) — só query, 3 métodos + 3 projeções
   aninhadas (`WeighingVolumeByBranch`, `AverageMarginByGrain`, `SupplierVolume`), no padrão já usado
   em `WeighingRecordRepository.GrainAvailability`.

### Queries (JPQL)
```
-- weighingVolumeByBranch
select b.id as branchId, b.name as branchName,
       count(w.id) as weighingCount, coalesce(sum(w.netWeight), 0) as totalNetWeight
from WeighingRecord w, TransportTransaction t, Branch b
where t.id = w.transportTransactionId and b.id = t.branchId
  and t.status = TransactionStatus.FINISHED and t.deletedAt is null and w.deletedAt is null
  and (:startDate is null or w.weighedAt >= :startDate)
  and (:endDate is null or w.weighedAt <= :endDate)
group by b.id, b.name
order by b.name

-- averageMarginByGrain
select g.id as grainTypeId, g.name as grainTypeName,
       avg(w.appliedMarginPercent) as averageMarginPercent,
       avg(w.sellingPricePerTon) as averageSellingPricePerTon,
       count(w.id) as sampleCount
from WeighingRecord w, TransportTransaction t, GrainType g
where t.id = w.transportTransactionId and g.id = w.grainTypeId
  and t.status = TransactionStatus.FINISHED and t.deletedAt is null and w.deletedAt is null
  and w.appliedMarginPercent is not null
group by g.id, g.name
order by g.name

-- supplierVolumeRanking
select s.id as supplierId, s.name as supplierName,
       coalesce(sum(w.netWeight), 0) as totalNetWeight, count(w.id) as weighingCount
from WeighingRecord w, TransportTransaction t, Supplier s
where t.id = w.transportTransactionId and s.id = t.supplierId
  and t.status = TransactionStatus.FINISHED and t.deletedAt is null and w.deletedAt is null
  and (:startDate is null or w.weighedAt >= :startDate)
  and (:endDate is null or w.weighedAt <= :endDate)
group by s.id, s.name
order by sum(w.netWeight) desc
```
`(:param is null or ...)` é o padrão para filtro opcional em JPQL/Hibernate — evita duas queries ou
`Specification` para um caso simples de 2 parâmetros opcionais.

## Estrutura de pacotes
```
com.desafio.transporte.relatorios
├── controller/   ReportController        (3 GET /reports/*)
├── record/       WeighingVolumeReportItem, GrainMarginReportItem, SupplierRankingItem
├── repository/   ReportRepository        (3 @Query + 3 interfaces de projeção aninhadas)
└── service/      ReportService           (validação + arredondamento + numeração do ranking)
```
Sem `entity/`, `mapper/`, `component/`: não há entidade própria (lê entidades de outros módulos via
JPQL cross-entity, mesmo padrão de `WeighingRecordRepository`), não há conversão Entity↔Record via
MapStruct (records são montados a partir de projeção, como `CotacaoResponse` em `precificacao`), e não
há lógica reutilizável fora de orquestração de service (sem `component/`).

## Decisões técnicas (ADR curto)

- **Decisão**: Repositório próprio (`relatorios/repository/ReportRepository`) em vez de estender
  `WeighingRecordRepository`.
  **Contexto**: as 3 queries precisam de nome de cadastro (join com `Branch`/`GrainType`/`Supplier`),
  algo que `transaction` não precisa saber; `relatorios` é uma feature de leitura administrativa
  própria.
  **Consequências**: `relatorios` depende de `transaction.entity.WeighingRecord/TransportTransaction`
  e de `registration.*.entity.*` só para leitura (JPQL), sem dependência de compilação inversa (nenhum
  módulo depende de `relatorios`); fácil de testar isolado com `@DataJpaTest`.

- **Decisão**: Projeções por interface (estilo `GrainAvailability`), não `record` via `new` no JPQL.
  **Contexto**: `avg()` sobre `NUMERIC` no Postgres via Hibernate mapeia para `BigDecimal`, mas
  amarrar isso a uma constructor expression é frágil a mudança de tipo do driver/dialect; projeção por
  interface deixa a conversão a cargo do Spring Data (`ConversionService`), mesmo padrão já usado no
  código.
  **Consequências**: um pequeno passo a mais de mapeamento manual no `ReportService` (projeção →
  record de saída), mas testes de repositório continuam simples (`@DataJpaTest`) e desacoplados do
  formato de resposta HTTP.

- **Decisão**: Filtro de período opcional via `(:param is null or ...)`, sem `Specification`/`Criteria
  API`.
  **Contexto**: apenas 2 parâmetros opcionais (`startDate`/`endDate`), combinação simples; `Criteria
  API` seria over-engineering para este caso.
  **Consequências**: uma única query cobre todos os 4 casos (nenhum/um/ambos os parâmetros); legível
  na própria anotação `@Query`.

- **Decisão**: `startDate > endDate` e `limit <= 0` → `UnprocessableEntityException` (422), reusando a
  exceção já existente no `GlobalExceptionHandler` (sem exceção nova).
  **Contexto**: não é um erro de tipo de parâmetro (isso já é 400 via
  `MethodArgumentTypeMismatchException`), é uma combinação de valores válidos individualmente mas
  semanticamente inconsistente — o mesmo enquadramento usado hoje para "referência semanticamente
  inválida".
  **Consequências**: nenhuma classe de exceção nova; comportamento consistente com o resto da API.

- **Decisão**: Ranking com `limit`/`position` aplicados no `ReportService` (em memória), não via
  `LIMIT` SQL nem `Pageable`.
  **Contexto**: a cardinalidade de fornecedores é limitada pelo cadastro (dezenas/centenas, não
  milhões — não é uma tabela de alta frequência como `weighing_record` bruto); a query já agrega e
  ordena no banco, o corte final é um detalhe de apresentação.
  **Consequências**: `position` correto sem lógica adicional no SQL; se o número de fornecedores
  crescer a ponto de importar, mover `limit` para o banco é uma troca localizada no repositório, sem
  tocar o contrato do endpoint.

- **Decisão**: Cadastros soft-deletados **não** são filtrados nos relatórios (diferente da agregação de
  estoque em `transaction`).
  **Contexto**: `business-rules.md` diz que soft delete existe para "preservar rastreabilidade" —
  relatório administrativo/histórico é exatamente o caso de uso que essa rastreabilidade deveria
  servir; esconder fornecedor/filial removido do histórico de volume já entregue seria perda de
  informação, não correção.
  **Consequências**: o nome do cadastro aparece mesmo se removido depois; se o cadastro em si for
  removido (não é permitido fisicamente havendo histórico, por `business-rules.md`), o nome sempre
  existe.

## Estratégia de testes (ver `.claude/rules/testing-strategy.md`)
- **`ReportRepository`** (`@DataJpaTest` + Testcontainers, seguindo o estilo de
  `WeighingRecordRepositoryTest`): cada uma das 3 queries — agrupamento correto, filtro
  `FINISHED`/`deletedAt`, filtro de período (dentro/fora/nos limites inclusive), grão sem nenhum
  snapshot não aparece, fornecedor sem entrega não aparece, ordenação decrescente do ranking.
- **`ReportService`** (unit + Mockito): 422 para `startDate > endDate` (nos dois relatórios com
  período) e `limit <= 0`; arredondamento HALF_UP escala 2 na margem/preço médios; `limit` corta e
  numera a posição corretamente; sem parâmetros, devolve tudo.
- **Controller** (`@WebMvcTest`): 200 com corpo para os 3 endpoints; 400 para data em formato inválido;
  422 propagado do service (intervalo/`limit` inválidos).
- **E2E** (`@SpringBootTest` + Testcontainers, reusando o seed V7 + pesagens de teste): fluxo mínimo —
  pesagens em filiais/fornecedores/grãos diferentes → os 3 relatórios refletem os totais esperados.

## Fora deste plano (herdado da spec)
Exportação em arquivo, paginação, séries temporais de margem, dashboards visuais, autenticação de
acesso aos relatórios (`extras`).
