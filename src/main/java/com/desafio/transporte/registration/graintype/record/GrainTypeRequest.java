package com.desafio.transporte.registration.graintype.record;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Dados de entrada para criação/atualização de Tipo de Grão. */
public record GrainTypeRequest(

        @NotBlank
        @Size(max = 120)
        String name,

        @NotNull
        @PositiveOrZero
        BigDecimal purchasePricePerTon
) {
}
