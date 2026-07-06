# Plan: precificacao

Referência: `specs/precificacao/spec.md`. Stack fixada pela constitution (`.claude/rules/tech-stack.md`): Java 25, Spring Boot 4.1, PostgreSQL 16, Flyway, MapStruct, camadas por feature. Este plano trata o **como** — a fórmula da margem, onde mora a agregação de estoque por filial, a cotação on-demand, o snapshot congelado no `WeighingRecord` e a dependência cruzada com `ingestao-estabilizacao` — sem reabrir o **o quê** da spec. As features `cadastros` e `ingestao-estabilizacao` já estão implementadas (migrations V1–V9).

**Fora de discussão (já decidido na spec):** duas facetas (cotação on-demand + snapshot congelado); curva **linear com limiares + clamp** em `[5%, 20%]`; escassez **por grão + filial**; estoque zero → 20%; **fail-fast** se a margem falhar na finalização. Este plano fecha a **fórmula, os defaults e a mecânica**, não a política.

## Abordagens consideradas (mapeamento quantidade → margem)

Premissa comum: `q` = estoque disponível do grão **naquela filial** (soma do `netWeight` de `WeighingRecord` de transações `FINISHED`); a margem cai monotonicamente com `q`, presa em `[5%, 20%]`. A spec já fixou **linear com limiares**; registram-se as alternativas para justificar a escolha.

### Opção A: Interpolação linear entre limiares `Q_escasso`/`Q_abundante` + clamp (ESCOLHIDA)
`q ≤ Q_escasso → 20%`; `q ≥ Q_abundante → 5%`; entre os dois, reta decrescente. Contínua, monotônica, presa por clamp.
- Prós: **explícita e fácil de justificar por escrito** (mesma exigência da estabilização); limiares em **toneladas** são intuitivos de calibrar; contínua (sem saltos); estoque zero cai naturalmente em 20%.
- Contras: a taxa de queda é constante no trecho intermediário (não modela "escassez marginal" acelerada); exige escolher dois limiares.

### Opção B: Inverso puro `m = k/q` + clamp
- Prós: fiel ao literal "inversamente proporcional"; um único parâmetro `k`.
- Contras: curva **não intuitiva** de calibrar; sensível à escala; `q = 0` diverge (precisa de tratamento especial), enquanto na Opção A o zero é apenas o extremo do clamp.

### Opção C: Faixas discretas (step)
- Prós: previsível, trivial de explicar.
- Contras: **saltos** de margem em fronteiras de faixa (dois caminhões quase iguais podem cair em margens diferentes); menos justo e mais sujeito a gaming.

## Decisão
Abordagem **A**, com o cálculo isolado atrás de um `CalculadoraMargemComponent` (`@Component`) e parâmetros (`Q_escasso`, `Q_abundante`, `min%`, `max%`) configuráveis via `application.yml`, no mesmo padrão do `EstabilizacaoProperties`.

**Fórmula fechada** (fração de margem `m`, com `Qs < Qa`, `mMin = 0.05`, `mMax = 0.20`):
```
q ≤ Qs           → m = mMax
q ≥ Qa           → m = mMin
Qs < q < Qa      → m = mMax − (mMax − mMin) · (q − Qs) / (Qa − Qs)
```
`sellingPricePerTon = purchasePricePerTon · (1 + m)`. Contínua, monotonicamente decrescente, presa em `[mMin, mMax]`; `q = 0 ⇒ 20%` (satisfaz a decisão "estoque zero → 20%" sem ramo especial).

**Defaults propostos (a calibrar em teste, como N/ε/TTL da estabilização):** `Q_escasso = 50 t` (≈2 cargas líquidas de ~25 t → doca quase vazia, margem máxima), `Q_abundante = 500 t` (≈20 cargas → doca farta, margem mínima), `min% = 5`, `max% = 20`. Justificativa registrada aqui e no comentário do `application.yml`.

## Fluxo (camadas)

### Cotação on-demand (leitura)
1. **Controller** (`precificacao/controller`) — `GET /pricing/quote?grainTypeId={}&branchId={}` (`@RequestParam` obrigatórios; ausência → 400 via `@Valid`/binding). Delega ao service, devolve `CotacaoResponse` (200). Sem lógica de negócio.
2. **Service** (`precificacao/service/PrecificacaoService`) — valida grão **ativo** (`GrainTypeRepository`, senão 404) e filial **ativa** (`BranchRepository`, senão 404); resolve a margem vigente (ver componente compartilhado); monta `CotacaoResponse` com `purchasePricePerTon`, `appliedMarginPercent`, `sellingPricePerTon`, `availableQuantity` (a da filial), `grainTypeId`, `branchId`. `@Transactional(readOnly = true)`.
3. **`CalculadoraMargemComponent`** (`precificacao/component`) — **puro** (sem I/O): recebe `q` e o `MargemProperties`, aplica a fórmula, devolve a fração `m`. Unit-testável sem Spring/DB.

### Snapshot congelado na finalização (escrita — integração com `ingestao-estabilizacao`)
No `WeighingFinalizationService.finalizar(...)` (feature de ingestão), **no mesmo `@Transactional`** que já calcula `loadCost` e cria o `WeighingRecord`, antes do `save`: chama a **porta `MargemVigenteProvider`** (declarada **dentro** do módulo de ingestão — ver ADR de DIP), que devolve `MargemVigente{appliedMarginPercent, sellingPricePerTon}` para aquele grão+filial com o **estoque antes desta carga** (a transação ainda está `OPEN`, então já fica fora do `SUM` de `FINISHED`), e grava os dois campos no registro. **Fail-fast**: qualquer exceção aqui faz *rollback* de tudo (sem `WeighingRecord`, sem OPEN→FINISHED) — ver ADR de dependência cruzada.

## Modelo de dados (PostgreSQL / Flyway)
- **`V10__weighing_record_pricing_snapshot.sql`**: `ALTER TABLE weighing_record ADD COLUMN applied_margin_percent NUMERIC(5,2)`, `ADD COLUMN selling_price_per_ton NUMERIC(15,2)`. **Nullable** — registros históricos anteriores à feature não têm snapshot (sem backfill: reprecificar exigiria o estoque histórico daquele instante, não reconstruível; documentado como melhoria). Colunas novas seguem a escala monetária de `load_cost`/`purchasePricePerTon` (`NUMERIC(15,2)`); margem em `NUMERIC(5,2)` (percentual, ex.: `12.34`).
- **Entity `WeighingRecord`**: dois campos novos `appliedMarginPercent` e `sellingPricePerTon`, ambos `@Column(..., updatable = false)` — imutáveis como `loadCost` (a pesagem é fato histórico). Nullable no mapeamento (registros antigos).
- **Nova query de estoque por filial** em `WeighingRecordRepository` (módulo `transaction`, onde a agregação já vive): `sumNetWeightByGrainTypeAndBranch(grainTypeId, branchId)`, **reutilizando o join com `transport_transaction`** já existente e adicionando `and t.branchId = :branchId`. **A filial vem de `TransportTransaction.branchId`** (filial-destino), não de `Scale.branchId`: para pesagens válidas coincidem (a ingestão rejeita divergência), e a query já junta `transport_transaction` — é a fonte única e sem join extra. Índice de apoio `ix_weighing_record_...` já cobre `grain_type_id`; o filtro por filial recai sobre a junção — avaliar índice composto só se profiling pedir (over-engineering agora).
- O `availableQuantity` **global** do `GrainTypeResponse` (via `sumNetWeightByGrainType`) **permanece intacto** — a agregação por filial é **adicional**, não substitui.

## Estrutura de pacotes
```
com.desafio.transporte
├── ingestao/                 # feature JÁ existente — recebe uma adição retroativa:
│   └── spi/                  #   (NOVO) porta declarada pelo CONSUMIDOR (DIP real)
│       ├── MargemVigenteProvider   #   interface que a finalização precisa
│       └── MargemVigente           #   record de retorno { appliedMarginPercent, sellingPricePerTon }
└── precificacao/             # feature NOVA
    ├── controller/           # PricingController (GET /pricing/quote)
    ├── record/               # CotacaoResponse
    ├── service/              # PrecificacaoService — IMPLEMENTA ingestao.spi.MargemVigenteProvider + serve a cotação
    ├── component/            # CalculadoraMargemComponent (fórmula pura)
    └── config/               # MargemProperties (@ConfigurationProperties precificacao.margem) + validação
```
`precificacao/` estende o esboço da constitution (`{service,component}`) com `controller/record/config`, coerente com os demais módulos. Sem `mapper/` — `CotacaoResponse` é **derivado** (não há conversão Entity↔Record), então MapStruct não se aplica. A porta vive em **`ingestao/spi/`** (não em `precificacao/`): quem define o contrato é o consumidor (ingestão), quem implementa é o provedor (precificação) — ver ADR.

## Decisões técnicas (ADR curto)

- **Decisão**: Margem linear com limiares + clamp atrás de `CalculadoraMargemComponent`; parâmetros em `MargemProperties` (`precificacao.margem`).
  **Contexto**: spec exige comportamento decrescente/contínuo/preso e critério configurável e justificado; hardware/negócio ainda calibrando volumes de doca.
  **Consequências**: troca de curva (inverso, step) sem tocar endpoint nem finalização; defaults versionados no yml; componente puro = teste denso de limites/transições.

- **Decisão**: Estoque por filial via **novo método no `WeighingRecordRepository`**, filial derivada de **`TransportTransaction.branchId`**.
  **Contexto**: a margem é por grão+filial; `weighing_record` não tem `branch_id`; a agregação já junta `transport_transaction`.
  **Consequências**: reutiliza o join existente sem coluna redundante; fonte única de filial (a transação); `Scale.branchId` fica como validação de ingestão, não como eixo de agregação.

- **Decisão**: **Inversão de dependência real (DIP)** — a porta `MargemVigenteProvider { MargemVigente margemVigente(Long grainTypeId, Long branchId) }` e seu record de retorno `MargemVigente{ appliedMarginPercent, sellingPricePerTon }` são **declarados dentro de `ingestao-estabilizacao`** (`ingestao/spi/`), o **consumidor** que define o contrato de que precisa; `precificacao` **implementa** essa interface de fora (`PrecificacaoService implements com.desafio.transporte.ingestao.spi.MargemVigenteProvider`). `WeighingFinalizationService` injeta **a porta do próprio módulo**, nunca uma classe de `precificacao`.
  **Contexto**: a finalização (ingestão) passa a precisar da margem; a exigência é DIP de verdade — o consumidor possui a abstração — e não apenas trocar classe concreta por interface no pacote do provedor.
  **Consequências**: a dependência de **compilação** fica **`precificacao → ingestao`** (para o port); **`ingestao` NÃO depende de `precificacao`** (só do seu próprio `ingestao/spi`); o Spring injeta o adaptador em runtime. Sem ciclo: `precificacao → {ingestao.spi, transaction, registration}`, `ingestao → {transaction, registration, seu próprio spi}`. A finalização é testável mockando a porta, sem nenhuma classe de `precificacao`. Ordem de implementação: definir `ingestao/spi` **primeiro**, depois o impl em `precificacao`, por fim ligar na finalização. A semântica "estoque `FINISHED` corrente + fórmula" mora **num único lugar** (o impl da porta), reutilizada pela cotação e pelo snapshot.

- **Decisão**: Snapshot **fail-fast** no mesmo `@Transactional` da finalização; colunas `updatable = false`, nullable para histórico.
  **Contexto**: registro fiscal sem margem/preço é pior que ausência do registro (spec).
  **Consequências**: exceção na resolução da margem → *rollback* completo (transação segue `OPEN`), log ERROR pelo executor (já previsto na ingestão); reprocessamento pela mecânica de lock/buffer abaixo.

- **Decisão**: `CotacaoResponse` derivado, sem MapStruct; endpoint `GET` `readOnly`.
  **Contexto**: cotação é leitura pura, sem Entity correspondente.
  **Consequências**: um record montado no service; contrato documentado no OpenAPI; erros (404 grão/filial) pelo `@RestControllerAdvice` já existente.

- **Decisão**: Validação de config **na subida da aplicação** — checagem cross-field (`Q_escasso < Q_abundante`, `0 ≤ min% ≤ max% ≤ 100`, obrigatórios) no **compact constructor** do record `MargemProperties`, que roda no *bind* do `@ConfigurationProperties` (mais robusto que `@Validated`/JSR-380: não depende do provider no classpath e falha o bind direto).
  **Contexto**: config incoerente (escasso ≥ abundante, limites invertidos) tornaria a curva sem sentido.
  **Consequências**: falha explícita no startup (fail-fast de configuração), não na primeira cotação; defaults do yml sempre válidos.

- **Decisão**: Arredondamento **HALF_UP**, `sellingPricePerTon` em escala 2, `appliedMarginPercent` em escala 2.
  **Contexto**: consistência com `loadCost` (HALF_UP, `NUMERIC(15,2)`) e ausência de ambiguidade na saída.
  **Consequências**: cotação determinística; a mesma regra vale para o snapshot e para a cotação on-demand (mesmo componente).

## Reprocessamento da pesagem abortada (fail-fast) — mecânica + alteração retroativa necessária
A spec pede definir como a pesagem abortada volta a ser processável. **Verificação no código real** (`EstabilizacaoComponent` e `WeighingBufferComponent`), antes de afirmar que "já funciona":

- O marcador de "consumido" é criado com `redis.opsForValue().setIfAbsent(lockKey, "1", properties.ttl())`; o buffer renova a janela com `redis.expire(key, properties.ttl())`. **Confirmado: o marcador NÃO tem TTL próprio — ele reutiliza o mesmíssimo `EstabilizacaoProperties.ttl` do buffer (default 2s).** O `setIfAbsent` fixa o TTL só na criação (não renova nas chamadas seguintes), então o marcador expira ~2s após ser adquirido.
- **Portanto, o retry NÃO é um "mecanismo dedicado já pronto"** — ele hoje só acontece porque, por acidente de configuração compartilhada, o marcador expira junto do horizonte do buffer: se a finalização lança (inclui falha da margem), o buffer não é limpo, o marcador segura ~2s e, como o ESP32 segue a 100ms, a leitura **após** os 2s re-adquire o marcador e re-tenta. Funciona, mas acopla dois concerns distintos num único knob: o TTL do buffer ("sem leitura = caminhão saiu") e o TTL do marcador ("suprimir duplicata / prazo até re-tentar"). Calibrar um mexe no outro.
- **Alteração retroativa necessária em `ingestao-estabilizacao` (NÃO está pronta):** dar ao marcador um **TTL próprio, curto e independente** — nova propriedade `ingestao.estabilizacao.lock-ttl`, usada no `setIfAbsent` do `EstabilizacaoComponent` no lugar de `properties.ttl()`. **Restrição obrigatória**: `lock-ttl` **deve exceder a latência máxima da finalização** (que cresce um pouco com as queries de margem desta feature) — se o marcador expirar durante um `finalizar()` lento, duas execuções concorrentes poderiam entrar (a constraint UNIQUE de `weighing_record` e o `existsBy` ainda barram a dupla persistência, mas é desperdício). Default proposto conservador: manter `lock-ttl = 2s` (preserva o comportamento atual) mas agora **independente do buffer**, calibrável para baixo (ex.: 1s) assim que a latência de finalização for medida — decoupla o retry sem tocar o buffer.
- **Risco residual (inalterado)**: se o caminhão sair na janela de falha antes do retry, o buffer expira por TTL e aquela pesagem se perde — **o mesmo risco já aceito** no trade-off de durabilidade da `ingestao-estabilizacao` (janela detecção↔commit). Fail-fast não cria nova classe de perda; apenas garante que, sem o snapshot obrigatório, nada é gravado.
- **Refinamento deferido**: liberar o marcador proativamente no `catch` para retry imediato (~100ms) em vez de esperar o `lock-ttl` — acelera recuperação, mas exige *backoff*/cap para não virar loop apertado numa falha determinística (a única plausível — config incoerente — já é barrada no startup pela validação de `MargemProperties`, então o retry por `lock-ttl` cobre o caso realista, que é transitório).
- **Tarefa correspondente entra no `tasks.md`**: propriedade `lock-ttl` + alteração no `EstabilizacaoComponent` + teste que cobre expiração independente e a restrição `lock-ttl > latência de finalização`.

## Estratégia de testes (ver `.claude/rules/testing-strategy.md`)
- **`CalculadoraMargemComponent`** (unit puro, sem Spring): clamp inferior (`q ≥ Qa → 5%`), clamp superior e `q = 0` (`→ 20%`), ponto médio, monotonicidade (q menor ⇒ margem ≥), bordas exatas `q = Qs`/`q = Qa`.
- **`MargemProperties`/validação**: config incoerente falha no startup (escasso ≥ abundante, limites fora de faixa).
- **`WeighingRecordRepository`** (`@DataJpaTest` + Testcontainers): `sumNetWeightByGrainTypeAndBranch` só soma `FINISHED` da filial certa; ignora `OPEN`/`CANCELLED`/deletados/outra filial; retorna 0 sem pesagens.
- **`PrecificacaoService`** (unit + Mockito): 404 grão/filial inexistente/inativo; preço de compra 0 → venda 0; monta `CotacaoResponse` correto; determinismo.
- **`WeighingFinalizationService`** (unit, mockando a porta `ingestao.spi.MargemVigenteProvider`): grava `appliedMarginPercent`/`sellingPricePerTon` do que a porta devolveu; **fail-fast** — exceção da porta ⇒ nada persistido, transação não finaliza (nenhum `save`/`finish`). Ajustar os testes existentes da finalização (`WeighingFinalizationServiceTest`) para o novo mock.
- **`EstabilizacaoComponent`** (unit, alteração retroativa do `lock-ttl`): o marcador é criado com o **`lock-ttl` independente**, não com o TTL do buffer; ajustar o teste existente que verifica o `setIfAbsent`.
- **Controller** (`@WebMvcTest`): 200 com corpo, 400 param ausente, 404 mapeado.
- **E2E** (`@SpringBootTest` + Testcontainers): pesa → finaliza com snapshot → cotação on-demand reflete o novo estoque; snapshot do registro **não** muda após nova pesagem alterar o estoque.

## Fora deste plano (herdado da spec)
Relatórios/histórico de margens (`relatorios`); autenticação de balança e idempotência de requisição (`extras`); documentos fiscais/baixa de estoque; backfill do snapshot histórico; curvas não-lineares; outras unidades de peso. A calibração final de `Q_escasso`/`Q_abundante` é feita na fase de implementação/testes.
