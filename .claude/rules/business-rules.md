# Regras de Negócio — Sistema de Pesagem de Grãos

## Mission
Empresa de transporte de grãos com múltiplas filiais precisa de um backend confiável para receber
leituras de peso de balanças automatizadas (ESP32 + LPR), filtrar o ruído das oscilações do hardware
ainda não calibrado, e armazenar apenas pesagens estabilizadas — permitindo calcular custo da carga
e aplicar a política de precificação da empresa.

## Regras inegociáveis
- ESP32 envia `{ id, plate, weight }` a cada 100ms enquanto houver caminhão sobre a balança
- Comunicação é fire-and-forget: a balança NÃO espera resposta do servidor — endpoint de ingestão
  deve responder rápido (202 Accepted), sem lógica de negócio síncrona pesada
- Persistência só ocorre com peso estabilizado — critério de estabilização precisa ser explícito,
  configurável e justificado por escrito
- Persistir: placa, peso bruto estabilizado, tara (do cadastro), peso líquido, hora/data,
  id da balança, tipo de grão, custo da carga
- Margem de lucro sempre entre 5% e 20%, inversamente proporcional à quantidade disponível do grão
  na doca (quanto mais escasso, maior a margem)
- Múltiplas balanças podem enviar dados simultaneamente — solução precisa ser concorrente/thread-safe
- Cadastros: Caminhão, Tipo de Grão, Filial, Balança, Transação de Transporte

## Convenções gerais de cadastro
- **Unidade padrão de peso: tonelada** (tara, pesos, preço por tonelada). Suporte a outras unidades fica para o futuro.
- **Soft delete** em todos os cadastros via `deletedAt`; **deleção física é bloqueada quando há histórico associado** (ex: transações), para preservar rastreabilidade.

## Fora do escopo do hardware
Não é necessário simular fisicamente a balança — apenas chamadas HTTP ao endpoint de ingestão.
