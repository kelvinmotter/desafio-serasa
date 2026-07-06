# Plan: extras

Referência: `specs/extras/spec.md`. Stack fixada pela constitution: Java 25, Spring Boot 4.1, Redis
(buffer de ingestão), Postgres/Flyway, camadas por feature. Features anteriores (`cadastros`,
`ingestao-estabilizacao`, `precificacao`) já implementadas (migrations V1–V10). Este plano fecha o
**como** de auth de balança e idempotência de ingestão, e a estrutura do documento de evolução.

**Fora de discussão (já decidido na spec):** header dedicado para auth (`X-Scale-Api-Key`, corpo
inalterado); header dedicado para idempotência (`Idempotency-Key`, opcional, sem dedup por
conteúdo); `apiKey` gerada pelo servidor, exposta só no `create`.

## 1. Autenticação de balança

### Abordagens consideradas
**Opção A (ESCOLHIDA): `apiKey` por Scale + cache Redis com TTL, validada no `IngestaoService`.**
- Prós: reusa a infra Redis já presente (sem dependência nova); cache evita 1 SELECT indexado por
  leitura (a cada 100ms/balança) no caminho síncrono; TTL curto limita a janela de "chave revogada
  ainda aceita" sem precisar de invalidação distribuída.
- Contras: TTL introduz uma janela (pequena) de chave desatualizada; mitigado por invalidação ativa
  no `update`/`delete` da Scale (best-effort — remove a entrada do cache, não espera propagação).

**Opção B: Spring Security (filter chain + `ApiKeyAuthenticationFilter`).**
- Prós: padrão de mercado, extensível para múltiplos esquemas de auth no futuro.
- Contras: **nenhuma dependência de Security no `pom.xml` hoje**; adicionar o starter só para um
  endpoint puxa configuração de `SecurityFilterChain`, sessão, CSRF etc. — overhead desproporcional
  ao escopo (um único endpoint, uma única credencial estática). Descartada por ora; registrada no
  documento de evolução caso a API cresça para múltiplos esquemas/usuários.

**Opção C: validação sem cache, sempre via `ScaleRepository` (SELECT a cada leitura).**
- Prós: mais simples, sem risco de cache desatualizado.
- Contras: SELECT indexado a cada 100ms por balança ativa é aceitável em volume baixo, mas o
  endpoint já é desenhado para não fazer I/O síncrono pesado (regra inegociável) — descartada em
  favor do cache, que é barato de implementar reusando o Redis já presente.

### Decisão
Opção A. Componente `ScaleAuthComponent` (`ingestao/component`, já que o consumidor é a ingestão):
- `boolean isAuthorized(String scaleExternalId, String apiKey)`.
- Cache: chave Redis `scale:auth:{externalId}` → valor = `apiKey` vigente, TTL curto (`ingestao.auth.cache-ttl`,
  default `60s`). Em cache miss, consulta `ScaleRepository.findByExternalIdAndDeletedAtIsNull`
  (já existe, usado na finalização) e popula o cache; `Scale` inexistente/soft-deleted → **não** cacheia
  positivo nem negativo (evita amplificar enumeração e mantém simples; falha rápido no path do banco,
  que já é o caminho raro).
- Invalidação: `ScaleService.update`/`delete` chama `scaleAuthComponent.evict(externalId)` (e,
  se o `externalId` mudar no update, invalida o antigo também) — best-effort, reduz (não elimina) a
  janela do TTL.
- Header: `X-Scale-Api-Key` (constante em `IngestaoController`), extraído via `@RequestHeader(required = false)`
  (ausência é um caso de negação, não um erro de binding 400 — mapeado explicitamente a 401 pelo service,
  não pelo Bean Validation, para manter consistência semântica: chave ausente é o mesmo tratamento que
  chave errada).
- Falha de auth → `UnauthorizedException` (nova, `common/exception`) → `GlobalExceptionHandler` mapeia
  para **401**, corpo `ApiError` padrão, mensagem genérica ("credencial inválida") — nunca revela se o
  `id` existe ou não (mitiga enumeração de balanças).

### Modelo de dados
- **`V11__scale_add_api_key.sql`**: `ALTER TABLE scale ADD COLUMN api_key VARCHAR(64)`; backfill das
  linhas existentes (seed de `cadastros`) com uma chave gerada por `UPDATE` na própria migration
  (`gen_random_uuid()`, extensão `pgcrypto` — ativar se ainda não estiver; alternativa sem extensão:
  `md5(random()::text || clock_timestamp()::text)`, mais simples e suficiente para o escopo, evitando
  dependência de extensão); depois `ALTER COLUMN api_key SET NOT NULL` e `UNIQUE (api_key)`.
- **Entity `Scale`**: campo `apiKey` (`@Column(name = "api_key", nullable = false, length = 64, updatable = false)`)
  — imutável pelo `update` comum (rotação fica fora de escopo; se precisar mudar, é via ação dedicada
  futura, não pelo `PUT` genérico).
- **Geração**: no `create`, `ScaleService` gera a chave (`UUID.randomUUID().toString().replace("-", "")`,
  simples, sem dependência nova) **antes** de persistir — não delega ao banco (mais fácil de testar
  unitariamente sem Testcontainers).
- **Mapper**: `ScaleMapper.toResponse` (o `ScaleResponse` comum, usado por `GET`/`findAll`/`update`)
  **ignora** `apiKey` (`@Mapping(target = "apiKey", ignore = true)`) — nunca aparece fora do create.
  Novo record `ScaleCreatedResponse extends`-like (na prática, um record próprio com todos os campos de
  `ScaleResponse` + `apiKey`) devolvido **só** pelo `POST /scales`, via mapper dedicado
  `toCreatedResponse(Scale)` (também MapStruct, sem `ignore`).

## 2. Idempotência / retentativa na ingestão

### Abordagens consideradas
**Opção A (ESCOLHIDA): dedup por `Idempotency-Key` via `SET NX` no Redis, TTL curto, antes do `append` no buffer.**
- Prós: reusa o mesmo padrão já usado pelo lock de estabilização (`setIfAbsent`); operação atômica,
  thread-safe entre balanças concorrentes; não interfere na janela deslizante em si (dedup acontece
  **antes** de tocar o buffer).
- Contras: mais uma chave Redis por leitura (quando o header vem preenchido) — custo desprezível.

**Opção B: idempotência via tabela Postgres (`idempotency_key` com UNIQUE + upsert).**
- Prós: durabilidade mais forte que Redis (sobrevive a um restart do Redis).
- Contras: escrita síncrona em Postgres no caminho fire-and-forget de cada leitura — viola a regra
  inegociável de resposta rápida sem I/O de negócio pesado. Descartada.

**Opção C: deduplicar por conteúdo (scale+plate+weight+bucket de tempo).**
- Descartada na spec: leituras legitimamente repetidas durante a estabilização têm o mesmo peso;
  dedup por conteúdo derrubaria leituras válidas. Não reconsiderada aqui.

### Decisão
Opção A. No `IngestaoService.receber(...)`, **antes** de chamar `buffer.append(...)`:
- Se o header `Idempotency-Key` (via `@RequestHeader(required = false)` no controller, repassado ao
  service) estiver presente: `redis.opsForValue().setIfAbsent("idem:" + key, "1", idempotencyProperties.ttl())`.
  Se retornar `false` (chave já vista), a leitura é descartada silenciosamente (log em DEBUG, não
  ERROR — é o caminho esperado de uma retentativa) e o método retorna sem tocar o buffer; o controller
  ainda responde 202 (do ponto de vista do emissor, a leitura foi aceita — retentar é seguro).
- Se o header estiver ausente: comportamento inalterado (sem dedup), como já era.
- TTL de deduplicação: nova propriedade `ingestao.idempotencia.ttl`, default `5s` — cobre o retry de
  uma falha de rede pontual (o ESP32 manda a cada 100ms; 5s é uma folga generosa para timeout+retry
  de HTTP) sem reter memória por muito tempo. Calibração final registrada como nota, mesmo padrão de
  `window`/`tolerance`/`ttl` da estabilização.
- Namespace de chave `idem:` isolado do buffer (`weighing:`) e do lock de estabilização (`weighing:lock:`)
  — sem colisão de espaço de chaves.

## Estrutura de pacotes (adições)
```
com.desafio.transporte
├── common/exception/
│   └── UnauthorizedException.java        # NOVO — 401 no GlobalExceptionHandler
├── ingestao/
│   ├── component/
│   │   └── ScaleAuthComponent.java        # NOVO — auth + cache Redis
│   ├── config/
│   │   └── IngestaoSegurancaProperties.java  # NOVO — cache-ttl (auth) + ttl (idempotência)
│   ├── controller/IngestaoController.java     # alterado: headers X-Scale-Api-Key / Idempotency-Key
│   └── service/IngestaoService.java           # alterado: valida auth, aplica dedup
└── registration/scale/
    ├── entity/Scale.java                  # alterado: campo apiKey
    ├── mapper/ScaleMapper.java            # alterado: ignore apiKey no toResponse; novo toCreatedResponse
    ├── record/ScaleCreatedResponse.java   # NOVO
    ├── service/ScaleService.java          # alterado: gera apiKey no create; evict no update/delete
    └── controller/ScaleController.java    # alterado: POST devolve ScaleCreatedResponse
```

## Decisões técnicas (ADR curto)

- **Decisão**: Auth de balança via `apiKey` estático em header + cache Redis com TTL, sem Spring Security.
  **Contexto**: um único endpoint, uma única credencial por Scale, infra Redis já presente; adicionar
  Security só para isso é desproporcional ao escopo do desafio.
  **Consequências**: simples de testar e revisar; janela de TTL para revogação (aceita e documentada);
  evolução para Security/HMAC fica registrada no documento de evolução se a superfície de auth crescer.

- **Decisão**: Chave ausente ou inválida → 401 **genérico**, sem diferenciar "balança não existe" de
  "chave errada".
  **Contexto**: diferenciar os dois permitiria enumerar `externalId`s válidos por tentativa e erro.
  **Consequências**: mensagem de erro única; logs internos (não expostos na resposta) podem detalhar
  o motivo para observabilidade.

- **Decisão**: `apiKey` gerada pelo servidor (`UUID` sem hífen), imutável após o `create`, exposta
  **apenas** na resposta do `create`.
  **Contexto**: regra do projeto de nunca vazar campo sensível fora do mapper de exclusão; rotação
  fora de escopo.
  **Consequências**: se a chave vazar, o único jeito de trocar é fora de escopo desta feature (soft
  delete + recriar a Scale) — registrado como limitação no documento de evolução.

- **Decisão**: Idempotência via header opcional + `SET NX` no Redis, TTL curto e independente do
  buffer/lock de estabilização.
  **Contexto**: retentativa de rede é o caso a cobrir; dedup por conteúdo é inviável (ver spec);
  não pode adicionar I/O síncrono pesado em Postgres.
  **Consequências**: dedução best-effort (memória do Redis, não durável entre reinícios) — aceitável
  porque o pior caso de uma dedup perdida é reprocessar a MESMA leitura física, que a janela deslizante
  já absorve sem duplicar o `WeighingRecord` final (a rede de segurança de persistência única
  permanece intacta e é quem garante correção; a dedup na ingestão é só uma otimização de ruído no
  buffer, não a última linha de defesa).

- **Decisão**: Namespaces de chave Redis separados (`scale:auth:`, `idem:`, `weighing:`, `weighing:lock:`).
  **Contexto**: evitar colisão e facilitar TTLs/políticas de expiração independentes por concern.
  **Consequências**: nenhuma mudança nos namespaces existentes; fácil de auditar por prefixo.

## Estratégia de testes (ver `.claude/rules/testing-strategy.md`)
- **`ScaleAuthComponent`** (unit, Redis pode ser mockado via `StringRedisTemplate`/Mockito ou testado
  com Testcontainers-Redis se já houver infra equivalente no projeto — seguir o padrão usado em
  `WeighingBufferComponentTest`): cache miss consulta repositório e popula cache; cache hit não
  consulta repositório; Scale inexistente/soft-deleted → não autorizado, sem cache positivo;
  `evict` remove a entrada.
- **`IngestaoService`** (unit + Mockito): header ausente → `UnauthorizedException` antes de tocar o
  buffer; header inválido → idem; header válido → segue o fluxo normal (buffer + executor); dedup:
  primeira chamada com `Idempotency-Key` processa, segunda com a mesma chave é no-op (buffer não
  recebe append na segunda); sem `Idempotency-Key`, múltiplas leituras iguais são todas processadas.
- **`IngestaoControllerTest`** (`@WebMvcTest`): 401 mapeado a partir de `UnauthorizedException`;
  headers repassados corretamente ao service (mock).
- **`ScaleService`/`ScaleServiceTest`**: `create` gera `apiKey` não-nula/única (formato esperado);
  `update`/`delete` chamam evict (verificar interação com o mock do component).
- **`ScaleMapperTest`/`ScaleControllerTest`**: resposta de `POST` contém `apiKey`; resposta de
  `GET`/`findAll`/`PUT` não contém `apiKey` (serialização JSON não inclui o campo).
- **`GlobalExceptionHandlerTest`**: `UnauthorizedException` → 401 com corpo `ApiError` padrão.
- **E2E** (`@SpringBootTest` + Testcontainers, estendendo `IngestaoE2ETest`): leitura sem header → 401,
  nada no buffer; leitura com header correto → 202, buffer populado; retentativa com mesma
  `Idempotency-Key` → buffer não cresce.

## Fora deste plano (herdado da spec)
Rotação/reset de `apiKey`; auth de usuário nos cadastros; HMAC/anti-replay; dedup por conteúdo;
qualquer item do documento de evolução da arquitetura (é descritivo).
