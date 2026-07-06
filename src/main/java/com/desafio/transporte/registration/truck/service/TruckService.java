package com.desafio.transporte.registration.truck.service;

import com.desafio.transporte.registration.truck.component.PlateNormalizer;
import com.desafio.transporte.registration.truck.entity.Truck;
import com.desafio.transporte.registration.truck.mapper.TruckMapper;
import com.desafio.transporte.registration.truck.record.TruckRequest;
import com.desafio.transporte.registration.truck.record.TruckResponse;
import com.desafio.transporte.registration.truck.repository.TruckRepository;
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
 * Orquestra o cadastro de Caminhão: normalização de placa, unicidade entre ativos e soft delete.
 * A deleção pela API é sempre lógica (marca {@code deletedAt}) e é bloqueada (409) quando há
 * Transações associadas.
 */
@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TruckService {

    TruckRepository repository;
    TruckMapper mapper;
    PlateNormalizer plateNormalizer;
    TransportTransactionRepository transactionRepository;

    public TruckResponse create(TruckRequest request) {
        // @ValidPlate apenas valida o formato; a normalização para persistência é feita aqui.
        String plate = plateNormalizer.normalize(request.plate());
        ensurePlateAvailable(plate);
        Truck entity = mapper.toEntity(request);
        entity.setPlate(plate);
        return mapper.toResponse(repository.save(entity));
    }

    @Transactional(readOnly = true)
    public TruckResponse findById(Long id) {
        return mapper.toResponse(getActiveOrThrow(id));
    }

    @Transactional(readOnly = true)
    public List<TruckResponse> findAll() {
        return mapper.toResponseList(repository.findAllByDeletedAtIsNull());
    }

    public TruckResponse update(Long id, TruckRequest request) {
        Truck entity = getActiveOrThrow(id);
        String plate = plateNormalizer.normalize(request.plate());
        if (!entity.getPlate().equals(plate)) {
            ensurePlateAvailable(plate);
        }
        mapper.updateEntity(request, entity);
        entity.setPlate(plate);
        return mapper.toResponse(repository.save(entity));
    }

    public void delete(Long id) {
        Truck entity = getActiveOrThrow(id);
        if (transactionRepository.existsByTruckIdAndDeletedAtIsNull(id)) {
            throw new ConflictException("Caminhão possui Transações associadas e não pode ser removido: " + id);
        }
        entity.markDeleted();
        repository.save(entity);
    }

    private Truck getActiveOrThrow(Long id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Caminhão", id));
    }

    private void ensurePlateAvailable(String plate) {
        if (repository.existsByPlateAndDeletedAtIsNull(plate)) {
            throw new ConflictException("Caminhão já cadastrado com a placa: " + plate);
        }
    }
}
