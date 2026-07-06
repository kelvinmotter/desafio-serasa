# Sistema de Pesagem de Grãos

Contexto de negócio e stack: veja @.claude/rules/business-rules.md e @.claude/rules/tech-stack.md

## Fluxo de trabalho (Spec-Driven Development)
Antes de implementar qualquer feature, siga este fluxo — nunca pule direto pra implementação:
1. **Specify** — subagente `analista` (carrega skill `sdd-spec`) → `specs/<feature>/spec.md`
2. **Plan** — arquitetura e trade-offs → `specs/<feature>/plan.md`
3. **Tasks** — quebra em tarefas verificáveis → `specs/<feature>/tasks.md`
4. **Implement** — task por task, `code-reviewer` ao final de cada task relevante

Não avance de fase sem eu confirmar a fase anterior.

## Ordem sugerida das features (specs)
1. `cadastros` — Caminhão, Tipo de Grão, Filial, Balança, Transação de Transporte
2. `ingestao-estabilizacao` — endpoint ESP32 + algoritmo de estabilização (núcleo da avaliação)
3. `precificacao` — margem de lucro dinâmica por escassez
4. `relatorios` — estatísticas administrativas
5. `extras` — autenticação de balança, idempotência/retentativa, evolução da arquitetura

## Quando usar cada subagente/skill
| Situação | Use |
|---|---|
| Requisito ambíguo, precisa virar spec | subagente `analista` |
| Terminei de implementar uma task | subagente `code-reviewer` |
| Preciso escrever/revisar testes unitários | subagente `test-writer` |
| Dúvida de arquitetura/ADR | skill `engineering:architecture` |
| Dúvida de estratégia de teste | skill `engineering:testing-strategy` |

## Definition of Done
- [ ] Spec em `specs/<feature>/spec.md` aprovada
- [ ] Plano de arquitetura documentado
- [ ] Código implementado conforme a spec
- [ ] Testes cobrindo happy path + edge cases (especialmente estabilização)
- [ ] Review do `code-reviewer` sem pendências críticas (🔴)
- [ ] README atualizado com decisões, trade-offs e diagrama de arquitetura
