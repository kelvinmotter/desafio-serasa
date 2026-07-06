# Tasks: relatorios

Referência: `spec.md` + `plan.md`. Sem migration (leitura pura sobre tabelas existentes). Convenções de
teste em `.claude/rules/testing-strategy.md`. `code-reviewer` ao final de cada fase.

## Fase 1 — Repositório de agregação
- [x] **T1.1 — `ReportRepository` com as 3 queries + projeções.** Interface `Repository<WeighingRecord,
  Long>` em `relatorios/repository`: `weighingVolumeByBranch(startDate, endDate)`,
  `averageMarginByGrain()`, `supplierVolumeRanking(startDate, endDate)`, cada uma com sua interface de
  projeção aninhada (`WeighingVolumeByBranch`, `AverageMarginByGrain`, `SupplierVolume`). Verificação:
  `ReportRepositoryTest` (`@DataJpaTest` + Testcontainers) — agrupamento correto por dimensão; filtro
  `FINISHED`/não-deletado; filtro de período (dentro/fora/bordas inclusive) nas duas queries que aceitam
  período; grão sem snapshot de margem não aparece; dimensão sem nenhuma pesagem não aparece; ranking
  ordenado decrescente por volume. `code-reviewer` ao final.

## Fase 2 — Service e contrato de saída
- [x] **T2.1 — Records de resposta.** `WeighingVolumeReportItem`, `GrainMarginReportItem`,
  `SupplierRankingItem` em `relatorios/record`. Verificação: compila; usados pelos testes do service e
  do controller.
- [x] **T2.2 — `ReportService`.** `@Transactional(readOnly = true)`: valida `startDate <= endDate`
  (422 via `UnprocessableEntityException` quando ambos presentes e invertidos) nos dois relatórios com
  período; valida `limit == null || limit > 0` (422) no ranking; mapeia projeção → record de saída com
  arredondamento HALF_UP escala 2 na margem/preço médios; aplica `limit` e numera `position` (1-based)
  no ranking. Verificação: `ReportServiceTest` (unit + Mockito) — 422 nos dois casos de validação;
  arredondamento correto; corte e numeração do ranking; delega corretamente ao repositório sem
  parâmetros. `code-reviewer` ao final.

## Fase 3 — Endpoint HTTP
- [x] **T3.1 — `ReportController`.** 3 `@GetMapping` sob `/reports` (`/weighing-volume`,
  `/average-margin-by-grain`, `/supplier-ranking`), `@RequestParam(required = false)` para
  `startDate`/`endDate`/`limit`; delega ao service; OpenAPI (`@Tag`/`@Operation`/`@ApiResponses`:
  200/400/422). Verificação: `ReportControllerTest` (`@WebMvcTest`) — 200 com corpo nos 3 endpoints;
  400 para data em formato inválido; 422 propagado do service mockado. `code-reviewer` ao final.

## Fase 4 — E2E e documentação
- [x] **T4.1 — E2E.** `@SpringBootTest` + Testcontainers (Postgres+Redis, reusa seed V7): persiste
  pesagens em filiais/fornecedores/grãos distintos (com e sem snapshot de margem) e confere que os 3
  endpoints devolvem os agregados esperados via `MockMvc`/`TestRestTemplate`.
- [x] **T4.2 — README.** Seção "Relatórios" com as 3 rotas, o que cada uma agrega e a decisão de não
  filtrar soft-deletados nesta feature; atualizar o índice de features/DoD se aplicável. `code-reviewer`
  final da feature.
