package com.desafio.transporte.registration.truck.record;

import java.math.BigDecimal;

/** Dados de saída de Caminhão. A placa é devolvida na forma normalizada. */
public record TruckResponse(
        Long id,
        String plate,
        BigDecimal tare
) {
}
