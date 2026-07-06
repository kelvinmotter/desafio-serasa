# Spec: ingestao-estabilizacao

## Problema
O núcleo do desafio: o ESP32 de cada balança envia leituras de peso bruto a cada 100ms enquanto houver caminhão sobre a balança, em modo *fire-and-forget* (não espera resposta de negócio). Como o hardware não está calibrado, os valores oscilam. O sistema precisa **receber** essas leituras de alta frequência (múltiplas balanças em paralelo), **filtrar o ruído**, detectar automaticamente quando o peso **estabilizou**, e só então **persistir uma única pesagem** — criando um `WeighingRecord` vinculado à `TransportTransaction` OPEN daquele caminhão e finalizando essa transação (OPEN → FINISHED). Sem sinalização explícita de fim: a estabilização é inferida das próprias leituras (janela estável) e/ou da expiração do buffer (TTL) quando o caminhão sai da balança.

## Comportamento esperado
- **Endpoint de ingestão** recebe do ESP32 o payload `{ id, plate, weight }`, onde `id` = `externalId` da Balança (Scale), `plate` = placa do caminhão, `weight` = peso bruto lido (toneladas). Responde **202 Accepted** rápido, sem lógica de negócio síncrona pesada: apenas normaliza a placa, registra a leitura no buffer da balança+placa e retorna. Estabilização e persistência acontecem **fora do caminho síncrono** da requisição.
- **Buffer por balança+placa**: cada par (`scale`, `plate`) tem sua própria janela deslizante de leituras recentes, isolada e thread-safe, para suportar múltiplas balanças/caminhões simultâneos. O buffer tem **TTL nativo** que o limpa quando param de chegar leituras (caminhão saiu sem sinalizar fim).
- **Detecção de estabilização** analisa a janela de leituras e decide quando o peso está estável, de forma **explícita, configurável e justificada por escrito** (business-rules). Nesta spec só se define o *comportamento* do critério (janela de N leituras dentro de uma tolerância; ruído/oscilação filtrado; peso estabilizado é um valor único derivado da janela). **O algoritmo concreto, os parâmetros default (N, tolerância, TTL) e as 2–3 abordagens alternativas com trade-offs serão propostos e justificados em `plan.md`** — não são escolhidos aqui.
- **Ao estabilizar** (uma única vez por pesagem), o sistema:
  1. Localiza a `TransportTransaction` **OPEN** correspondente ao caminhão da `plate` (vínculo leitura↔transação descrito abaixo);
  2. Cria um `WeighingRecord` persistido com: `plate`, **peso bruto estabilizado**, **tara** (obtida do cadastro do Truck), **peso líquido** (bruto − tara), **data/hora** da pesagem (timestamp do servidor no momento da estabilização), **id da balança** (Scale), **tipo de grão** (da transação) e **custo da carga** (custo-base = `peso líquido × purchasePricePerTon` do grão da transação; a margem de venda é aplicada depois pela feature `precificacao`, que consome este custo-base sem recalculá-lo);
  3. **Finaliza a transação** via a máquina de estados existente (`TransactionStateMachine.finish`: OPEN → FINISHED, `endedAt` preenchido).
- **Vínculo leitura↔transação**: a leitura chega por `plate` (identificador do caminhão) + `id`/`externalId` (identifica a Scale e sua Filial). A pesagem é associada à **única `TransportTransaction` com `status = OPEN` daquele caminhão** (a que representa a viagem em andamento retornando à doca) — unicidade garantida por invariante de banco no agregado `transaction` (ver Contratos de integração), então não há desambiguação em runtime. A **Filial da balança é validada contra a filial-destino da transação**: divergência → pesagem rejeitada (ver edge cases). O tipo de grão do `WeighingRecord` vem da transação, não do payload.
- **Derivação de estoque passa a valer**: a partir desta feature, `availableQuantity` de `GrainType` deixa de retornar sempre 0 — passa a somar o **peso líquido** dos `WeighingRecord` de transações com `status = FINISHED`, agregado por tipo de grão (contrato reservado na feature `cadastros`).

## Critérios de aceite
- Dado uma balança e um caminhão com `TransportTransaction` OPEN, quando o ESP32 envia leituras via `POST` de ingestão, então cada requisição responde **202 Accepted** rapidamente e a leitura é registrada no buffer daquela balança+placa, sem persistir pesagem ainda.
- Dado um fluxo de leituras oscilando e depois se estabilizando (janela de N leituras dentro da tolerância), quando a estabilização é detectada, então **um único** `WeighingRecord` é persistido com peso bruto estabilizado, tara do cadastro, peso líquido = bruto − tara, data/hora, id da balança, tipo de grão e custo da carga; e a `TransportTransaction` correspondente passa a `FINISHED` com `endedAt` preenchido.
- Dado leituras com ruído/oscilação acima da tolerância, quando ainda não houve janela estável, então **nada é persistido** e o buffer segue acumulando.
- Dado uma pesagem já estabilizada e persistida para um caminhão/transação, quando novas leituras da mesma janela chegam, então **não** é criado um segundo `WeighingRecord` para a mesma pesagem (persistência única).
- Dado `WeighingRecord`(s) de transações `FINISHED` de um tipo de grão, quando consulto o `GrainType`, então `availableQuantity` reflete a **soma do peso líquido** desses registros (não mais 0).

## Edge cases
- **Nenhuma transação OPEN para a placa**: leituras chegam para um caminhão sem viagem em andamento → não persiste `WeighingRecord`; leitura descartada/registrada como anomalia (sem quebrar o 202). *(Como sinalizar isso ao operador fica para `relatorios`/`extras`.)*
- **Mais de uma transação OPEN para o mesmo caminhão**: prevenido na origem — o agregado `TransportTransaction` garante, por **invariante de banco** (índice único parcial em `truck_id WHERE status = 'OPEN' AND deleted_at IS NULL`), no máximo uma transação OPEN por caminhão. A ingestão assume essa unicidade; não há desambiguação em runtime. *(Alteração no módulo `transaction` — ver Contratos de integração.)*
- **Filial da balança ≠ filial-destino da transação**: divergência indica erro de cadastro/configuração → pesagem **rejeitada** e registrada como anomalia (mesmo padrão dos demais descartes), em vez de gravar um vínculo errado.
- **`externalId` (balança) desconhecido**: leitura de balança não cadastrada → descartada (não há Scale/Filial para contextualizar). *(Autenticação/autorização de balança é feature `extras`; aqui só o mínimo: balança inexistente não gera pesagem.)*
- **`plate` desconhecida** (caminhão não cadastrado): sem Truck → sem tara → não persiste.
- **Leituras após a transação já `FINISHED`**: a transação não está mais OPEN → ignorar (não reabrir, não duplicar `WeighingRecord`); a máquina de estados já rejeita transição a partir de estado terminal.
- **Caminhão sai sem estabilizar** (leituras cessam antes de janela estável): buffer expira por **TTL** sem gerar pesagem — nenhuma persistência, sem buffer órfão.
- **Payload inválido** (`weight` ausente/negativo, `plate` malformada, campo faltando): rejeitado na borda → 400, sem tocar o buffer.
- **Rajada concorrente de várias balanças/placas**: buffers isolados por balança+placa; estabilização de uma não interfere na outra (thread-safety).

## Fora de escopo
- **Cálculo da margem de lucro dinâmica e precificação** (feature `precificacao`) — o `WeighingRecord` reserva o campo *custo da carga*; a semântica exata desse valor está nas perguntas abaixo.
- **Relatórios e estatísticas administrativas** (feature `relatorios`) — inclui como expor leituras descartadas/anômalas ao operador.
- **Autenticação/autorização de balança** e **idempotência/retentativa robusta** (feature `extras`) — aqui só o mínimo para garantir *persistência única* da pesagem; deduplicação de requisições HTTP repetidas do ESP32 não é resolvida nesta feature.
- **Simulação física da balança** — apenas chamadas HTTP ao endpoint de ingestão.
- **Escolha e parametrização do algoritmo de estabilização** — decidido em `plan.md` (esta spec fixa só o comportamento e os critérios de aceite).

## Contratos de integração (confirmados com a feature `cadastros`)
- **Entidade `WeighingRecord`** é criada nesta feature, com **FK para `TransportTransaction`** (vínculo `WeighingRecord → TransportTransaction`). O campo de **peso líquido** de `WeighingRecord` é a fonte da derivação de `availableQuantity` em `GrainType`: soma do peso líquido dos `WeighingRecord` de transações com `status = FINISHED`, agregada por tipo de grão. Nomes e vínculo idênticos ao reservado em `specs/cadastros/spec.md` (seção "Contratos de integração").
- **Gatilho automático de finalização**: a transição OPEN → FINISHED — que na feature `cadastros` só existia via endpoint manual — passa a ser **disparada por esta feature** ao estabilizar a pesagem, reutilizando `TransactionStateMachine.finish` (preenche `endedAt`).
- **Invariante "uma transação OPEN por caminhão"**: enforced no agregado `TransportTransaction` (módulo `transaction`) via **índice único parcial** `truck_id WHERE status = 'OPEN' AND deleted_at IS NULL`. É **pré-requisito** desta feature — a regra de negócio (caminhão só recebe nova demanda após descarregar) tem que ser garantida na origem, não remediada na ingestão. Adição retroativa à feature `cadastros`, também registrada em `specs/cadastros/spec.md` (nova migration no módulo `transaction`).

## Decisões confirmadas (revisão da spec — Kelvin)
- **Custo da carga (`WeighingRecord`)**: persistir **agora** o **custo-base** = `peso líquido × purchasePricePerTon` do grão (dado já disponível na estabilização, via `GrainType` da transação). **Não** fica nulo. A feature `precificacao` consome esse custo-base para aplicar a margem por cima, sem recalculá-lo.
- **Uma transação OPEN por caminhão**: vira **invariante de banco** no agregado `transaction` (índice único parcial `truck_id WHERE status = 'OPEN' AND deleted_at IS NULL`), não um curativo na ingestão. A ingestão assume unicidade. Ver Contratos de integração.
- **Filial da balança × filial-destino da transação**: divergência → **rejeitar** a pesagem e registrar como anomalia (mesmo padrão dos demais descartes). Não aceitar "com aviso" — pesagem em filial errada é erro de cadastro/configuração.
- **Data/hora da pesagem**: **timestamp do servidor** no momento da estabilização (não vem no payload do ESP32).
- **Requisitos não-funcionais**: endpoint de ingestão com **latência baixa** (só buffer + 202, sem I/O de negócio síncrono); **thread-safety** para balanças concorrentes; **persistência única** por pesagem. Deduplicação de requisições HTTP idênticas (retentativa do ESP32) fica em `extras`.

## Melhorias registradas (não resolver agora)
- Sinalização explícita de anomalias de ingestão (placa/balança desconhecida, ambiguidade) para o operador → `relatorios`/`extras`.
- Idempotência de nível de requisição (chave de idempotência por leitura/janela) → `extras`.
- Suporte a outras unidades de peso além de tonelada.
