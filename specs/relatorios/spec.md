# Spec: relatorios

## Problema
A gestão administrativa precisa enxergar, agregado, o que já está persistido em `WeighingRecord` /
`TransportTransaction` / cadastros (Filial, Fornecedor, Tipo de Grão): quanto foi pesado por filial ao
longo do tempo, qual margem de lucro está sendo efetivamente aplicada por grão (usando o snapshot
congelado da `precificacao`), e quais fornecedores mais entregam volume. É uma feature de **diferencial**
(estatísticas administrativas), não regra de negócio central — consome dados já gravados por
`cadastros`, `ingestao-estabilizacao` e `precificacao`, sem criar nem alterar nenhuma entidade de
domínio.

## Comportamento esperado
Três endpoints de **leitura pura** (`GET`, `@Transactional(readOnly = true)`), todos somente sobre
pesagens de transações `FINISHED` e não deletadas (mesmo filtro já usado nas agregações de estoque
de `WeighingRecordRepository`):

- **Volume de pesagens por filial/período** — `GET /reports/weighing-volume?startDate=&endDate=`
  (ambos opcionais, `Instant` ISO-8601). Agrupa por filial e devolve, por filial: quantidade de
  pesagens e soma do peso líquido (`netWeight`) no período. Sem período informado, cobre todo o
  histórico.
- **Ticket médio de margem aplicada por grão** — `GET /reports/average-margin-by-grain`. Usa o
  **snapshot congelado** (`WeighingRecord.appliedMarginPercent` / `sellingPricePerTon`, gravado pela
  `precificacao` na estabilização), não a cotação on-demand. Agrupa por grão e devolve, por grão: a
  margem média aplicada (%), o preço de venda médio por tonelada e a quantidade de pesagens
  consideradas (`sampleCount`).
- **Ranking de fornecedores por volume entregue** — `GET /reports/supplier-ranking?startDate=&endDate=&limit=`
  (todos opcionais). Agrupa por fornecedor (origem da transação), ordena por peso líquido total
  entregue (desc) e numera a posição (`1..N`); `limit` corta o topo N quando informado.

## Critérios de aceite
- Dado pesagens `FINISHED` em duas filiais diferentes, quando consulto o volume por filial sem
  período, então recebo uma linha por filial com a soma correta de `netWeight` e a contagem correta
  de pesagens; filiais sem nenhuma pesagem não aparecem na lista.
- Dado um período (`startDate`/`endDate`), quando consulto o volume por filial, então só entram
  pesagens com `weighedAt` dentro do intervalo (inclusive nas duas pontas); fora do intervalo, não
  contam.
- Dado grãos com pesagens que já têm snapshot de margem (pós-`precificacao`) e grãos só com pesagens
  históricas sem snapshot, quando consulto a margem média por grão, então grãos com **pelo menos uma**
  pesagem com snapshot aparecem com a média correta; grãos **sem nenhuma** pesagem com snapshot não
  aparecem na lista (não é erro — apenas não há dado a agregar).
- Dado fornecedores com volumes diferentes entregues, quando consulto o ranking, então a lista vem
  ordenada por volume decrescente, com `position` sequencial começando em 1; fornecedores sem nenhuma
  entrega não aparecem.
- Dado `limit=N` no ranking, quando consulto, então recebo no máximo `N` posições (as de maior
  volume); sem `limit`, recebo o ranking completo.
- Dado `startDate` posterior a `endDate` em qualquer um dos dois relatórios com período, quando
  consulto, então recebo 422 (intervalo semanticamente inválido) em vez de uma lista vazia silenciosa.
- Dado `limit <= 0` no ranking de fornecedores, quando consulto, então recebo 422.

## Edge cases
- **Nenhuma pesagem no sistema/no período**: todos os três relatórios devolvem lista vazia (200), não
  erro — ausência de dado não é falha.
- **Grão/filial/fornecedor soft-deletado após ter pesagens históricas**: continua aparecendo no
  relatório com seu nome cadastrado (fato histórico não desaparece por soft delete posterior);
  diferente da regra de estoque (`sumNetWeightByGrainType`), aqui não há necessidade de excluir
  cadastros já removidos, pois o relatório é uma visão de auditoria/histórico, não de disponibilidade
  corrente.
- **`appliedMarginPercent` nulo (pesagens anteriores à `precificacao`)**: excluído do cálculo da média
  por grão — não conta como zero (zeraria artificialmente a média) nem quebra a agregação.
- **Parâmetro de data com formato inválido**: 400 (mesmo comportamento já padronizado no
  `GlobalExceptionHandler` para tipo inválido de `@RequestParam`).
- **`startDate == endDate`**: intervalo de um único instante — válido, não é erro (edge, não exceção).

## Fora de escopo
- **Exportação em arquivo (CSV/PDF/Excel)** dos relatórios — só JSON via API nesta feature.
- **Paginação** — os três relatórios agregam por dimensão (filial/grão/fornecedor), cuja cardinalidade
  é limitada pelo volume de cadastros, não pelo volume de pesagens; paginação fica para se o número de
  filiais/grãos/fornecedores crescer a ponto de justificar.
- **Cotação on-demand histórica** (evolução de preço/margem ao longo do tempo, series temporais) — o
  relatório de margem é um agregado único (média), não uma série; séries temporais ficam como melhoria
  futura.
- **Dashboards visuais/gráficos** — apenas os dados agregados via API; visualização é responsabilidade
  de outra camada (fora do escopo do desafio).
- **Autenticação/autorização de quem acessa os relatórios** — feature `extras`.
- **Novas colunas ou migrations** — os três relatórios são derivados por agregação sobre tabelas já
  existentes; nenhuma escrita, nenhum schema novo.

## Perguntas em aberto
Nenhuma — escopo e comportamento suficientemente claros a partir dos dados já persistidos pelas
features anteriores; decisões de leitura (ex.: manter cadastros soft-deletados visíveis no histórico,
exigir pelo menos uma pesagem para grão aparecer na média) registradas acima como parte do
comportamento esperado.
