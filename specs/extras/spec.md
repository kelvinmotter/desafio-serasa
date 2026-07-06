# Spec: extras

## Problema
Três itens de fechamento, na ordem de valor pro desafio: (1) o endpoint de ingestão hoje aceita
qualquer `{ id, plate, weight }` sem checar se quem está enviando é uma balança autorizada —
qualquer cliente HTTP pode injetar leituras falsas em nome de uma `Scale` existente; (2) a
comunicação ESP32→servidor é fire-and-forget (a balança não espera resposta) e sobre uma rede que
pode falhar, então o ESP32 pode **retentar** a mesma leitura — hoje a persistência final já é única
(constraint UNIQUE em `WeighingRecord` + lock atômico na estabilização), mas não há proteção
equivalente **na ingestão em si** (a leitura retransmitida entra de novo no buffer/janela); (3) as
specs anteriores (`ingestao-estabilizacao`, `precificacao`) foram acumulando "melhorias registradas"
espalhadas — este documento reúne essas evoluções num único lugar, sem implementá-las.

## Comportamento esperado

### 1. Autenticação de balança
- Toda requisição a `POST /ingestao/readings` deve trazer uma credencial da balança num **header**
  (`X-Scale-Api-Key`) — o **corpo não muda** (`{ id, plate, weight }` é regra inegociável do
  business-rules e não é alterado por esta feature).
- Cada `Scale` (cadastro) passa a ter uma `apiKey` própria, gerada automaticamente pelo servidor no
  `create` (a balança não escolhe a própria chave). A chave é devolvida **apenas na resposta do
  `create`** — nunca em `GET`/`findAll`/`update` (mesmo padrão de "campo que não pode ir pro front":
  exclusão via `@Mapping(ignore = true)` no mapper, nunca filtragem manual).
- A validação compara o header com a `apiKey` da `Scale` cujo `externalId` é o `id` do payload. Se
  a `Scale` não existir, estiver soft-deleted, ou a chave não bater, a requisição é rejeitada **antes**
  de tocar o buffer — não é fire-and-forget para requisições não-autenticadas.
- Rotação/reset de chave fica fora de escopo (ver Fora de escopo).

### 2. Idempotência / retentativa na ingestão
- Requisições de ingestão podem opcionalmente trazer um header `Idempotency-Key` — um identificador
  único **por leitura física** gerado pelo emissor (ESP32 ou o cliente que retenta). Como o corpo
  `{ id, plate, weight }` não tem campo de sequência/timestamp, não é possível deduplicar de forma
  confiável **apenas pelo conteúdo** (durante a estabilização, é normal e esperado que várias leituras
  consecutivas tenham exatamente o mesmo peso — deduplicar por conteúdo derrubaria leituras
  legítimas). Por isso a chave de idempotência é um **header dedicado**, complementar à persistência
  única já existente (lock atômico + UNIQUE em `WeighingRecord`), não um substituto dela.
- Quando o header vem preenchido: a primeira requisição com aquela chave é processada normalmente
  (202, entra no buffer); requisições subsequentes com a **mesma chave**, dentro da janela de
  deduplicação, são reconhecidas como retentativa e respondidas com 202 **sem** reentrar no buffer
  (no-op idempotente).
- Quando o header vem **ausente**: o comportamento é o mesmo de hoje (sem deduplicação na ingestão) —
  o header é opcional para não quebrar um ESP32 que ainda não o envia; a persistência final continua
  protegida pelo mecanismo já existente.
- A janela de deduplicação é curta e configurável (mesmo padrão do `application.yml` da
  estabilização) — grande o suficiente para cobrir o retry de uma falha de rede pontual, pequena o
  suficiente para não represar memória do Redis indefinidamente.

### 3. Documento de evolução da arquitetura
- Markdown curto (não implementado) reunindo as melhorias já registradas nas specs anteriores
  (`ingestao-estabilizacao`, `precificacao`) e as que surgirem aqui — filas em vez de buffer Redis
  puro, cache de cotação, backfill de snapshot histórico, hardening de atomicidade, etc.

## Critérios de aceite
- Dado um `X-Scale-Api-Key` correto para o `id` (externalId) do payload, quando envio uma leitura,
  então recebo 202 e a leitura entra no buffer normalmente (comportamento inalterado).
- Dado um `X-Scale-Api-Key` ausente, quando envio uma leitura, então recebo 401 e **nada** é anexado
  ao buffer.
- Dado um `X-Scale-Api-Key` incorreto (não bate com a `Scale` do `id`), quando envio uma leitura,
  então recebo 401 e nada é anexado ao buffer.
- Dado um `id` (externalId) que não corresponde a nenhuma `Scale` ativa, quando envio uma leitura
  (com qualquer header), então recebo 401 (não 404 — não expõe se a balança existe).
- Dado o cadastro de uma nova `Scale`, quando crio via `POST`, então a resposta contém a `apiKey`
  gerada; uma consulta subsequente (`GET`/`findAll`) da mesma balança **não** contém `apiKey`.
- Dado um header `Idempotency-Key` repetido dentro da janela de deduplicação, quando envio duas
  leituras idênticas (ou com pequenas variações de peso) com a mesma chave, então a segunda é
  aceita com 202 mas **não** duplica entrada no buffer (a janela deslizante não ganha uma leitura
  extra pela retentativa).
- Dado o mesmo header `Idempotency-Key` reenviado **após** a janela de deduplicação expirar, quando
  envio a leitura de novo, então ela é tratada como uma leitura **nova** (comportamento correto para
  o caso raro de reuso de chave após expiração — ver edge cases).
- Dado nenhum header `Idempotency-Key`, quando envio leituras repetidas (com o mesmo peso, como é
  normal durante a estabilização), então todas são aceitas e anexadas ao buffer normalmente
  (comportamento inalterado — a deduplicação é opt-in).

## Edge cases
- **Balança soft-deleted**: `id` corresponde a uma `Scale` com `deletedAt` preenchido → 401 (tratada
  como inexistente para fins de auth).
- **Chave revogada por update**: se a `apiKey` de uma `Scale` puder ser trocada no futuro (fora de
  escopo agora, ver abaixo), o cache de autenticação não pode servir uma chave antiga além de um TTL
  curto — documentado como risco aceito com TTL, não invalidação instantânea garantida (ver plan.md).
- **Corrida entre duas requisições com a mesma `Idempotency-Key`** (ESP32 retentando em paralelo, ex.:
  timeout curto e nova tentativa antes da resposta da primeira): a deduplicação usa uma operação
  atômica (`SET NX`) — só uma das duas é tratada como "primeira".
- **`Idempotency-Key` reaproveitada por outro emissor/leitura diferente dentro da janela** (colisão
  indevida): risco aceito — a responsabilidade de gerar chaves únicas por leitura é do emissor; o
  servidor não valida unicidade global além da janela de deduplicação.
- **Header de auth em endpoints de cadastro de `Scale`** (`POST/GET/PUT/DELETE /scales`): fora de
  escopo — a autenticação por `apiKey` é exclusiva do endpoint de ingestão; os cadastros continuam
  sem autenticação (mesmo estado atual do restante da API, que não tem AuthN/AuthZ de usuário).

## Fora de escopo
- **Rotação/reset de `apiKey`** de uma `Scale` existente — hoje a chave é gerada uma vez no `create`
  e não muda; endpoint de regeneração fica para uma evolução futura (mencionar no documento de
  evolução).
- **Autenticação/autorização de usuário** nos endpoints de cadastro/relatórios — só a ingestão ganha
  autenticação nesta feature.
- **Assinatura HMAC / anti-replay criptográfico** — a auth por `apiKey` estático em header é
  suficiente para o escopo do desafio; alternativas mais fortes ficam registradas no documento de
  evolução.
- **Deduplicação por conteúdo** (sem header) — decisão explícita: não é confiável dado o formato do
  payload (ver Comportamento esperado).
- **Implementação de qualquer item do documento de evolução da arquitetura** — o documento é
  descritivo, não prescreve trabalho desta feature.

## Perguntas em aberto (assumidas para não travar a implementação — sinalizar se divergir)
- Nome do header de auth: assumido `X-Scale-Api-Key` (não há convenção anterior no projeto).
- Nome do header de idempotência: assumido `Idempotency-Key` (convenção comum de mercado, ex.: Stripe).
- TTL da janela de deduplicação: assumido curto (segundos, configurável) — calibração final na
  implementação/testes, mesmo padrão adotado para `ingestao.estabilizacao` no `plan.md` anterior.
