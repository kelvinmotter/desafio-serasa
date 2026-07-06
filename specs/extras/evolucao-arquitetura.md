# Evolução da Arquitetura

Documento **descritivo** — consolida num único lugar as melhorias já registradas (e não
implementadas) nas specs anteriores (`ingestao-estabilizacao`, `precificacao`, `relatorios`) mais as
que surgiram nesta feature (`extras`). Nada aqui é trabalho desta feature; é um mapa para priorização
futura.

## Ingestão / buffer de alta frequência

- **Filas em vez de buffer Redis puro** (ex.: Kafka, SQS, ou Redis Streams) entre o ESP32 e a
  estabilização: hoje o Redis List + `SET NX` resolve bem o volume do desafio (100ms/balança), mas
  não dá replay, backpressure explícito nem múltiplos consumidores independentes. Uma fila daria
  durabilidade da leitura bruta (auditoria "o que o hardware realmente enviou", mesmo leituras
  descartadas) e desacoplaria ingestão de estabilização como estágios de pipeline independentes.
- **Atomicidade do buffer (`WeighingBufferComponent.append`)**: hoje `rightPush + trim + expire` são
  três comandos não atômicos (risco aceito, documentado em `ingestao-estabilizacao/plan.md`). Um
  script Lua (`EVAL`) tornaria a operação atômica — hardening de baixo risco, não crítico porque a
  persistência final já é protegida por outra camada (lock + UNIQUE).
- **`lock-ttl` da estabilização com liberação proativa**: hoje o marcador de "pesagem consumida" só
  libera por expiração de TTL; liberar proativamente no `catch` de uma finalização que falhou
  aceleraria o retry (de segundos para ~100ms), desde que com *backoff*/cap para não virar loop
  apertado (registrado em `precificacao/plan.md`).

## Autenticação de balança (`extras` — o que ficou de fora desta feature)

- **Rotação/reset de `apiKey`**: hoje gerada uma vez no `create` e imutável; um endpoint dedicado de
  regeneração (com invalidação síncrona do cache, não só TTL) cobriria vazamento de credencial sem
  precisar soft-deletar e recriar a `Scale`.
- **Assinatura HMAC / anti-replay criptográfico**: o `apiKey` estático em header é suficiente para o
  escopo do desafio, mas não protege contra captura de tráfego (replay de uma requisição inteira,
  não só da chave). HMAC por requisição (com nonce/timestamp assinados) fecharia essa lacuna.
- **Spring Security / múltiplos esquemas de auth**: se a API crescer para múltiplos consumidores com
  necessidades de auth distintas (usuários humanos nos cadastros, parceiros externos em relatórios),
  vale migrar de uma checagem manual no service para uma `SecurityFilterChain` de verdade.
- **Invalidação de cache verdadeiramente síncrona**: hoje `evict` no `update`/`delete` é best-effort
  (uma instância); num cenário multi-instância, um Pub/Sub Redis (`PUBLISH scale:auth:invalidate`)
  propagaria a invalidação para todas as instâncias, fechando a janela de TTL.

## Idempotência / retentativa

- **Deduplicação durável (Postgres) para retries de longo prazo**: a dedup atual é só em memória do
  Redis (TTL curto, pensado para retry de rede pontual). Se o requisito evoluir para "nunca
  reprocessar a mesma leitura mesmo com o Redis reiniciando", precisaria de um registro durável — mas
  isso reintroduz I/O síncrono pesado no caminho fire-and-forget, então só vale a pena se o cenário
  de perda do Redis virar um risco real medido (hoje é aceito).
- **Nonce estruturado no payload do ESP32**: se o firmware puder evoluir, um campo de sequência
  monotônica por balança tornaria a deduplicação **por conteúdo** confiável (hoje inviável, ver
  `spec.md`), simplificando a necessidade do header dedicado.

## Precificação

- **Cache da cotação** (`GET /pricing/quote`), se a leitura de estoque por filial virar gargalo —
  hoje é cálculo on-demand sem cache (registrado em `precificacao/plan.md`).
- **Backfill do snapshot histórico**: `WeighingRecord`s anteriores à introdução de
  `appliedMarginPercent`/`sellingPricePerTon` ficam `NULL` — reprecificar exigiria o estoque
  histórico daquele instante, que não é trivialmente reconstruível sem um histórico de séries
  temporais de estoque.
- **Outras curvas de margem** (não-linear, por faixa/degrau) além da linear com clamp — o
  `CalculadoraMargemComponent` já é isolado propositalmente para permitir a troca sem tocar no
  endpoint nem na finalização.

## Relatórios / observabilidade

- **Séries temporais de margem/preço** (evolução ao longo do tempo, não só o agregado atual) —
  registrado em `relatorios/spec.md`.
- **Cotação on-demand histórica** (reconstruir a cotação que teria sido aplicada num instante
  passado) — depende do mesmo histórico de estoque mencionado no backfill acima.

## Cadastros

- **Bloqueio de deleção de `Scale` por `WeighingRecord` associado**: hoje o `delete` de balança não
  verifica pesagens vinculadas (TODO explícito no `ScaleService`); religar esse bloqueio quando fizer
  sentido no ciclo de vida do hardware (ex.: balança desativada mas com histórico).
- **Outras unidades de peso** além de tonelada — cadastros e cálculos assumem tonelada como unidade
  única; suporte a outras unidades exigiria normalização em todos os pontos de cálculo (custo,
  margem, estoque).

## Como priorizar

Nenhum item acima é bloqueante para o desafio. Critério sugerido para priorização futura: (1) risco
de segurança real (HMAC/anti-replay, rotação de chave) antes de (2) escala/performance (filas, cache
de cotação, invalidação multi-instância) antes de (3) completude de dados históricos (backfill,
séries temporais) — nessa ordem, porque segurança e correção pesam mais que otimização quando ainda
não há evidência de gargalo real.
