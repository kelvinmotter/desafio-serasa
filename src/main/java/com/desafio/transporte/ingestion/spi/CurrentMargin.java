package com.desafio.transporte.ingestion.spi;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Snapshot de precificação vigente devolvido pela porta {@link CurrentMarginProvider} no momento da
 * finalização de uma pesagem. Contém o que a ingestão precisa congelar no {@code WeighingRecord},
 * já calculado pelo provedor (feature {@code pricing}) — a ingestão apenas persiste, sem
 * conhecer a fórmula.
 *
 * @param appliedMarginPercent margem aplicada, em % (ex.: {@code 12.34} = 12,34%)
 * @param sellingPricePerTon   preço de venda por tonelada congelado = preço de compra × (1 + margem)
 */
public record CurrentMargin(
        BigDecimal appliedMarginPercent,
        BigDecimal sellingPricePerTon
) {
    // Blindagem do contrato: um snapshot fiscal nunca pode nascer com campo nulo. Se o provedor
    // devolvesse null, o fail-fast dispara já aqui (na construção), não silenciosamente na persistência.
    public CurrentMargin {
        Objects.requireNonNull(appliedMarginPercent, "appliedMarginPercent");
        Objects.requireNonNull(sellingPricePerTon, "sellingPricePerTon");
    }
}
