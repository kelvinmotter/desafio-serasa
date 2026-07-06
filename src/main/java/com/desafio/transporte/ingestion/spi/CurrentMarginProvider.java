package com.desafio.transporte.ingestion.spi;

/**
 * Porta (SPI) declarada pelo <b>consumidor</b> (ingestão) e implementada pela feature
 * {@code pricing} — inversão de dependência real: a finalização da pesagem precisa da margem
 * vigente para congelar o snapshot fiscal no {@code WeighingRecord}, mas não conhece nem depende de
 * nenhuma classe de {@code pricing}; o Spring injeta o adaptador em runtime.
 *
 * <p>A implementação deriva o estoque corrente do grão <b>naquela filial</b> (transações
 * {@code FINISHED}) e aplica a curva de margem por escassez. Chamada dentro da transação de
 * finalização: como a transação em curso ainda está {@code OPEN}, seu peso não entra no estoque —
 * precifica-se contra a escassez da doca <i>antes</i> desta carga.
 */
public interface CurrentMarginProvider {

    /**
     * Resolve a precificação vigente de um grão numa filial.
     *
     * @param grainTypeId tipo de grão da transação
     * @param branchId    filial-destino da transação (a doca)
     * @return margem aplicada e preço de venda por tonelada, para congelar no {@code WeighingRecord}
     */
    CurrentMargin currentMargin(Long grainTypeId, Long branchId);
}
