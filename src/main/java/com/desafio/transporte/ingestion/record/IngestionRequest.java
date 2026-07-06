package com.desafio.transporte.ingestion.record;

import com.desafio.transporte.registration.truck.validation.ValidPlate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/**
 * Leitura enviada pelo ESP32 a cada 100ms enquanto há caminhão sobre a balança.
 * {@code id} é o hash externo da Balança (Scale), {@code plate} a placa do caminhão e
 * {@code weight} o peso bruto lido, em toneladas.
 */
public record IngestionRequest(

        @NotBlank
        String id,

        @NotBlank
        @ValidPlate
        String plate,

        @NotNull
        @Positive
        BigDecimal weight
) {
}
