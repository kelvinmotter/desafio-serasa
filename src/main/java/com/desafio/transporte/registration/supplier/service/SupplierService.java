package com.desafio.transporte.registration.supplier.service;

import com.desafio.transporte.registration.supplier.entity.Supplier;
import com.desafio.transporte.registration.supplier.mapper.SupplierMapper;
import com.desafio.transporte.registration.supplier.record.SupplierRequest;
import com.desafio.transporte.registration.supplier.record.SupplierResponse;
import com.desafio.transporte.registration.supplier.repository.SupplierRepository;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Orquestra o cadastro de Fornecedor: CRUD, unicidade de código entre ativos e soft delete.
 * A deleção pela API é sempre lógica (marca {@code deletedAt}) e é bloqueada (409) quando há
 * Transações associadas.
 */
@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class SupplierService {

    SupplierRepository repository;
    SupplierMapper mapper;
    TransportTransactionRepository transactionRepository;

    public SupplierResponse create(SupplierRequest request) {
        ensureCodeAvailable(request.code());
        Supplier saved = repository.save(mapper.toEntity(request));
        return mapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public SupplierResponse findById(Long id) {
        return mapper.toResponse(getActiveOrThrow(id));
    }

    @Transactional(readOnly = true)
    public List<SupplierResponse> findAll() {
        return mapper.toResponseList(repository.findAllByDeletedAtIsNull());
    }

    public SupplierResponse update(Long id, SupplierRequest request) {
        Supplier entity = getActiveOrThrow(id);
        if (!entity.getCode().equals(request.code())) {
            ensureCodeAvailable(request.code());
        }
        mapper.updateEntity(request, entity);
        return mapper.toResponse(repository.save(entity));
    }

    public void delete(Long id) {
        Supplier entity = getActiveOrThrow(id);
        if (transactionRepository.existsBySupplierIdAndDeletedAtIsNull(id)) {
            throw new ConflictException("Fornecedor possui Transações associadas e não pode ser removido: " + id);
        }
        entity.markDeleted();
        repository.save(entity);
    }

    private Supplier getActiveOrThrow(Long id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Fornecedor", id));
    }

    private void ensureCodeAvailable(String code) {
        if (repository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new ConflictException("Fornecedor já cadastrado com o código: " + code);
        }
    }
}
