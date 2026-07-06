package com.desafio.transporte.reports.record;

import java.math.BigDecimal;

/**
 * Item do relatório de margem média aplicada por tipo de grão. Calculado sobre o
 * <b>snapshot congelado</b> na estabilização ({@code appliedMarginPercent}/{@code sellingPricePerTon}
 * do {@code WeighingRecord}), não sobre a cotação on-demand — reflete o que foi efetivamente aplicado
 * às pesagens já realizadas. {@code sampleCount} é o número de pesagens com snapshot consideradas.
 */
public record GrainMarginReportItem(
        Long grainTypeId,
        String grainTypeName,
        BigDecimal averageMarginPercent,
        BigDecimal averageSellingPricePerTon,
        Long sampleCount) {
}
