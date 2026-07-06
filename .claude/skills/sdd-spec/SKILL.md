---
name: sdd-spec
description: Gera artefatos de Spec-Driven Development (constitution, spec, plan, tasks) a partir de um desafio ou requisito ambíguo. Use sempre antes de implementar qualquer feature nova, ou quando o pedido do usuário não tiver critérios de aceite claros.
---

# SDD — Spec-Driven Development

Processo enxuto para transformar um desafio/requisito em especificação estruturada antes de qualquer código ser escrito. A spec é a fonte de verdade — o código é o "como", a spec é o "o quê".

## Quando usar
Sempre que receber um novo desafio, feature ou requisito, antes de escrever qualquer código de implementação.

## Processo

### 1. Constitution (uma vez por projeto)
As regras fundamentais do projeto vivem em `.claude/rules/` (não dentro desta skill), um arquivo por
tópico — ex: `business-rules.md`, `tech-stack.md`. São carregadas sempre, como o CLAUDE.md.
Se ainda não existirem, crie-as perguntando ao usuário:
- **Mission** (em `business-rules.md`): por que este projeto/desafio existe, qual problema resolve
- **Tech Stack** (em `tech-stack.md`): linguagem, frameworks, ferramentas
- **Non-negotiables** (em `business-rules.md`): restrições de negócio, requisitos não-funcionais

Use `templates/constitution.md` como referência de conteúdo, mas distribua entre os arquivos de rules.

### 2. Specify
Para cada novo requisito, crie `specs/<nome-feature>/spec.md` respondendo:
- **O que** o software deve fazer (comportamento, não implementação)
- **Critérios de aceite** no formato dado/quando/então
- **Edge cases** e o que fica **fora de escopo** (decisão consciente, não esquecimento)
- **Perguntas de esclarecimento** ao usuário, se houver ambiguidade real

Use `templates/spec.md`. NÃO prossiga para o plano sem a spec confirmada pelo usuário.

### 3. Plan
Crie `specs/<nome-feature>/plan.md` com:
- 2-3 abordagens de arquitetura possíveis, com trade-offs de cada uma
- Abordagem escolhida e justificativa
- Decisões técnicas relevantes, no formato de ADR curto

Use `templates/plan.md`.

### 4. Tasks
Crie `specs/<nome-feature>/tasks.md`: lista de tarefas pequenas, cada uma implementável e testável isoladamente, em ordem de execução.

### 5. Implement
Implemente task por task, marcando `[x]` em `tasks.md` conforme avança. Ao concluir uma task relevante, sugira rodar o subagente `code-reviewer`.

## Princípios
- Specs enxutas: meia página por feature, não um documento de 10 páginas
- Se a spec for ambígua, pare e pergunte — não assuma e não infira "o que provavelmente o usuário quis dizer"
- Escopo fora da spec deve ser listado explicitamente, não apenas omitido
