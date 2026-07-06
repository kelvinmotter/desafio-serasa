package com.desafio.transporte.registration.graintype.service;

import com.desafio.transporte.registration.graintype.entity.GrainType;
import com.desafio.transporte.registration.graintype.mapper.GrainTypeMapper;
import com.desafio.transporte.registration.graintype.record.GrainTypeRequest;
import com.desafio.transporte.registration.graintype.record.GrainTypeResponse;
import com.desafio.transporte.registration.graintype.repository.GrainTypeRepository;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
import com.desafio.transporte.transaction.repository.WeighingRecordRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Orquestra o cadastro de Tipo de Grão: CRUD, unicidade de nome entre ativos e soft delete.
 * A deleção pela API é sempre lógica (marca {@code deletedAt}) e é bloqueada (409) quando há
 * Transações associadas. {@code availableQuantity} é derivado das pesagens (não é coluna).
 */
@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class GrainTypeService {

    GrainTypeRepository repository;
    GrainTypeMapper mapper;
    TransportTransactionRepository transactionRepository;
    WeighingRecordRepository weighingRecordRepository;

    public GrainTypeResponse create(GrainTypeRequest request) {
        ensureNameAvailable(request.name());
        GrainType saved = repository.save(mapper.toEntity(request));
        // Grão recém-criado não tem pesagens → estoque 0 (evita uma query desnecessária).
        return mapper.toResponse(saved, BigDecimal.ZERO);
    }

    @Transactional(readOnly = true)
    public GrainTypeResponse findById(Long id) {
        GrainType entity = getActiveOrThrow(id);
        return mapper.toResponse(entity, availableQuantityOf(id));
    }

    @Transactional(readOnly = true)
    public List<GrainTypeResponse> findAll() {
        // Agregação em lote (uma query) para não cair em N+1 ao derivar o estoque de cada grão.
        Map<Long, BigDecimal> availabilityByGrain = availabilityByGrain();
        return repository.findAllByDeletedAtIsNull().stream()
                .map(g -> mapper.toResponse(g, availabilityByGrain.getOrDefault(g.getId(), BigDecimal.ZERO)))
                .toList();
    }

    public GrainTypeResponse update(Long id, GrainTypeRequest request) {
        GrainType entity = getActiveOrThrow(id);
        if (!entity.getName().equals(request.name())) {
            ensureNameAvailable(request.name());
        }
        mapper.updateEntity(request, entity);
        GrainType saved = repository.save(entity);
        return mapper.toResponse(saved, availableQuantityOf(id));
    }

    public void delete(Long id) {
        GrainType entity = getActiveOrThrow(id);
        if (transactionRepository.existsByGrainTypeIdAndDeletedAtIsNull(id)) {
            throw new ConflictException("Tipo de Grão possui Transações associadas e não pode ser removido: " + id);
        }
        entity.markDeleted();
        repository.save(entity);
    }

    /**
     * Quantidade disponível na doca para um grão: soma do peso líquido dos WeighingRecord de
     * transações FINISHED. Retorna 0 quando não há pesagens.
     */
    private BigDecimal availableQuantityOf(Long grainTypeId) {
        return weighingRecordRepository.sumNetWeightByGrainType(grainTypeId);
    }

    /** Estoque de todos os grãos com pesagens, em uma única query (agregação em lote). */
    private Map<Long, BigDecimal> availabilityByGrain() {
        return weighingRecordRepository.sumNetWeightGroupedByGrainType().stream()
                .collect(Collectors.toMap(
                        WeighingRecordRepository.GrainAvailability::getGrainTypeId,
                        WeighingRecordRepository.GrainAvailability::getTotal));
    }

    private GrainType getActiveOrThrow(Long id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tipo de Grão", id));
    }

    private void ensureNameAvailable(String name) {
        if (repository.existsByNameAndDeletedAtIsNull(name)) {
            throw new ConflictException("Tipo de Grão já cadastrado com o nome: " + name);
        }
    }
}
