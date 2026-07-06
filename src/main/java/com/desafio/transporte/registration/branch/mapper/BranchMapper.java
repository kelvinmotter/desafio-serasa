package com.desafio.transporte.registration.branch.mapper;

import com.desafio.transporte.registration.branch.entity.Branch;
import com.desafio.transporte.registration.branch.record.BranchRequest;
import com.desafio.transporte.registration.branch.record.BranchResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.List;

/**
 * Conversão Entity ↔ Record de Filial. Campos de identidade/auditoria e soft delete
 * são de responsabilidade da persistência e nunca vêm do request.
 */
@Mapper(componentModel = "spring")
public interface BranchMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    Branch toEntity(BranchRequest request);

    BranchResponse toResponse(Branch entity);

    List<BranchResponse> toResponseList(List<Branch> entities);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    void updateEntity(BranchRequest request, @MappingTarget Branch entity);
}
