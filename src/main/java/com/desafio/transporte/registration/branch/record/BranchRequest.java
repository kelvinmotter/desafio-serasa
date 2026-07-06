package com.desafio.transporte.registration.branch.record;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Dados de entrada para criação/atualização de Filial. */
public record BranchRequest(

        @NotBlank
        @Size(max = 30)
        String code,

        @NotBlank
        @Size(max = 120)
        String name,

        @NotBlank
        @Size(max = 120)
        String city,

        @NotBlank
        @Pattern(regexp = "[A-Z]{2}", message = "UF deve ter 2 letras maiúsculas")
        String state,

        @NotBlank
        @Size(max = 255)
        String address
) {
}
