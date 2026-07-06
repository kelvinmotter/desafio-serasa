# Tasks: extras

Referência: `spec.md` + `plan.md`. Ordem sequencial por dependência. Cada tarefa é pequena,
implementável e testável isoladamente. Ao concluir uma tarefa relevante, rodar revisão de código.
Marcar `[x]` conforme avança. Convenções de teste em `.claude/rules/testing-strategy.md`.

## Fase 0 — `apiKey` da balança (pré-requisito da auth)
- [x] **T0.1 — Migration V11.** `V11__scale_add_api_key.sql`: `ALTER TABLE scale ADD COLUMN api_key VARCHAR(64)`;
  backfill das linhas existentes com chave única (sem depender de extensão `pgcrypto`: usar
  `md5(random()::text || clock_timestamp()::text || id::text)`); depois `SET NOT NULL` + `UNIQUE`.
  Verificação: Flyway aplica; `flyway:validate` ok.
- [x] **T0.2 — Campo `apiKey` na entity `Scale` + geração no `create`.** `@Column(name = "api_key", nullable = false,
  length = 64, updatable = false)`; `ScaleService.create` gera a chave (`UUID` sem hífen) antes de
  persistir. Verificação: `@DataJpaTest` — persiste/relê `apiKey`; unicidade (constraint) rejeita
  duplicata (cenário de teste sintético).
- [x] **T0.3 — `ScaleCreatedResponse` + mapper dedicado.** Novo record com todos os campos de
  `ScaleResponse` + `apiKey`; `ScaleMapper.toCreatedResponse(Scale)` (sem ignore); `ScaleMapper.toResponse`
  passa a ignorar `apiKey` explicitamente. `ScaleController.create` devolve `ScaleCreatedResponse`;
  demais endpoints continuam com `ScaleResponse`. Verificação: `ScaleControllerTest` — JSON do `POST`
  contém `apiKey`; JSON de `GET`/`findAll`/`PUT` não contém o campo.

## Fase 1 — Autenticação de balança na ingestão
- [x] **T1.1 — `UnauthorizedException` + handler 401.** Nova exceção em `common/exception`; handler em
  `GlobalExceptionHandler` mapeando para 401 com `ApiError` padrão (mensagem genérica, sem detalhar
  motivo). Verificação: `GlobalExceptionHandlerTest` — exceção mapeada a 401.
- [x] **T1.2 — `ScaleAuthComponent`.** `ingestao/component/ScaleAuthComponent`: `isAuthorized(scaleExternalId, apiKey)`
  com cache Redis (`scale:auth:{externalId}`, TTL `ingestao.auth.cache-ttl` default 60s), cache miss
  consulta `ScaleRepository`; Scale inexistente/soft-deleted → não autorizado, sem cache. `evict(externalId)`
  para invalidação. Nova propriedade em `IngestaoSegurancaProperties` (`ingestao.auth.cache-ttl`).
  Verificação: unit — cache hit não consulta repositório; cache miss consulta e popula; inexistente/soft-deleted
  não autoriza e não cacheia; `evict` remove a entrada.
- [x] **T1.3 — Invalidação no `ScaleService`.** `update`/`delete` chamam `scaleAuthComponent.evict(...)`
  (externalId antigo e novo, se mudou no update). Verificação: `ScaleServiceTest` — verifica interação
  com o mock do component.
- [x] **T1.4 — Validação no `IngestaoController`/`IngestaoService`.** Header `X-Scale-Api-Key`
  (`@RequestHeader(required = false)`) repassado ao service; `IngestaoService.receber` valida via
  `ScaleAuthComponent` **antes** de tocar o buffer — ausência ou inválida ⇒ `UnauthorizedException`.
  Verificação: `IngestaoServiceTest` — header ausente/inválido não chama `buffer.append`; header válido
  segue o fluxo normal. `IngestaoControllerTest` — 401 fim-a-fim com auth mockado.

## Fase 2 — Idempotência/retentativa na ingestão
- [x] **T2.1 — `IngestaoSegurancaProperties.idempotencyTtl` + dedup no `IngestaoService`.** Header opcional
  `Idempotency-Key`; `redis.opsForValue().setIfAbsent("idem:" + key, "1", ttl)` **antes** de `buffer.append`;
  chave já vista ⇒ descarta (log DEBUG), não chama `buffer.append`, controller ainda responde 202.
  Sem header ⇒ comportamento inalterado. TTL default `5s`. Verificação: unit — primeira chamada com a
  chave processa (buffer recebe append); segunda chamada com a mesma chave é no-op (buffer não recebe
  append de novo); sem header, leituras repetidas com o mesmo peso são todas processadas (regressão do
  comportamento atual).
- [x] **T2.2 — E2E de auth + idempotência.** Estender `IngestaoE2ETest` (Testcontainers Postgres+Redis):
  leitura sem header de auth → 401, buffer vazio; leitura com auth correta → 202, buffer populado;
  retentativa com mesma `Idempotency-Key` → buffer não cresce. `code-reviewer` ao final da Fase 2.

## Fase 3 — Documento de evolução da arquitetura
- [x] **T3.1 — `specs/extras/evolucao-arquitetura.md`.** Consolidar as "melhorias registradas" já
  espalhadas em `ingestao-estabilizacao/plan.md` e `precificacao/plan.md` (atomicidade do buffer via
  Lua script, bloqueio de delete de Scale por WeighingRecord, refinamento do retry por liberação
  proativa do lock, backfill do snapshot histórico, cache de cotação, histórico de margens/relatórios,
  outras curvas de margem, outras unidades de peso) + as novas desta feature (filas em vez de buffer
  Redis puro, rotação de `apiKey`/HMAC/anti-replay, Spring Security se a auth crescer). Documento
  **descritivo**, sem implementação.

## Fase 4 — Fechamento
- [x] **T4.1 — README + Definition of Done.** Seção "Extras" no README: auth de balança (header,
  geração/exposição única da `apiKey`, cache+TTL, 401 genérico), idempotência (header opcional,
  dedup via Redis, TTL, por que não é dedup por conteúdo), link para o documento de evolução. DoD da
  feature (spec aprovada, plano documentado, código conforme spec, testes happy+edge, review sem 🔴,
  README atualizado). Revisão final.
