package com.desafio.transporte.transaction.record;

import com.desafio.transporte.transaction.entity.TransactionStatus;

import java.time.Instant;

/** Dados de saída de uma Transação de Transporte. */
public record TransportTransactionResponse(
        Long id,
        Long truckId,
        Long grainTypeId,
        Long branchId,
        Long supplierId,
        TransactionStatus status,
        Instant startedAt,
        Instant endedAt
) {
}
