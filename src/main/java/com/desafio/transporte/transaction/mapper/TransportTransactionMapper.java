package com.desafio.transporte.transaction.mapper;

import com.desafio.transporte.transaction.entity.TransportTransaction;
import com.desafio.transporte.transaction.record.TransportTransactionRequest;
import com.desafio.transporte.transaction.record.TransportTransactionResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * Conversão Entity ↔ Record da Transação. O request só traz as 4 referências; status/startedAt/endedAt
 * são controlados pelo service e pela máquina de estados, nunca vindos do front.
 */
@Mapper(componentModel = "spring")
public interface TransportTransactionMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "startedAt", ignore = true)
    @Mapping(target = "endedAt", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    TransportTransaction toEntity(TransportTransactionRequest request);

    TransportTransactionResponse toResponse(TransportTransaction entity);

    List<TransportTransactionResponse> toResponseList(List<TransportTransaction> entities);
}
