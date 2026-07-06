# Plan: cadastros

Referência: `specs/cadastros/spec.md`. Stack fixada pela constitution (`.claude/rules/tech-stack.md`): Java 25, Spring Boot 4.1, PostgreSQL 16, Flyway, MapStruct, camadas por feature. Este plano trata **como** organizar os 6 agregados (Truck, GrainType, Branch, Supplier, Scale, TransportTransaction), não reabre o **o quê** da spec.

## Abordagens consideradas

### Opção A: Um módulo `registration` com sub-pacotes por agregado
Um pacote `registration/` contendo `truck/`, `graintype/`, `branch/`, `supplier/`, `scale/`, `transporttransaction/`, cada um com suas camadas (`controller/record/mapper/entity/service/repository`).
- Prós: agrupa o que conceitualmente é "cadastro base"; fácil de achar; um único módulo Flyway; alinhado ao exemplo de pacotes da constitution (`registration/`).
- Contras: `TransportTransaction` não é um CRUD simples (tem máquina de estados e referencia 4 agregados) — fica um pouco espremido junto de cadastros triviais; risco de o pacote `registration` crescer demais quando entrarem ingestão/precificação que também tocam transação.

### Opção B: Um módulo (feature) top-level por agregado
`truck/`, `graintype/`, `branch/`, `supplier/`, `scale/`, `transaction/` como features irmãs de `ingestao/` e `precificacao/`.
- Prós: cada agregado 100% isolado; `transaction/` ganha espaço próprio para a máquina de estados e para ser consumida por ingestão/precificação sem depender do pacote `registration`.
- Contras: 6 pacotes top-level para coisas que em maioria são CRUD idêntico; mais boilerplate de navegação; diverge do exemplo `registration/` da constitution.

### Opção C (híbrida): `registration/` para os CRUDs simples + `transaction/` top-level
CRUDs triviais (Truck, GrainType, Branch, Supplier, Scale) sob `registration/`; `TransportTransaction` como feature top-level própria, por ser um agregado transacional com ciclo de vida e ponto de integração com ingestão/precificação.
- Prós: mantém o agrupamento natural de cadastro da constitution; dá à transação o espaço que ela vai precisar (estados, `WeighingRecord`, derivação de estoque) sem inchar `registration/`; fronteira clara entre "dado mestre" e "dado transacional".
- Contras: a transação também é "um cadastro" no texto do desafio — separar exige justificar; duas convenções de localização em vez de uma.

## Decisão
Abordagem escolhida: **C (híbrida)**.
Justificativa: os cinco cadastros mestres são CRUD homogêneo e pertencem juntos em `registration/` (fiel à constitution). A `TransportTransaction` é qualitativamente diferente — carrega máquina de estados (`OPEN → FINISHED | CANCELLED`), é o ponto onde `WeighingRecord` (ingestão) e a derivação de `availableQuantity`/precificação vão se conectar. Dar a ela um módulo `transaction/` próprio evita que o pacote `registration` vire um cruzamento de features mais tarde, e mantém o fluxo de dependência limpo (ingestão e precificação passam a depender de `transaction/`, não de um `registration` genérico).

## Modelo de dados (PostgreSQL / Flyway)
- Tabelas: `truck`, `grain_type`, `branch`, `supplier`, `scale`, `transport_transaction`. Todas com `id` (PK), `created_at`, `updated_at`, `deleted_at` (soft delete).
- Constraints de unicidade **parciais** (`WHERE deleted_at IS NULL`), para que soft delete não impeça recadastrar o mesmo valor natural: `truck.plate`, `scale.external_id`, `branch.code`, `supplier.code`, `grain_type.name`.
- `scale.branch_id` → FK `branch`. `transport_transaction` → FKs para `truck`, `grain_type`, `branch`, `supplier`.
- `grain_type`: sem coluna de quantidade — `availableQuantity` é derivado em tempo de leitura (contrato com `WeighingRecord`), retornando 0 na fase de cadastros.
- `transport_transaction`: `status` (enum via `varchar` + `CHECK`), `started_at`, `ended_at` (nullable).
- Migrations versionadas `V1__...` por tabela (ou agrupadas por módulo), idempotentes e forward-only.
- **Migration de seed** separada (ex.: `V2__seed_cadastros.sql`), rodando após a criação do schema, com **3 registros por entidade** (Truck, GrainType, Branch, Supplier, Scale, TransportTransaction) para dar insumo pronto a quem for validar. Inserção respeita a **ordem de dependência das FKs**: `branch` e `supplier` → `truck` e `grain_type` → `scale` (FK branch) → `transport_transaction` (FKs truck/grain_type/branch/supplier). Transações de seed cobrem os estados (`OPEN`, `FINISHED`, `CANCELLED`); a `FINISHED` fica sem lastro em `WeighingRecord` nesta fase, então não afeta `availableQuantity` (permanece 0). Placas dos caminhões-seed já em formato normalizado (Mercosul e antigo).

## Decisões técnicas (ADR curto)

- **Decisão**: Localização híbrida — `registration/{truck,graintype,branch,supplier,scale}` + `transaction/` top-level.
  **Contexto**: TransportTransaction tem ciclo de vida e é ponto de integração de features futuras; os demais são CRUD mestre homogêneo.
  **Consequências**: fronteira clara mestre vs transacional; custo de manter duas convenções de localização, documentado no README.

- **Decisão**: Soft delete com `deletedAt` + índices únicos parciais (`WHERE deleted_at IS NULL`).
  **Contexto**: regra geral de cadastro (business-rules) exige soft delete e preservação de histórico; unicidade natural (placa, código) não pode colidir com registros já deletados.
  **Consequências**: queries de leitura filtram `deleted_at IS NULL` (via `@Where`/spec ou métodos de repositório dedicados); atenção para não vazar registros deletados em joins.

- **Decisão**: Bloqueio de deleção física quando há histórico associado; delete da API é sempre lógico (204).
  **Contexto**: rastreabilidade das transações.
  **Consequências**: endpoint DELETE nunca remove fisicamente; tentativa de hard delete (futuro/manual) com dependências → 409.

- **Decisão**: Validação e normalização de `plate` (Mercosul `AAA0A00` + antigo `AAA0000`) na borda, via Bean Validation (`@Pattern`) + normalização (upper, strip) antes de persistir.
  **Contexto**: spec exige aceitar ambos os formatos, armazenar normalizado e garantir unicidade pós-normalização.
  **Consequências**: constraint de unicidade opera sobre o valor já normalizado; formato inválido → 400 no controller, sem chegar ao service.

- **Decisão**: Máquina de estados da transação isolada em um `Component`/serviço de domínio, não espalhada no controller.
  **Contexto**: transições `OPEN → FINISHED | CANCELLED` com regras (não finalizar/cancelar o que já terminou → 409).
  **Consequências**: transições testáveis isoladamente; controller só expõe `POST /transactions/{id}/finish` e `/cancel` delegando ao service.

- **Decisão**: `availableQuantity` exposto como campo derivado somente-leitura no `GrainTypeResponse`, calculado no service (0 nesta fase).
  **Contexto**: contrato de integração com `WeighingRecord` ainda não existe; não pode ser coluna editável.
  **Consequências**: MapStruct ignora o campo no mapeamento de entrada; service preenche na saída; troca da fonte (0 → soma real) não muda o contrato da API.

- **Decisão**: MapStruct (`componentModel = "spring"`) para Entity↔Record; Entity nunca cruza o controller.
  **Contexto**: convenção da constitution.
  **Consequências**: mappers como beans injetáveis; campos de auditoria (`created_at`, etc.) e derivados controlados por `@Mapping(ignore = true)`.

- **Decisão**: Tratamento de erro centralizado via `@RestControllerAdvice` mapeando validação → 400, não encontrado → 404, conflito de unicidade/estado → 409, referência inexistente → 422.
  **Contexto**: os critérios de aceite e edge cases da spec definem esses códigos HTTP.
  **Consequências**: controllers enxutos; contrato de erro uniforme entre os 6 módulos, documentado no OpenAPI.

## Fora deste plano (herdado da spec)
Ingestão/estabilização, precificação, relatórios, autenticação de balança e a mecânica de ajuste de estoque (nota de perda) — apenas o **contrato** `WeighingRecord ↔ TransportTransaction` fica reservado, a implementar na feature de ingestão.
