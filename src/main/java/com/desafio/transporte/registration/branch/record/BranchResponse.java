package com.desafio.transporte.registration.branch.record;

/** Dados de saída de Filial. */
public record BranchResponse(
        Long id,
        String code,
        String name,
        String city,
        String state,
        String address
) {
}
