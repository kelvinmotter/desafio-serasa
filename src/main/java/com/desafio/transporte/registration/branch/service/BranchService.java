package com.desafio.transporte.registration.branch.service;

import com.desafio.transporte.registration.branch.entity.Branch;
import com.desafio.transporte.registration.branch.mapper.BranchMapper;
import com.desafio.transporte.registration.branch.record.BranchRequest;
import com.desafio.transporte.registration.branch.record.BranchResponse;
import com.desafio.transporte.registration.branch.repository.BranchRepository;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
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
 * Orquestra o cadastro de Filial: CRUD, unicidade de código entre ativos e soft delete.
 * A deleção pela API é sempre lógica (marca {@code deletedAt}) e é bloqueada (409) quando há
 * Balanças ativas ou Transações associadas.
 */
@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class BranchService {

    BranchRepository repository;
    BranchMapper mapper;
    ScaleRepository scaleRepository;
    TransportTransactionRepository transactionRepository;

    public BranchResponse create(BranchRequest request) {
        ensureCodeAvailable(request.code());
        Branch saved = repository.save(mapper.toEntity(request));
        return mapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public BranchResponse findById(Long id) {
        return mapper.toResponse(getActiveOrThrow(id));
    }

    @Transactional(readOnly = true)
    public List<BranchResponse> findAll() {
        return mapper.toResponseList(repository.findAllByDeletedAtIsNull());
    }

    public BranchResponse update(Long id, BranchRequest request) {
        Branch entity = getActiveOrThrow(id);
        if (!entity.getCode().equals(request.code())) {
            ensureCodeAvailable(request.code());
        }
        mapper.updateEntity(request, entity);
        return mapper.toResponse(repository.save(entity));
    }

    public void delete(Long id) {
        Branch entity = getActiveOrThrow(id);
        if (scaleRepository.existsByBranchIdAndDeletedAtIsNull(id)) {
            throw new ConflictException("Filial possui Balanças associadas e não pode ser removida: " + id);
        }
        if (transactionRepository.existsByBranchIdAndDeletedAtIsNull(id)) {
            throw new ConflictException("Filial possui Transações associadas e não pode ser removida: " + id);
        }
        entity.markDeleted();
        repository.save(entity);
    }

    private Branch getActiveOrThrow(Long id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Filial", id));
    }

    private void ensureCodeAvailable(String code) {
        if (repository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new ConflictException("Filial já cadastrada com o código: " + code);
        }
    }
}
