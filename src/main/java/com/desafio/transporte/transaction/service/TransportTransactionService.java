package com.desafio.transporte.transaction.service;

import com.desafio.transporte.registration.branch.repository.BranchRepository;
import com.desafio.transporte.registration.graintype.repository.GrainTypeRepository;
import com.desafio.transporte.registration.supplier.repository.SupplierRepository;
import com.desafio.transporte.registration.truck.repository.TruckRepository;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.common.exception.UnprocessableEntityException;
import com.desafio.transporte.transaction.component.TransactionStateMachine;
import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.entity.TransportTransaction;
import com.desafio.transporte.transaction.mapper.TransportTransactionMapper;
import com.desafio.transporte.transaction.record.TransportTransactionRequest;
import com.desafio.transporte.transaction.record.TransportTransactionResponse;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Orquestra a Transação de Transporte: abertura (valida as 4 referências e cria em OPEN),
 * transições via {@link TransactionStateMachine} (finish/cancel) e soft delete.
 */
@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TransportTransactionService {

    TransportTransactionRepository repository;
    TransportTransactionMapper mapper;
    TransactionStateMachine stateMachine;
    TruckRepository truckRepository;
    GrainTypeRepository grainTypeRepository;
    BranchRepository branchRepository;
    SupplierRepository supplierRepository;

    public TransportTransactionResponse open(TransportTransactionRequest request) {
        validateReferences(request);
        requireNoOpenTransaction(request.truckId());
        TransportTransaction entity = mapper.toEntity(request);
        entity.setStatus(TransactionStatus.OPEN);
        entity.setStartedAt(Instant.now());
        return mapper.toResponse(repository.save(entity));
    }

    public TransportTransactionResponse finish(Long id) {
        TransportTransaction entity = getActiveOrThrow(id);
        stateMachine.finish(entity);
        return mapper.toResponse(repository.save(entity));
    }

    public TransportTransactionResponse cancel(Long id) {
        TransportTransaction entity = getActiveOrThrow(id);
        stateMachine.cancel(entity);
        return mapper.toResponse(repository.save(entity));
    }

    @Transactional(readOnly = true)
    public TransportTransactionResponse findById(Long id) {
        return mapper.toResponse(getActiveOrThrow(id));
    }

    @Transactional(readOnly = true)
    public List<TransportTransactionResponse> findAll() {
        return mapper.toResponseList(repository.findAllByDeletedAtIsNull());
    }

    public void delete(Long id) {
        TransportTransaction entity = getActiveOrThrow(id);
        entity.markDeleted();
        repository.save(entity);
    }

    private TransportTransaction getActiveOrThrow(Long id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Transação de Transporte", id));
    }

    /**
     * Invariante: no máximo uma transação OPEN por caminhão. Bloqueia a abertura de uma segunda
     * enquanto houver uma em andamento (→ 409). O índice único parcial da V8 é a rede de segurança
     * contra concorrência; aqui damos a resposta clara no caminho normal.
     */
    private void requireNoOpenTransaction(Long truckId) {
        if (repository.existsByTruckIdAndStatusAndDeletedAtIsNull(truckId, TransactionStatus.OPEN)) {
            throw new ConflictException(
                    "Caminhão %d já possui uma transação OPEN em andamento".formatted(truckId));
        }
    }

    private void validateReferences(TransportTransactionRequest request) {
        if (!truckRepository.existsByIdAndDeletedAtIsNull(request.truckId())) {
            throw new UnprocessableEntityException("Caminhão", request.truckId());
        }
        if (!grainTypeRepository.existsByIdAndDeletedAtIsNull(request.grainTypeId())) {
            throw new UnprocessableEntityException("Tipo de Grão", request.grainTypeId());
        }
        if (!branchRepository.existsByIdAndDeletedAtIsNull(request.branchId())) {
            throw new UnprocessableEntityException("Filial", request.branchId());
        }
        if (!supplierRepository.existsByIdAndDeletedAtIsNull(request.supplierId())) {
            throw new UnprocessableEntityException("Fornecedor", request.supplierId());
        }
    }
}
