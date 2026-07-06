package com.desafio.transporte.registration.truck.record;

import com.desafio.transporte.registration.truck.validation.ValidPlate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** Dados de entrada para criação/atualização de Caminhão. */
public record TruckRequest(

        @NotBlank
        @ValidPlate
        String plate,

        @NotNull
        @Positive
        BigDecimal tare
) {
}
