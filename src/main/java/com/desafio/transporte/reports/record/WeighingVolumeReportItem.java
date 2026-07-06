package com.desafio.transporte.reports.record;

import java.math.BigDecimal;

/**
 * Item do relatório de volume de pesagens por filial: quantidade de pesagens e peso líquido total
 * ({@code netWeight}, em toneladas) no período consultado (ou em todo o histórico, se sem período).
 */
public record WeighingVolumeReportItem(
        Long branchId,
        String branchName,
        Long weighingCount,
        BigDecimal totalNetWeight) {
}
