package com.desafio.transporte.pricing.record;

import java.math.BigDecimal;

/**
 * Cotação on-demand do preço de venda de um grão numa filial, derivada do estoque no momento da
 * consulta (nada congelado). Todos os pesos em toneladas; valores monetários por tonelada.
 *
 * @param grainTypeId         tipo de grão cotado
 * @param branchId            filial (doca) considerada
 * @param purchasePricePerTon preço de compra por tonelada (do cadastro do grão)
 * @param appliedMarginPercent margem aplicada em % (ex.: {@code 12.50})
 * @param sellingPricePerTon  preço de venda por tonelada = compra × (1 + margem)
 * @param availableQuantity   estoque disponível do grão naquela filial (base da escassez)
 */
public record QuoteResponse(
        Long grainTypeId,
        Long branchId,
        BigDecimal purchasePricePerTon,
        BigDecimal appliedMarginPercent,
        BigDecimal sellingPricePerTon,
        BigDecimal availableQuantity
) {
}
