package com.desafio.transporte.registration.graintype.mapper;

import com.desafio.transporte.registration.graintype.entity.GrainType;
import com.desafio.transporte.registration.graintype.record.GrainTypeRequest;
import com.desafio.transporte.registration.graintype.record.GrainTypeResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.math.BigDecimal;

/**
 * Conversão Entity ↔ Record de Tipo de Grão. {@code availableQuantity} não existe na entity:
 * é derivado e injetado pelo service como parâmetro na montagem da resposta.
 */
@Mapper(componentModel = "spring")
public interface GrainTypeMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    GrainType toEntity(GrainTypeRequest request);

    @Mapping(target = "id", source = "entity.id")
    @Mapping(target = "name", source = "entity.name")
    @Mapping(target = "purchasePricePerTon", source = "entity.purchasePricePerTon")
    @Mapping(target = "availableQuantity", source = "availableQuantity")
    GrainTypeResponse toResponse(GrainType entity, BigDecimal availableQuantity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    void updateEntity(GrainTypeRequest request, @MappingTarget GrainType entity);
}
