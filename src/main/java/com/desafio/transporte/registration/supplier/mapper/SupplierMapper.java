package com.desafio.transporte.registration.supplier.mapper;

import com.desafio.transporte.registration.supplier.entity.Supplier;
import com.desafio.transporte.registration.supplier.record.SupplierRequest;
import com.desafio.transporte.registration.supplier.record.SupplierResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.List;

/**
 * Conversão Entity ↔ Record de Fornecedor. Campos de identidade/auditoria e soft delete
 * são de responsabilidade da persistência e nunca vêm do request.
 */
@Mapper(componentModel = "spring")
public interface SupplierMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    Supplier toEntity(SupplierRequest request);

    SupplierResponse toResponse(Supplier entity);

    List<SupplierResponse> toResponseList(List<Supplier> entities);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    void updateEntity(SupplierRequest request, @MappingTarget Supplier entity);
}
