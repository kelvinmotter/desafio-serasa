# Sistema de Pesagem de Grãos — Backend

Backend para uma empresa de transporte de grãos com múltiplas filiais. O sistema recebe leituras de
peso de balanças automatizadas (ESP32 + LPR), filtra o ruído das oscilações, e armazena apenas
pesagens estabilizadas — permitindo calcular custo da carga e aplicar a política de precificação.

Este repositório está sendo desenvolvido por **Spec-Driven Development** (ver `specs/` e `CLAUDE.md`).
Features entregues: **`cadastros`** (CRUD dos agregados base), **`ingestao-estabilizacao`** (recebimento
das leituras do ESP32, estabilização do peso e persistência da pesagem — o núcleo do desafio),
**`precificacao`** (margem de lucro dinâmica por escassez: cotação on-demand + snapshot congelado na pesagem),
**`relatorios`** (estatísticas administrativas agregadas: volume por filial, margem média por grão e
ranking de fornecedores) e **`extras`** (autenticação de balança e idempotência/retentativa na ingestão,
mais um documento de evolução da arquitetura).

## Stack

- **Java 25 (GraalVM)** · **Spring Boot 4.1**
- **PostgreSQL 16** (cadastros e histórico) · **Redis 7** (buffer de leituras de alta frequência) · **Flyway** (migrations)
- **MapStruct** (Entity ↔ Record) · **Lombok**
- **springdoc-openapi 3.0.x** (Swagger/OpenAPI — linha compatível com Boot 4)
- **JUnit 5 + Mockito + Testcontainers** (Postgres e Redis reais nos testes de persistência/integração)
- **Docker Compose** (infra local)

## Como rodar

```bash
# 1. Sobe o PostgreSQL 16 e o Redis 7
docker compose up -d

# 2. Roda a aplicação (defaults de conexão já embutidos no application.yml)
./mvnw spring-boot:run

# 3. Testes (exigem Docker para os Testcontainers — Postgres e Redis)
./mvnw test
```

- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html` · OpenAPI: `/v3/api-docs`
- Variáveis de ambiente opcionais em `.env.example` (o Spring lê os defaults; `.env` serve ao compose).

O banco já sobe com **dados de seed** (3 registros por entidade, migration `V7`, mais pesagens de
exemplo na `V12`) para validação imediata.

## System Design (visão geral)

Visão de alto nível do fluxo de dados: leituras de alta frequência do ESP32 entram pelo endpoint de
ingestão, passam pelo buffer/estabilização em Redis e só depois geram um registro definitivo em
PostgreSQL; consultas administrativas (dashboard, Swagger, relatórios) leem exclusivamente do
PostgreSQL, nunca do Redis.

```mermaid
flowchart TD
    ESP32["📟 Balança (ESP32)\nPOST a cada 100ms"]
    User["💻 Usuário / Dashboard / Swagger"]

    subgraph Backend["Backend — Spring Boot"]
        direction TB
        API["📡 IngestionController\nPOST /ingestion/readings"]
        AUTH["🔑 ScaleAuthComponent\nX-Scale-Api-Key / Idempotency-Key"]
        STAB["⚙️ StabilizationComponent\n(janela N leituras × tolerância ε)"]
        FIN["✅ WeighingFinalizationService\n(custo-base + snapshot de margem)"]
        BIZAPI["📊 Cadastros · Precificação · Relatórios\n(CRUDs, /pricing/quote, /reports/*)"]
    end

    subgraph Storage["Armazenamento"]
        Redis[("⚡ Redis 7\nbuffer scale+plate, TTL")]
        Postgres[("🐘 PostgreSQL 16\ncadastros + histórico")]
    end

    ESP32 -->|"1. POST + header X-Scale-Api-Key"| API
    API --> AUTH
    AUTH -->|"2. autenticado → append"| Redis
    Redis -->|"3. janela avaliada a cada leitura"| STAB
    STAB -->|"4. estável (SET NX) → finaliza"| FIN
    FIN -->|"5. WeighingRecord + OPEN→FINISHED"| Postgres

    User -->|"6. GET cadastros/cotação/relatórios"| BIZAPI
    BIZAPI -->|"7. consultas"| Postgres
```

**Por que essa separação:** o Redis absorve a frequência de 100ms/balança (latência ~1ms, TTL nativo
limpa buffers órfãos sem scheduler) sem nunca ser fonte de verdade — o dado só "existe" de fato quando
vira `WeighingRecord` no Postgres. Isso mantém o endpoint de ingestão rápido (202, sem I/O de negócio
síncrono) e mantém toda leitura administrativa (dashboard, relatórios, cotação) simples, consistente e
sem depender do estado efêmero do buffer. Detalhamento de cada etapa nas seções "Ingestão e
estabilização" e "Precificação" abaixo.

## Dados de exemplo

A aplicação sobe com dados pré-cadastrados (migrations `V7` e `V12`) para validação manual imediata:

| Entidade | Dados |
|---|---|
| Filiais | Londrina (`FIL-001`), Maringá (`FIL-002`), Cascavel (`FIL-003`) |
| Fornecedores | Fazenda Boa Vista, Cooperativa Central, Produtor São João |
| Grãos | Soja (R$1250,50/t), Milho (R$780,00/t), Trigo (R$1490,90/t) |
| Caminhões | ABC1D23 (tara 14,5t), DEF4G56 (tara 16,2t), GHI7J89 (tara 15,0t) |
| Balanças | `hash-scale-001` (Londrina), `hash-scale-002` (Maringá), `hash-scale-003` (Cascavel) |
| Transações | 1 `OPEN` (ABC1D23), 2 `FINISHED` com pesagem (DEF4G56, GHI7J89), 1 `CANCELLED` |

> **Sobre a `apiKey` da balança:** diferente de uma chave fixa, a `V11` gera uma `apiKey` aleatória por
> balança no backfill do seed — ela não é previsível a partir do dump. Para testar a ingestão, crie uma
> balança nova via `POST /scales` (a resposta traz a `apiKey` **só nessa chamada**) ou consulte a coluna
> `api_key` direto no Postgres de desenvolvimento.

## Simulando o ESP32

Com uma balança cadastrada e sua `apiKey` em mãos, envie leituras para `POST /ingestion/readings`
simulando a oscilação e a estabilização do hardware:

```bash
# Leitura isolada (entra no buffer da chave scale+plate, ainda não estabiliza sozinha)
curl -X POST http://localhost:8080/ingestion/readings \
  -H "Content-Type: application/json" \
  -H "X-Scale-Api-Key: <apiKey da balança>" \
  -d '{"id": "hash-scale-001", "plate": "ABC1D23", "weight": 25.43}'

# Repita ~10x variando pouco o peso (dentro de ε = 0.05t) para simular a estabilização:
for w in 25.41 25.44 25.40 25.43 25.42 25.45 25.41 25.43 25.44 25.42; do
  curl -s -o /dev/null -w "%{http_code}\n" -X POST http://localhost:8080/ingestion/readings \
    -H "Content-Type: application/json" \
    -H "X-Scale-Api-Key: <apiKey da balança>" \
    -d "{\"id\": \"hash-scale-001\", \"plate\": \"ABC1D23\", \"weight\": $w}"
done
```

Quando as últimas `10` leituras (`ingestion.stabilization.window`) tiverem amplitude (`max − min`)
menor que `0.05` toneladas (`ingestion.stabilization.tolerance`), o peso é considerado estabilizado
(mediana da janela) e a pesagem é persistida automaticamente — a `TransportTransaction` `OPEN` daquele
caminhão passa a `FINISHED`. Parâmetros ajustáveis em `application.yml` (`ingestion.stabilization.*`).

## Arquitetura

Camadas por feature (nunca por camada), fluxo de dependência sempre `Controller → Service →
(Repository | Component)`. Controllers só trafegam **Record** (nunca Entity); a conversão é feita
por **MapStruct**. Regras de negócio no Service/Component; erro tratado de forma central por um
`@RestControllerAdvice`.

```mermaid
flowchart TD
    ESP[Controller REST] -->|Record| SVC[Service @Transactional]
    SVC --> REPO[(Repository / PostgreSQL)]
    SVC --> COMP[Component: PlateNormalizer, TransactionStateMachine]
    SVC -. MapStruct .-> MAP[Mapper]
    ERR[GlobalExceptionHandler] -.->|ApiError 400/404/409/422/500| ESP
```

### Módulos

```
com.desafio.transporte
├── common/            # BaseEntity (auditoria + soft delete), erro central, configs (JPA, OpenAPI)
├── registration/      # cadastros mestres, um sub-pacote por agregado
│   ├── truck/         # Caminhão  (placa normalizada, tara)
│   ├── graintype/     # Tipo de Grão (preço/ton, availableQuantity derivado)
│   ├── branch/        # Filial
│   ├── supplier/      # Fornecedor (origem da coleta — extra além do desafio)
│   └── scale/         # Balança (id externo/hash + FK filial + apiKey gerada no create)
│       └── spi/       # ScaleAuthInvalidationPort (porta declarada pelo consumidor; impl em ingestion)
├── transaction/       # TransportTransaction + WeighingRecord (agregado transacional, máquina de estados)
│                      #   WeighingRecord guarda o custo-base E o snapshot de margem/preço (pricing)
├── ingestion/         # recebimento ESP32, buffer Redis, estabilização e finalização da pesagem
│   ├── controller/    # POST /ingestion/readings (202 fire-and-forget; headers X-Scale-Api-Key/Idempotency-Key)
│   ├── record/        # IngestionRequest { id, plate, weight }
│   ├── service/       # IngestionService (auth + dedup + append + dispatch async) · WeighingFinalizationService
│   ├── component/     # WeighingBufferComponent (Redis) · StabilizationStrategy/Component · ScaleAuthComponent
│   ├── spi/           # CurrentMarginProvider (porta declarada pelo consumidor — DIP; impl em pricing)
│   └── config/        # parâmetros de estabilização + executor dedicado + IngestionSecurityProperties (extras)
├── pricing/           # margem por escassez: cotação on-demand + snapshot congelado
│   ├── controller/    # GET /pricing/quote
│   ├── record/        # QuoteResponse
│   ├── service/       # PricingService (cotação + IMPLEMENTA ingestion.spi.CurrentMarginProvider)
│   ├── component/     # MarginCalculatorComponent (fórmula pura: linear + clamp)
│   └── config/        # MarginProperties (limiares configuráveis, validados no startup)
└── reports/           # estatísticas administrativas — leitura pura, sem migration nem entidade própria
    ├── controller/    # GET /reports/weighing-volume, /average-margin-by-grain, /supplier-ranking
    ├── record/        # WeighingVolumeReportItem, GrainMarginReportItem, SupplierRankingItem
    ├── repository/    # ReportRepository (3 queries JPQL cross-entity + projeções por interface)
    └── service/       # ReportService (validação de período/limit, arredondamento, numeração do ranking)
```

`transaction/` é módulo top-level próprio (não dentro de `registration/`) por ser o ponto de integração
das features de ingestão e precificação. O `WeighingRecord` vive em `transaction/` por ser o registro do
próprio agregado transacional; `ingestion/` depende de `transaction/` para persistir e finalizar.
A **inversão de dependência** entre ingestão e precificação é real: a porta `CurrentMarginProvider` é
declarada em `ingestion/spi` (o consumidor) e implementada por `pricing` (o provedor) — a compilação
aponta `pricing → ingestion`, nunca o contrário.

## Recursos da API

| Recurso | Rota base | Observações |
|---|---|---|
| Filial | `/branches` | CRUD |
| Fornecedor | `/suppliers` | CRUD |
| Tipo de Grão | `/grain-types` | `availableQuantity` é derivado (0 até haver pesagens) |
| Caminhão | `/trucks` | placa Mercosul/antiga, normalizada |
| Balança | `/scales` | valida filial (422), `externalId` único; `POST` gera e devolve `apiKey` (única vez) |
| Transação | `/transactions` | `POST` abre; `POST /{id}/finish` e `/cancel`; `DELETE` lógico |
| Ingestão | `/ingestion/readings` | `POST` recebe `{ id, plate, weight }` do ESP32 → **202** fire-and-forget; exige header `X-Scale-Api-Key` (**401** se ausente/inválida) e aceita `Idempotency-Key` opcional |
| Precificação | `/pricing/quote` | `GET ?grainTypeId&branchId` → cotação on-demand (margem por escassez) |
| Relatórios | `/reports/*` | 3 `GET` de leitura pura — ver seção "Relatórios" abaixo |

## Ingestão e estabilização (núcleo do desafio)

O ESP32 de cada balança envia `{ id, plate, weight }` a cada 100ms enquanto há caminhão sobre a
balança, em modo **fire-and-forget**. O endpoint responde **202 Accepted** fazendo só o mínimo
síncrono (normalizar a placa + gravar no buffer); a estabilização e a persistência rodam **fora da
thread da requisição**, num executor dedicado.

```mermaid
flowchart TD
    ESP[ESP32 100ms] -->|POST /ingestion/readings| CTRL[IngestionController → 202]
    CTRL --> ISVC[IngestionService]
    ISVC -->|append leitura| BUF[(Redis: janela scale+plate, TTL)]
    ISVC -.->|executor dedicado| EST[StabilizationComponent]
    EST -->|StabilizationStrategy A: N leituras dentro de ε → mediana| EST
    EST -->|estável + SET NX| FIN[WeighingFinalizationService @Transactional]
    FIN -->|currentMargin porta| PRC[pricing: margem/preço vigentes]
    FIN --> WR[(WeighingRecord: bruto, tara, líquido, custo-base, snapshot margem/preço)]
    FIN -->|OPEN → FINISHED| TX[(TransportTransaction)]
    WR -.->|SUM net_weight por grão FINISHED| AQ[availableQuantity do GrainType]
```

**Decisões desta feature:**

- **Buffer em Redis** (janela deslizante por `scale+plate`, TTL nativo): sustenta 100ms/balança com
  latência ~1ms e limpa buffers órfãos quando o caminhão sai sem sinalizar fim, sem scheduler.
- **Algoritmo de estabilização = Opção A** (N leituras dentro da tolerância ε; peso = **mediana**),
  atrás de uma `StabilizationStrategy` injetável e com `N`/`ε`/`TTL` **configuráveis**
  (`ingestion.stabilization.*`). Trocar por desvio-padrão/EWMA não toca o fluxo (ver `specs/.../plan.md`).
- **Persistência única** em duas camadas: marcador atômico Redis (`SET NX`) na detecção + constraint
  `UNIQUE(transport_transaction_id)` no `WeighingRecord`.
- **Vínculo leitura↔transação** pela placa → a **única** transação `OPEN` do caminhão (unicidade
  garantida por índice parcial `truck_id WHERE status='OPEN'`, migration `V8`). A **filial da balança**
  deve bater com a filial-destino da transação; divergência → pesagem **descartada** (anomalia).
- **Tratamento de erro assíncrono**: como o 202 já foi devolvido, qualquer falha na estabilização/
  finalização é **logada em ERROR com `scale+plate`** — nunca desaparece silenciosamente.
- **Trade-off de durabilidade (risco residual aceito)**: se o serviço reiniciar com o caminhão ainda
  na balança, o buffer se reconstrói nos próximos ciclos de 100ms (não perde a pesagem, só atrasa). O
  único risco real é um crash na janela estreita entre "estável em memória" e "commit no Postgres";
  mitigação (idempotência + outbox) fica para a feature `extras`. Detalhes no `plan.md`.

## Precificação (margem de lucro dinâmica por escassez)

O preço de venda de um grão = preço de compra + **margem de lucro**, que varia entre **5% e 20%**,
**inversamente proporcional ao estoque disponível do grão na doca** (mais escasso → maior margem). A
feature entrega **duas facetas** sobre a mesma regra:

```mermaid
flowchart LR
    subgraph OnDemand[Cotação on-demand]
      Q[GET /pricing/quote] --> PS[PricingService]
      PS -->|estoque grão+filial| AGG[(SUM net_weight FINISHED por filial)]
      PS -->|q| CALC[MarginCalculatorComponent<br/>linear + clamp 5–20%]
      PS --> RESP[QuoteResponse: margem %, preço/ton, estoque]
    end
    subgraph Snapshot[Snapshot congelado na pesagem]
      FIN[WeighingFinalizationService] -->|porta CurrentMarginProvider| PS
      FIN --> WR[(WeighingRecord.appliedMarginPercent + sellingPricePerTon<br/>updatable=false)]
    end
```

- **Cotação on-demand** (`GET /pricing/quote?grainTypeId&branchId`): calcula a margem a partir do
  estoque **no momento da consulta** — reflete a escassez em tempo real, nada é congelado.
- **Snapshot congelado**: na estabilização, a margem/preço vigentes são gravados no `WeighingRecord`
  (imutáveis, `updatable=false`, junto do `loadCost`) — é o valor **fiscal/auditável** da carga, que
  **não muda** se o estoque mudar depois.

**Decisões desta feature:**

- **Curva da margem = interpolação linear com limiares + clamp** (`MarginCalculatorComponent`, pura):
  `estoque ≤ Q_escasso → 20%`, `≥ Q_abundante → 5%`, linear no meio. Monotônica, contínua, presa em
  `[5%, 20%]`. Limiares `Q_escasso`/`Q_abundante` e os limites são **configuráveis** (`pricing.margin.*`)
  e **validados no startup** (config incoerente → contexto não sobe). Estoque zero → 20% (máxima escassez).
- **Escassez por grão + filial** (fiel ao "na doca"): o estoque relevante é o da filial, derivado do
  `net_weight` de `WeighingRecord` de transações `FINISHED` **daquela filial** (`TransportTransaction.branchId`).
- **Inversão de dependência real**: a finalização (ingestão) precisa da margem para congelar o snapshot,
  mas não depende de `pricing` — consome a porta `CurrentMarginProvider` declarada no próprio
  `ingestion/spi`, que `PricingService` implementa de fora. Sem ciclo; teste da finalização mocka a porta.
- **Fail-fast no snapshot**: se o cálculo da margem falhar na finalização, a pesagem inteira é **abortada**
  por rollback (`@Transactional`) — registro fiscal sem o snapshot obrigatório é pior que a ausência do
  registro. O reprocessamento reaproveita o marcador Redis, que ganhou um **`lock-ttl` próprio e
  independente** do TTL do buffer (adição retroativa à ingestão), calibrável sem acoplar os dois concerns.
- **Instante do estoque do snapshot**: a margem congelada precifica a carga contra o estoque da doca
  **antes** dela própria entrar — a transação ainda está `OPEN`, então seu peso não conta no `SUM` de
  `FINISHED`. Cai naturalmente do fluxo, sem ramo especial.

## Relatórios (estatísticas administrativas)

Três endpoints de **leitura pura** sobre dados já persistidos por `cadastros`, `ingestao-estabilizacao`
e `precificacao` — sem migration nova, sem entidade própria, sem escrita:

| Endpoint | Parâmetros | O que agrega |
|---|---|---|
| `GET /reports/weighing-volume` | `startDate`, `endDate` (opcionais) | Quantidade de pesagens e peso líquido total por **filial**, num período opcional (limites inclusive). |
| `GET /reports/average-margin-by-grain` | — | Margem média e preço de venda médio por tonelada, por **grão**, usando o **snapshot congelado** (`appliedMarginPercent`/`sellingPricePerTon`) — não a cotação on-demand. |
| `GET /reports/supplier-ranking` | `startDate`, `endDate`, `limit` (opcionais) | Fornecedores ordenados por volume entregue (desc), com posição 1-based; `limit` corta o topo N. |

Todas as agregações consideram só pesagens de transações `FINISHED` e não deletadas (mesmo filtro já
usado em `WeighingRecordRepository`). `startDate > endDate` ou `limit <= 0` → **422** (referência
semanticamente inválida, mesma exceção já usada no resto da API — sem exceção nova).

**Decisões desta feature:**

- **Repositório próprio (`relatorios/repository/ReportRepository`)**, em vez de estender
  `WeighingRecordRepository`: as 3 queries precisam do **nome** do cadastro (join com `Branch`/
  `GrainType`/`Supplier`), algo que `transaction` não precisa saber — `relatorios` é dona do seu
  próprio contrato de leitura administrativa.
- **Projeção por interface** (`WeighingVolumeByBranch`, `AverageMarginByGrain`, `SupplierVolume`), não
  `record` via `new` no JPQL: evita depender de `avg()` casar tipo exato com uma constructor expression;
  a conversão fica a cargo do `ConversionService` do Spring Data, mesmo padrão já usado em
  `WeighingRecordRepository.GrainAvailability`.
- **Grão sem nenhuma pesagem com snapshot não aparece** na margem média (o filtro
  `appliedMarginPercent is not null` exclui pesagens históricas anteriores à `precificacao` — contar
  como zero distorceria a média).
- **Cadastros soft-deletados NÃO são filtrados** nos relatórios — diferente da agregação de estoque em
  `transaction`. Um relatório administrativo/histórico é exatamente o caso de uso que o soft delete
  deveria servir (`business-rules.md`: "preservar rastreabilidade"); esconder um fornecedor/filial
  removido do histórico de volume já entregue seria perda de informação, não correção.
- **`limit`/posição do ranking aplicados em memória no service**, não via `LIMIT` SQL: a cardinalidade
  de fornecedores é de cadastro (não de pesagem bruta), então o corte final é um detalhe de
  apresentação; se o volume crescer a ponto de importar, mover para o banco é uma troca localizada.

## Extras (autenticação de balança + idempotência)

O endpoint de ingestão (`POST /ingestion/readings`) ganhou duas camadas complementares de proteção,
mantendo o contrato `{ id, plate, weight }` do ESP32 **inalterado** (regra inegociável):

```mermaid
flowchart TD
    ESP[ESP32] -->|X-Scale-Api-Key + Idempotency-Key opcional| CTRL[IngestionController]
    CTRL --> ISVC[IngestionService]
    ISVC -->|1. autentica| AUTH[ScaleAuthComponent]
    AUTH -->|cache hit| CACHE[(Redis scale:auth:*, TTL)]
    AUTH -->|cache miss| SREPO[(ScaleRepository)]
    ISVC -->|2. dedup se Idempotency-Key presente| IDEM[(Redis idem:*, SET NX, TTL curto)]
    ISVC -->|3. autenticado + não-retentativa| BUF[(Buffer weighing:*)]
    SSVC[ScaleService update/delete] -.->|evict best-effort| AUTH
```

- **Autenticação de balança**: cada `Scale` ganha uma `apiKey` gerada pelo servidor no `create` (nunca
  escolhida pelo emissor) e devolvida **apenas** naquela resposta (`ScaleCreatedResponse`) — `GET`/
  `findAll`/`PUT` nunca a expõem (o próprio `ScaleResponse` não declara o campo). A ingestão exige o
  header `X-Scale-Api-Key`; ausência, chave errada ou balança inexistente/soft-deletada → **401
  genérico** (nunca diferencia os casos, para não permitir enumerar balanças por tentativa e erro).
  Verificação é feita **antes** de tocar o buffer — requisição não-autenticada não consome recursos
  de negócio. Um cache Redis (`scale:auth:{externalId}`, TTL configurável) evita 1 SELECT indexado por
  leitura (100ms/balança); `ScaleService.update`/`delete` notificam a invalidação via uma porta
  (`ScaleAuthInvalidationPort`, declarada em `registration.scale.spi` e implementada por
  `ScaleAuthComponent` em `ingestion` — mesmo padrão de DIP já usado em `CurrentMarginProvider`, sem
  dependência circular entre os módulos).
- **Idempotência/retentativa**: header opcional `Idempotency-Key`. Como o payload não tem campo de
  sequência/timestamp, deduplicar **por conteúdo** derrubaria leituras legítimas (é normal repetir o
  mesmo peso durante a estabilização) — por isso a dedup usa uma chave dedicada, via `SET NX` no Redis
  (`idem:{key}`, TTL curto e configurável) **antes** do `append` no buffer. Sem o header, o
  comportamento é inalterado (dedup é opt-in). É complementar, não substitui, a persistência única já
  garantida por outra camada (lock atômico + `UNIQUE(transport_transaction_id)` em `WeighingRecord`).
- **Sem Spring Security**: um único endpoint, uma única credencial estática por balança — o starter de
  Security seria desproporcional ao escopo. Registrado como evolução futura (ver documento abaixo) se
  a superfície de autenticação da API crescer.
- **Documento de evolução da arquitetura** (`specs/extras/evolucao-arquitetura.md`): consolida, num só
  lugar, as melhorias já registradas nas specs anteriores (filas em vez de buffer Redis puro, cache de
  cotação, backfill do snapshot histórico, hardening de atomicidade, etc.) mais as desta feature
  (rotação de `apiKey`, HMAC/anti-replay, invalidação de cache multi-instância) — descritivo, sem
  implementação.

## Decisões e trade-offs

- **Soft delete universal** via `deletedAt` na `BaseEntity`; deleção pela API é sempre lógica.
  Unicidade natural (placa, código, nome, hash) usa **índice único parcial** `WHERE deleted_at IS NULL`,
  para que soft delete não impeça recadastro.
- **`updatedAt` nulo até o primeiro update**: em vez de `@LastModifiedDate` (que preenche no insert),
  usamos `@PreUpdate`. Uma entidade recém-criada tem `updatedAt = null`.
- **Bloqueio de deleção por histórico**: deletar Filial/Caminhão/Tipo de Grão/Fornecedor com
  Transações associadas → **409**; Filial também bloqueia por Balanças. Isso cria um **ciclo de pacotes**
  `registration ↔ transaction` (e `branch ↔ scale`), pois cada lado consulta o repositório do outro.
  **É dívida consciente**: o ciclo é apenas de *pacotes/compilação*, não de beans do Spring (os services
  dependem de *repositórios*, não de outros services), então não há injeção circular. Alternativa futura:
  um `DeletionGuard`/evento de domínio para inverter a dependência.
- **Normalização de placa** (`PlateNormalizer` + `@ValidPlate`): aceita Mercosul (`AAA0A00`) e antigo
  (`AAA0000`), normaliza para maiúsculas sem separadores; formato inválido → 400. A unicidade opera
  sobre a forma canônica.
- **`availableQuantity` derivado**: o Tipo de Grão não tem coluna de quantidade — é a soma do peso
  líquido de `WeighingRecord` de transações `FINISHED`, agregada por grão. No `findAll` usa uma única
  query em lote (evita N+1). O `grainTypeId` da transação é imutável após a pesagem (`updatable=false`),
  garantindo que o *snapshot* do grão no `WeighingRecord` nunca dessincronize da agregação.
- **Máquina de estados da Transação** isolada em componente testável: `OPEN → FINISHED | CANCELLED`;
  transição a partir de estado terminal → 409. `startedAt` na abertura, `endedAt` na finalização.
  O `DELETE` é soft delete lógico e incondicional (inclusive de transação `OPEN`); a "confirmação"
  antes de remover uma transação em andamento (spec) é tratada como responsabilidade do cliente/UI,
  fora do escopo do backend desta feature.
- **Contrato de erro uniforme** (`ApiError`): 400 (validação/JSON malformado), 404, 409 (unicidade/estado),
  422 (referência inexistente), 500 (genérico, sem vazar detalhe interno).
- **Testcontainers** para persistência: a stack não usa H2, então `@DataJpaTest` roda contra Postgres 16
  real. Ver `.claude/rules/testing-strategy.md`.

## Fora do escopo (próximas features)

Rotação/reset de `apiKey`, assinatura HMAC/anti-replay e Spring Security (se a auth crescer) — ver
`specs/extras/evolucao-arquitetura.md`. Melhorias registradas da precificação (histórico de cotações,
cache, backfill do snapshot histórico) ficam para iterações futuras — ver `specs/precificacao/`. Dos
relatórios: exportação em arquivo, paginação, séries temporais de margem e dashboards visuais — ver
`specs/relatorios/spec.md` (seção "Fora de escopo"). Documento único consolidando todas as evoluções
registradas: `specs/extras/evolucao-arquitetura.md`.

## Definition of Done — feature `cadastros`

- [x] Spec, plano e tasks em `specs/cadastros/`
- [x] Código implementado conforme a spec (6 agregados, camadas, MapStruct, erro central)
- [x] Testes cobrindo happy path + edge cases (unit de service/componente, `@DataJpaTest`, `@WebMvcTest`)
- [x] Review do `code-reviewer` ao final de cada task, sem pendências 🔴
- [x] README com decisões, trade-offs e diagrama
- [ ] Execução da suíte completa (`./mvnw test`) e smoke ponta-a-ponta no ambiente do desenvolvedor

## Definition of Done — feature `ingestao-estabilizacao`

- [x] Spec, plano e tasks em `specs/ingestao-estabilizacao/`
- [x] Endpoint 202 fire-and-forget; buffer Redis; estabilização (Opção A configurável); `WeighingRecord`
      + finalização `OPEN → FINISHED`; derivação real de `availableQuantity`
- [x] Invariantes na origem (`transaction/`): uma `OPEN` por caminhão (`V8`) e `grainTypeId` imutável
- [x] Testes: component (buffer/strategy/estabilização), service (ingestão/finalização), `@WebMvcTest`,
      `@DataJpaTest` (WeighingRecord) e **E2E** `@SpringBootTest` (Postgres + Redis)
- [x] Review do `code-reviewer` a cada fase, sem pendências 🔴
- [x] README com arquitetura, decisões, trade-off de durabilidade e diagrama
- [ ] Execução da suíte completa (`./mvnw test`) no ambiente do desenvolvedor (requer Java 25 + Docker)

## Definition of Done — feature `precificacao`

- [x] Spec, plano e tasks em `specs/precificacao/`
- [x] Cotação on-demand (`GET /pricing/quote`) + `MarginCalculatorComponent` (linear + clamp, configurável
      e validado no startup); escassez por grão+filial
- [x] Snapshot congelado (`appliedMarginPercent`/`sellingPricePerTon`, imutáveis) gravado na finalização
      via a porta `CurrentMarginProvider` (DIP real, sem ciclo), com **fail-fast** + `lock-ttl` independente
- [x] Testes: component (fórmula), config (validação de startup), `@DataJpaTest` (estoque por filial +
      snapshot imutável), service (cotação/porta), `@WebMvcTest` (200/400/404) e **E2E** `@SpringBootTest`
- [x] Review do `code-reviewer` a cada task, sem pendências 🔴
- [x] README atualizado com as duas facetas, DIP, fail-fast e diagrama
- [ ] Execução da suíte completa (`./mvnw test`) no ambiente do desenvolvedor (requer Java 25 + Docker)

## Definition of Done — feature `relatorios`

- [x] Spec, plano e tasks em `specs/relatorios/`
- [x] 3 endpoints de leitura pura (`/reports/weighing-volume`, `/reports/average-margin-by-grain`,
      `/reports/supplier-ranking`) sem migration nem entidade própria
- [x] Validação de período (`startDate > endDate`) e `limit <= 0` → 422; arredondamento HALF_UP
      escala 2 na margem/preço médios; numeração 1-based do ranking
- [x] Testes: `@DataJpaTest` (agregações, filtro de período, soft delete de cadastro), service
      (unit + Mockito), `@WebMvcTest` (200/400/422) e **E2E** `@SpringBootTest`
- [x] Review do `code-reviewer` ao final de cada fase, sem pendências 🔴
- [x] README atualizado com as 3 rotas e as decisões da feature
- [ ] Execução da suíte completa (`./mvnw test`) no ambiente do desenvolvedor (requer Java 25 + Docker)

## Definition of Done — feature `extras`

- [x] Spec, plano e tasks em `specs/extras/`
- [x] Autenticação de balança na ingestão (`X-Scale-Api-Key`, `apiKey` gerada no create, cache Redis
      com invalidação best-effort via porta DIP, 401 genérico)
- [x] Idempotência/retentativa (`Idempotency-Key` opcional, dedup via `SET NX`, TTL curto, opt-in)
- [x] Documento de evolução da arquitetura (`specs/extras/evolucao-arquitetura.md`), descritivo
- [x] Testes: component (`ScaleAuthComponent`), service (auth/dedup no `IngestionService`), repository
      (unicidade de `apiKey`), `@WebMvcTest` (401/202) e E2E (`@SpringBootTest`, auth + idempotência)
- [x] Revisão de código própria (sem subagente `code-reviewer` disponível neste ambiente — ver nota)
- [x] README atualizado com a arquitetura, decisões e diagrama desta feature
- [ ] Execução da suíte completa (`./mvnw test`) no ambiente do desenvolvedor — **não foi possível
      rodar `mvn`/testes neste ambiente** (sem acesso de rede ao Maven Central nem `.m2` populado);
      recomenda-se rodar `./mvnw test` localmente antes do merge
