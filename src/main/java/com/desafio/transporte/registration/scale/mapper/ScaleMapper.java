package com.desafio.transporte.registration.scale.mapper;

import com.desafio.transporte.registration.scale.entity.Scale;
import com.desafio.transporte.registration.scale.record.ScaleCreatedResponse;
import com.desafio.transporte.registration.scale.record.ScaleRequest;
import com.desafio.transporte.registration.scale.record.ScaleResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.List;

/**
 * Conversão Entity ↔ Record de Balança. Identidade/auditoria e soft delete nunca vêm do request.
 * {@code apiKey} nunca é aceito do request (gerada pelo servidor) e só sai no {@code toCreatedResponse}
 * — {@code ScaleResponse} (usado por GET/findAll/PUT) nem declara o campo, então não há como vazar.
 */
@Mapper(componentModel = "spring")
public interface ScaleMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    @Mapping(target = "apiKey", ignore = true)
    Scale toEntity(ScaleRequest request);

    ScaleResponse toResponse(Scale entity);

    /** Resposta exclusiva do {@code create}: inclui a {@code apiKey} recém-gerada. */
    ScaleCreatedResponse toCreatedResponse(Scale entity);

    List<ScaleResponse> toResponseList(List<Scale> entities);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    void updateEntity(ScaleRequest request, @MappingTarget Scale entity);
}
