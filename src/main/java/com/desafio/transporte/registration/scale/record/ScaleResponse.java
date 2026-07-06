package com.desafio.transporte.registration.scale.record;

/** Dados de saída de Balança. */
public record ScaleResponse(
        Long id,
        String externalId,
        Long branchId
) {
}
