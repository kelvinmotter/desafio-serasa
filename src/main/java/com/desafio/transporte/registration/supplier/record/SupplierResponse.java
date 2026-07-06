package com.desafio.transporte.registration.supplier.record;

/** Dados de saída de Fornecedor. */
public record SupplierResponse(
        Long id,
        String code,
        String name,
        String city,
        String state,
        String address
) {
}
