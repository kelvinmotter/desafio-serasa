package com.desafio.transporte.registration.graintype.record;

import java.math.BigDecimal;

/**
 * Dados de saída de Tipo de Grão. {@code availableQuantity} é derivado (somente leitura):
 * soma do peso líquido das pesagens de transações FINISHED — 0 enquanto não houver pesagens.
 */
public record GrainTypeResponse(
        Long id,
        String name,
        BigDecimal purchasePricePerTon,
        BigDecimal availableQuantity
) {
}
