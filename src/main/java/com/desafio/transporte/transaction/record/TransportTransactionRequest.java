package com.desafio.transporte.transaction.record;

import jakarta.validation.constraints.NotNull;

/** Dados de entrada para abertura de uma Transação de Transporte. */
public record TransportTransactionRequest(

        @NotNull
        Long truckId,

        @NotNull
        Long grainTypeId,

        @NotNull
        Long branchId,

        @NotNull
        Long supplierId
) {
}
