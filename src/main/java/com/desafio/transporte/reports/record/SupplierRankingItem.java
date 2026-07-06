package com.desafio.transporte.reports.record;

import java.math.BigDecimal;

/**
 * Item do ranking de fornecedores por volume entregue (peso líquido total, em toneladas), ordenado
 * decrescente. {@code position} é 1-based e atribuída pelo {@code ReportService} após aplicar o
 * corte por {@code limit}, se informado.
 */
public record SupplierRankingItem(
        Integer position,
        Long supplierId,
        String supplierName,
        BigDecimal totalNetWeight,
        Long weighingCount) {
}
