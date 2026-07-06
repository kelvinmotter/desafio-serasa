package com.desafio.transporte.registration.scale.record;

/**
 * Dados de saída de Balança devolvidos <b>apenas</b> na criação — inclui a {@code apiKey} gerada
 * pelo servidor. Nenhum outro endpoint (GET/findAll/PUT) expõe este campo (ver {@code ScaleResponse}).
 */
public record ScaleCreatedResponse(
        Long id,
        String externalId,
        Long branchId,
        String apiKey
) {
}
