# Spec: cadastros

## Problema
O sistema de pesagem de grãos precisa de um conjunto de cadastros base (agregados) que sustentam todo o restante do fluxo: sem eles não há como associar uma leitura de balança a uma tara, a um tipo de grão, a um fornecedor ou a uma filial. Esta feature entrega o CRUD desses agregados — Caminhão, Tipo de Grão, Filial, Fornecedor, Balança e Transação de Transporte — expondo dados via Record (nunca Entity) e persistindo em PostgreSQL. Nenhuma regra de ingestão, estabilização ou precificação faz parte desta feature — aqui só se cadastra e mantém o dado.

## Comportamento esperado
Cada cadastro expõe operações CRUD via REST (Controller → Service → Repository), recebendo e devolvendo **Record** (request/response), com conversão Entity↔Record por MapStruct. `create` retorna 201 com o Record criado; `get`/`list` retornam 200; `update` retorna 200; `delete` (soft) retorna 204. Entradas são validadas via `@Valid`; violação retorna 400.

- **Caminhão (Truck)** — Create/Read/Update/Delete/List.
  - Entrada (`TruckRequest`): `plate`, `tare`. Saída (`TruckResponse`): `id`, `plate`, `tare`.
  - `id` próprio gerado; `plate` é o **identificador único** do caminhão. `tare` (peso do veículo vazio, em toneladas) é usada depois no cálculo de peso líquido (fora desta feature).
  - **Formato da placa**: aceita **Mercosul** (`AAA0A00`) e **formato antigo** (`AAA0000`); armazenada em **maiúsculas, sem espaços/hífen** (normalizada na entrada). Formato inválido → 400.
- **Tipo de Grão (GrainType)** — Create/Read/Update/Delete/List.
  - Entrada (`GrainTypeRequest`): `name`, `purchasePricePerTon`. Saída (`GrainTypeResponse`): `id`, `name`, `purchasePricePerTon`, `availableQuantity` (derivado, somente leitura).
  - **Não** possui campo de quantidade editável. `availableQuantity` é **derivada**: soma do **peso líquido** dos registros de pesagem (`WeighingRecord`, entidade futura) vinculados a Transações de Transporte com `status = FINISHED`, por tipo de grão. Retorna **0** enquanto não houver pesagens. Nunca alterada manualmente — ajustes futuros só por baixa de estoque / nota de perda (fora desta feature).
- **Filial (Branch)** — Create/Read/Update/Delete/List.
  - Entrada (`BranchRequest`): `code`, `name`, `city`, `state` (UF), `address`. Saída (`BranchResponse`): `id` + os mesmos campos.
- **Fornecedor (Supplier)** — Create/Read/Update/Delete/List. *(extra além do desafio)*
  - Entrada (`SupplierRequest`): `code`, `name`, `city`, `state` (UF), `address`. Saída (`SupplierResponse`): `id` + os mesmos campos.
  - Representa a origem da coleta do grão (fazenda/produtor terceiro/cooperativa) — não é uma filial. A coleta é fornecedor → filial, não filial → filial.
- **Balança (Scale)** — Create/Read/Update/Delete/List.
  - Entrada (`ScaleRequest`): `externalId`, `branchId`. Saída (`ScaleResponse`): `id`, `externalId`, `branchId`.
  - `id` é a PK interna gerada pela aplicação. `externalId` é o **hash de identificação externa** enviado pelo ESP32 na ingestão: é cadastrado, **pode ser modificado**, e tem **constraint de unicidade** (não pode repetir).
  - Toda balança pertence a exatamente uma Filial (`branchId`). É a origem das leituras do ESP32 (ingestão fora desta feature).
- **Transação de Transporte (TransportTransaction)** — Create/Read/Update/Delete/List + transições de estado.
  - Entrada de abertura (`TransportTransactionRequest`): `truckId`, `grainTypeId`, `branchId`, `supplierId`. Saída (`TransportTransactionResponse`): `id`, `truckId`, `grainTypeId`, `branchId`, `supplierId`, `status`, `startedAt`, `endedAt`.
  - Relaciona Caminhão + Tipo de Grão + Filial (destino) + Fornecedor (origem da coleta).
  - **Estados**: `OPEN` → `FINISHED` | `CANCELLED`.
    - **Invariante**: no máximo **uma** transação `OPEN` por caminhão (`truckId`) simultaneamente — o caminhão só recebe nova demanda após descarregar/finalizar a anterior. Garantido por **índice único parcial** `truck_id WHERE status = 'OPEN' AND deleted_at IS NULL`; abrir uma 2ª transação `OPEN` para o mesmo caminhão → 409. *(Adição retroativa exigida pela feature `ingestao-estabilizacao`, que depende dessa unicidade para vincular a leitura à transação sem ambiguidade — ver `specs/ingestao-estabilizacao/spec.md`.)*
    - Abertura: ao **cadastrar** a transação, `status = OPEN` e `startedAt` é preenchido.
    - Fim: `status = FINISHED` e `endedAt` preenchido quando a **pesagem é finalizada** (após a balança estabilizar — o gatilho vem da feature de ingestão/estabilização; nesta feature o endpoint de finalização existe, mas o disparo automático pela pesagem é integrado depois).
    - Cancelamento: `status = CANCELLED` a partir de `OPEN`.

## Critérios de aceite
- Dado `plate` em formato Mercosul ou antigo e `tare` > 0, quando crio um Caminhão, então a placa é normalizada (maiúsculas, sem espaços) e ele é persistido e retornado como `TruckResponse` com `id` gerado (201).
- Dado um Caminhão existente, quando consulto/atualizo/deleto por `id`, então recebo o Record / o registro atualizado (200) / soft delete (204).
- Dado `name` e `purchasePricePerTon` ≥ 0, quando crio um Tipo de Grão, então ele é persistido e `availableQuantity` é calculado (0 quando não há transações) (201).
- Dado `code`, `name`, `city`, `state`, `address` válidos, quando crio uma Filial, então ela é persistida e retornada (201).
- Dado `code`, `name`, `city`, `state`, `address` válidos, quando crio um Fornecedor, então ele é persistido e retornado (201).
- Dado uma Filial existente, quando crio uma Balança com `externalId` inédito referenciando essa `branchId`, então a Balança é persistida vinculada à Filial (201).
- Dado Caminhão, Tipo de Grão, Filial e Fornecedor existentes, quando abro uma Transação de Transporte, então ela é criada com `status = OPEN` e `startedAt` preenchido (201).
- Dado uma Transação `OPEN`, quando finalizo, então `status = FINISHED` e `endedAt` é preenchido (200); quando cancelo, então `status = CANCELLED` (200).
- Dado qualquer request com campo obrigatório ausente ou inválido, quando envio ao endpoint, então recebo 400 sem persistir nada.

## Edge cases
- **Placa duplicada**: create/update com `plate` já existente (após normalização) → 409 (constraint de unicidade).
- **Placa em formato inválido** (não Mercosul nem antigo): rejeitada → 400.
- **`externalId` de balança duplicado**: create/update com hash já usado → 409 (constraint de unicidade).
- **Tara ≤ 0**: rejeitada → 400 (`tare` deve ser > 0).
- **Preço negativo** (`purchasePricePerTon` < 0): rejeitado → 400.
- **Tentativa de setar `availableQuantity` manualmente**: campo é somente leitura/derivado; valor enviado no request é ignorado (não altera estoque).
- **Balança sem filial** (`branchId` nulo → 400; `branchId` inexistente → 422/404).
- **Referência inexistente ao abrir transação** (`truckId`/`grainTypeId`/`branchId`/`supplierId` inexistente) → 422/404.
- **Deletar Tipo de Grão, Caminhão, Filial, Fornecedor ou Balança com Transações associadas**: bloquear deleção física → 409; soft delete mantém histórico consistente.
- **Transação `OPEN` (sem fim)**: estado válido em andamento; não pode ser deletada sem confirmação.
- **Finalizar/cancelar transação já `FINISHED` ou `CANCELLED`**: transição inválida → 409.
- **Abrir 2ª transação `OPEN` para o mesmo caminhão**: viola o invariante de unicidade → 409 (índice único parcial `truck_id WHERE status = 'OPEN'`).
- **Registro inexistente** em get/update/delete → 404.

## Fora de escopo
- Ingestão de leituras do ESP32 e algoritmo de estabilização de peso (feature `ingestao-estabilizacao`).
- Cálculo de peso líquido, custo da carga e margem de lucro / precificação (feature `precificacao`).
- Documentos fiscais, baixa de estoque e nota de perda que ajustam a quantidade da doca — a derivação da quantidade fica exposta aqui, mas a mecânica de ajuste é futura.
- Relatórios e estatísticas administrativas (feature `relatorios`).
- Autenticação de balança, idempotência/retentativa (feature `extras`).
- Buffer Redis — não é usado por cadastros, que persistem direto em PostgreSQL.

## Contratos de integração (a confirmar antes da feature de ingestão)
- **`availableQuantity` ↔ `WeighingRecord`**: a derivação soma o **peso líquido** de `WeighingRecord` (entidade a ser criada na feature `ingestao-estabilizacao`) vinculados a `TransportTransaction` com `status = FINISHED`, agregado por tipo de grão. Enquanto não houver `WeighingRecord`, retorna **0**. Este contrato (nome da entidade, vínculo `WeighingRecord → TransportTransaction`, campo de peso líquido) precisa ser **confirmado antes de implementar a ingestão**.
- **Gatilho de finalização da Transação**: nesta feature o `FINISHED`/`endedAt` é acionado por endpoint manual; a transição automática ao fim da pesagem estabilizada (via `WeighingRecord`) entra na feature de ingestão.

## Melhorias registradas (não resolver agora)
- **LGPD**: a placa do veículo é dado rastreável; avaliar retenção/mascaramento e base legal em iteração futura.
- **Outras unidades de peso** além de tonelada.
- **Ajuste de estoque** via documentos fiscais (baixa/nota de perda).
