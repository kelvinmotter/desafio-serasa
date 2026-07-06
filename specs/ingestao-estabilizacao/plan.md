# Plan: ingestao-estabilizacao

Referência: `specs/ingestao-estabilizacao/spec.md`. Stack fixada pela constitution (`.claude/rules/tech-stack.md`): Java 25, Spring Boot 4.1, PostgreSQL 16, **Redis 7** (buffer de alta frequência), Flyway, MapStruct, camadas por feature. Este plano trata o **como** — organização do fluxo de ingestão, algoritmo de estabilização sobre o buffer e persistência do `WeighingRecord` —, não reabre o **o quê** da spec.

**Fora de discussão (já decidido na constitution):** o buffer de leituras é **Redis** — janela deslizante por chave `scale+plate`, com TTL nativo limpando buffer órfão quando o caminhão sai sem sinalizar fim (latência ~1ms, sem scheduler de limpeza). Este plano **não reabre "qual armazenamento"**; as alternativas abaixo são sobre o **algoritmo** que roda em cima desse buffer.

## Abordagens consideradas (algoritmo de estabilização sobre o buffer Redis)

Premissa comum: cada leitura `{id, plate, weight}` é anexada à janela deslizante Redis da chave `scale+plate` (últimas leituras, TTL renovado a cada append). A cada nova leitura, o critério avalia a janela e decide se o peso **estabilizou**. Diferença entre as opções = **como** decidir "estável" e **qual** valor virar o peso bruto persistido.

### Opção A: Janela de contagem — N leituras dentro de tolerância ε
Estável quando as últimas **N** leituras estão todas dentro de uma tolerância **ε** (amplitude `max − min ≤ ε`). Peso estabilizado = **mediana** da janela (robusta a um outlier).
- Prós: determinístico e **fácil de justificar por escrito** e de testar (transições/limites óbvios); parâmetros `N` e `ε` intuitivos (ε em toneladas); barato em Redis (lista/ZSET de N elementos); o valor persistido é uma leitura real (mediana), não sintético.
- Contras: ε fixo é sensível à escala do ruído; um único outlier pode reiniciar a contagem; não distingue *drift* lento (tendência) de ruído puro.

### Opção B: Dispersão — desvio-padrão (ou amplitude) da janela < limiar σ
Estável quando o **desvio-padrão** das últimas N leituras cai abaixo de um limiar σ. Peso estabilizado = média da janela.
- Prós: mede dispersão real, mais tolerante a um outlier isolado que a contagem estrita; cálculo incremental barato.
- Contras: precisa de N razoável para σ ser significativo; σ é **menos intuitivo** de calibrar/justificar que ε em toneladas; um *drift* lento com baixa variância pode ser lido como "estável".

### Opção C: EWMA (média móvel exponencial) + banda
Suaviza as leituras com EWMA (fator α) e sinaliza estável quando a leitura crua permanece dentro de uma **banda** em torno do EWMA por N ciclos. Peso estabilizado = EWMA corrente.
- Prós: filtra ruído de alta frequência muito bem e acompanha tendência; guarda pouquíssimo estado (EWMA + contador), ideal pra Redis.
- Contras: α introduz atraso/viés; o valor persistido é **suavizado** (não uma leitura real), mais difícil de justificar "por escrito"; calibrar α + banda é menos intuitivo que N/ε.

## Decisão
Abordagem escolhida: **A (janela de contagem N dentro de tolerância ε), com o critério isolado atrás de uma interface `EstabilizacaoStrategy` (`@Component`) e parâmetros (`N`, `ε`, `TTL`) configuráveis via `application.yml`.**

Justificativa: o hardware **não está calibrado** e o business-rules exige critério "**explícito, configurável e justificado por escrito**". A Opção A é a mais explicável e testável, e o valor persistido é uma leitura real (mediana). Manter o critério atrás de uma `EstabilizacaoStrategy` injetável mantém A como default sem fechar a porta: se dados de campo mostrarem ruído que A trata mal, troca-se por B (dispersão) ou C (EWMA) **sem tocar no fluxo de ingestão/persistência**. Defaults propostos (a validar em teste): `N = 10` leituras (~1s a 100ms), `ε = 0,05 t`, `TTL = 2s` (≈20 ciclos sem leitura ⇒ caminhão saiu).

## Fluxo (camadas)
1. **Controller** (`ingestao/controller`) — `POST` de ingestão recebe `{ id, plate, weight }` (`@Valid`), normaliza a placa (reusa a normalização de `registration/truck`), delega ao service o *append* no buffer e responde **202 Accepted**. Sem lógica de negócio síncrona.
2. **Service de ingestão** (`ingestao/service`) — anexa a leitura à janela Redis (`scale+plate`) e dispara a avaliação de estabilização **fora da thread da requisição** (executor dedicado), para o 202 não pagar I/O de negócio. **Tratamento de erro obrigatório no executor:** como a requisição já respondeu 202, não há resposta HTTP para carregar falha — qualquer exceção dentro do `EstabilizacaoComponent` ou da finalização deve ser capturada e **logada em nível ERROR com o identificador `scale+plate`** (e `transactionId` quando já resolvido) da leitura. Sem esse catch, uma falha na estabilização desaparece silenciosamente. A tarefa assíncrona nunca propaga exceção não tratada para fora do executor.
3. **`EstabilizacaoComponent`** (`ingestao/component`) — lê a janela, aplica a `EstabilizacaoStrategy` (Opção A). Se estável, marca a chave como "consumida" de forma **atômica** (Redis `SET NX`) para garantir que só uma execução persista, e chama o service de finalização.
4. **Finalização** (reusa `transaction/`) — resolve a `TransportTransaction` **OPEN** do caminhão (única, por invariante), valida **filial da balança = filial-destino** (senão rejeita/anomalia), monta o `WeighingRecord` (peso bruto estabilizado, tara do Truck, peso líquido, custo-base, grão, scale, timestamp do servidor) e chama `TransactionStateMachine.finish` (OPEN → FINISHED, `endedAt`). Tudo em uma transação (`@Transactional`).

## Modelo de dados (PostgreSQL / Flyway)
- **`V8__transport_transaction_unique_open_per_truck.sql`** *(pré-requisito — adição retroativa a `cadastros`)*: índice único parcial `CREATE UNIQUE INDEX ... ON transport_transaction (truck_id) WHERE status = 'OPEN' AND deleted_at IS NULL`. Garante o invariante "uma OPEN por caminhão". **Atenção:** conferir/ajustar o seed `V7__seed_cadastros.sql` para não haver duas transações OPEN no mesmo `truck_id` (senão a migration falha ao aplicar).
- **`V9__create_weighing_record.sql`**: tabela `weighing_record` com `id` (PK), `transport_transaction_id` (FK → `transport_transaction`, **UNIQUE** — uma pesagem por transação), `scale_id` (FK → `scale`), `grain_type_id` (FK → `grain_type`, *snapshot* do grão da transação para a agregação de estoque), `plate`, `gross_weight`, `tare`, `net_weight`, `load_cost` (todos `NUMERIC`, em toneladas / custo), `weighed_at TIMESTAMPTZ`, + auditoria (`created_at`, `updated_at`, `deleted_at`).
- **Derivação de `availableQuantity`**: query que soma `net_weight` de `weighing_record` juntando `transport_transaction` com `status = 'FINISHED'`, agrupada por `grain_type_id`. Substitui o `0` fixo do `GrainTypeService` (troca a fonte, mantém o contrato da Response).

## Decisões técnicas (ADR curto)

- **Decisão**: Buffer Redis com janela deslizante por chave `weighing:{scaleExternalId}:{plate}` + TTL; algoritmo atrás de `EstabilizacaoStrategy` (default Opção A), parâmetros em `application.yml`.
  **Contexto**: constitution fixou Redis; critério precisa ser explícito/configurável/justificado; hardware não calibrado.
  **Consequências**: troca de algoritmo sem mexer no fluxo; TTL dispensa scheduler de limpeza; parâmetros versionados na config.

- **Decisão**: Endpoint responde **202 Accepted**; persistência e estabilização rodam **fora da thread da requisição** (executor dedicado).
  **Contexto**: fire-and-forget, ESP32 a 100ms por balança, múltiplas balanças concorrentes.
  **Consequências**: latência mínima no ingest; complexidade de concorrência empurrada para o componente de estabilização (isolado e testável).

- **Decisão**: **Persistência única** garantida em duas camadas — marcador atômico Redis (`SET NX`) na detecção + **constraint UNIQUE** em `weighing_record.transport_transaction_id`.
  **Contexto**: rajada de leituras concorrentes e leituras que continuam chegando após estabilizar podem disparar persistência dupla.
  **Consequências**: segunda tentativa é barrada (marcador) ou rejeitada pelo banco (constraint) e ignorada; sem `WeighingRecord` duplicado. Dedup de requisições HTTP repetidas do ESP32 continua fora de escopo (feature `extras`).

- **Decisão**: `grain_type_id` gravado no `weighing_record` como *snapshot* (não só via join na transação), **combinado com o invariante: `TransportTransaction` que já tem `WeighingRecord` associado (portanto `FINISHED`) não pode mais ter o `grainTypeId` alterado**.
  **Contexto**: a agregação de estoque (`availableQuantity`) precisa ser estável mesmo que dados da transação mudem; o snapshot só é seguro se a fonte não puder divergir dele depois da pesagem.
  **Consequências**: o `grainTypeId` é **imutável após a abertura** — implementado de forma **estrutural** via `@Column(updatable = false)` na entidade (o agregado não tem operação de update de referências: só open/finish/cancel/delete, então não há caminho a "guardar" com um 409; Hibernate simplesmente exclui a coluna de qualquer UPDATE). É mais forte que rejeitar update só em FINISHED — vale em todos os estados. É esse invariante que **garante que o snapshot nunca dessincroniza** da transação. Garantia a **nível de ORM** (não de banco): um `UPDATE ... SET grain_type_id` via SQL bruto não é barrado por esse mapeamento; um reforço por trigger/CHECK fica como *hardening* futuro (over-engineering nesta fase). Enforced no módulo `transaction` (adição retroativa a `cadastros`, junto da `V8`).

- **Decisão**: Validar **filial da balança = filial-destino da transação**; divergência → rejeita a pesagem (anomalia), não persiste.
  **Contexto**: decisão confirmada na spec — pesagem em filial errada é erro de cadastro/configuração.
  **Consequências**: descarte consistente com os demais edge cases; exposição da anomalia ao operador fica para `relatorios`/`extras`.

- **Decisão**: Invariante "uma transação OPEN por caminhão" no agregado `transaction` (índice único parcial), **não** na ingestão.
  **Contexto**: a regra de negócio tem que ser prevenida na origem; a ingestão só consome a unicidade.
  **Consequências**: `V8` retroativa + ajuste de seed; abrir 2ª OPEN → 409; ingestão vincula leitura↔transação sem desambiguação em runtime.

## Trade-off de durabilidade (risco residual aceito nesta fase — não resolvido, não ignorado)
O buffer vive no Redis, processo separado da aplicação. Cenários de reinício **enquanto o caminhão ainda está sobre a balança** (ESP32 continua enviando a cada 100ms):
- **Só a aplicação reinicia** (Redis de pé): o buffer **persiste no Redis** — nenhuma perda; a estabilização segue do ponto em que estava.
- **Redis reinicia / buffer perdido**: a janela se **reconstrói sozinha** nos próximos ciclos de 100ms, porque o ESP32 não parou de mandar. Não se perde a pesagem — apenas **atrasa** a estabilização em ~`N` ciclos.

**Janela de risco real (residual):** o intervalo estreito entre *"estabilização detectada em memória e chave marcada como consumida"* e *"`WeighingRecord` efetivamente commitado no Postgres"*. Um crash **exatamente nesse intervalo** perde aquela decisão de estabilização; como o ESP32 continua enviando, o ciclo seguinte re-detecta e persiste — **exceto** se o caminhão sair da balança logo em seguida (sem novas leituras), caso em que aquela pesagem específica se perde.

**Decisão desta fase:** aceitar esse risco residual, dado que (a) a probabilidade é baixa (janela de milissegundos × restart × caminhão saindo em seguida) e (b) o desafio é fire-and-forget sem confirmação ao ESP32. **Mitigação deferida para `extras`**: chave de idempotência por pesagem + padrão *outbox*/*WAL* (detectar estabilização e gravar de forma atômica/recuperável). Documentado aqui como trade-off consciente, não como omissão.

## Fora deste plano (herdado da spec)
Margem de lucro / precificação (feature `precificacao`, consome o custo-base gravado aqui); relatórios e exposição de anomalias (`relatorios`); autenticação de balança e idempotência/retentativa robusta (`extras`); simulação física da balança. A escolha final de `N/ε/TTL` é calibrada na fase de implementação/testes.
