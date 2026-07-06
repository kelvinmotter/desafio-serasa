package com.desafio.transporte.registration.truck.mapper;

import com.desafio.transporte.registration.truck.entity.Truck;
import com.desafio.transporte.registration.truck.record.TruckRequest;
import com.desafio.transporte.registration.truck.record.TruckResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.List;

/**
 * Conversão Entity ↔ Record de Caminhão. A placa é normalizada pelo service antes de persistir;
 * o mapper apenas copia os campos. Identidade/auditoria e soft delete nunca vêm do request.
 */
@Mapper(componentModel = "spring")
public interface TruckMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    Truck toEntity(TruckRequest request);

    TruckResponse toResponse(Truck entity);

    List<TruckResponse> toResponseList(List<Truck> entities);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    void updateEntity(TruckRequest request, @MappingTarget Truck entity);
}
