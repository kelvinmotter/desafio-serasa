package com.desafio.transporte.registration.scale.record;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Dados de entrada para criação/atualização de Balança. */
public record ScaleRequest(

        @NotBlank
        @Size(max = 128)
        String externalId,

        @NotNull
        Long branchId
) {
}
