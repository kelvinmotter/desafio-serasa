package com.desafio.transporte.registration.scale.service;

import com.desafio.transporte.registration.branch.repository.BranchRepository;
import com.desafio.transporte.registration.scale.entity.Scale;
import com.desafio.transporte.registration.scale.mapper.ScaleMapper;
import com.desafio.transporte.registration.scale.record.ScaleCreatedResponse;
import com.desafio.transporte.registration.scale.record.ScaleRequest;
import com.desafio.transporte.registration.scale.record.ScaleResponse;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
import com.desafio.transporte.registration.scale.spi.ScaleAuthInvalidationPort;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.common.exception.UnprocessableEntityException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Orquestra o cadastro de Balança: valida a Filial referenciada, garante unicidade do hash externo
 * entre ativos e faz soft delete. A deleção pela API é sempre lógica (marca {@code deletedAt}).
 * <p>
 * NOTA: a Transação de Transporte NÃO referencia Balança diretamente — o vínculo Balança↔Transação
 * se dá via {@code WeighingRecord} (feature de ingestão). Portanto o bloqueio de deleção de Balança
 * por histórico de pesagens será religado quando a ingestão existir, não nesta fase.
 * <p>
 * A {@code apiKey} usada na autenticação da ingestão (feature extras) é gerada pelo servidor no
 * {@code create} — a balança nunca escolhe a própria chave — e devolvida <b>apenas</b> na resposta
 * do create ({@link ScaleCreatedResponse}); nenhum outro método deste service a expõe. `update`/
 * `delete` notificam a {@link ScaleAuthInvalidationPort} (implementada pelo cache de auth da
 * ingestão) para reduzir a janela de TTL de uma credencial desatualizada — best-effort, não substitui
 * o TTL do cache.
 */
@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ScaleService {

    ScaleRepository repository;
    ScaleMapper mapper;
    BranchRepository branchRepository;
    ScaleAuthInvalidationPort authInvalidation;

    public ScaleCreatedResponse create(ScaleRequest request) {
        ensureBranchExists(request.branchId());
        ensureExternalIdAvailable(request.externalId());
        Scale entity = mapper.toEntity(request);
        entity.setApiKey(generateApiKey());
        Scale saved = repository.save(entity);
        return mapper.toCreatedResponse(saved);
    }

    private String generateApiKey() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    @Transactional(readOnly = true)
    public ScaleResponse findById(Long id) {
        return mapper.toResponse(getActiveOrThrow(id));
    }

    @Transactional(readOnly = true)
    public List<ScaleResponse> findAll() {
        return mapper.toResponseList(repository.findAllByDeletedAtIsNull());
    }

    public ScaleResponse update(Long id, ScaleRequest request) {
        Scale entity = getActiveOrThrow(id);
        if (!entity.getBranchId().equals(request.branchId())) {
            ensureBranchExists(request.branchId());
        }
        String previousExternalId = entity.getExternalId();
        boolean externalIdChanged = !previousExternalId.equals(request.externalId());
        if (externalIdChanged) {
            ensureExternalIdAvailable(request.externalId());
        }
        mapper.updateEntity(request, entity);
        ScaleResponse response = mapper.toResponse(repository.save(entity));
        // Invalida o cache de auth: o externalId pode ter mudado (chave antiga fica órfã) e, mesmo
        // sem mudar, é best-effort seguro reforçar a invalidação a cada update.
        authInvalidation.evict(previousExternalId);
        if (externalIdChanged) {
            authInvalidation.evict(request.externalId());
        }
        return response;
    }

    public void delete(Long id) {
        Scale entity = getActiveOrThrow(id);
        // TODO(ingestão): bloquear (409) se houver pesagens (WeighingRecord) associadas à balança.
        // A Transação não referencia Balança diretamente, então não há bloqueio por Transação aqui.
        entity.markDeleted();
        repository.save(entity);
        authInvalidation.evict(entity.getExternalId());
    }

    private Scale getActiveOrThrow(Long id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Balança", id));
    }

    private void ensureBranchExists(Long branchId) {
        if (!branchRepository.existsByIdAndDeletedAtIsNull(branchId)) {
            throw new UnprocessableEntityException("Filial", branchId);
        }
    }

    private void ensureExternalIdAvailable(String externalId) {
        if (repository.existsByExternalIdAndDeletedAtIsNull(externalId)) {
            throw new ConflictException("Balança já cadastrada com o id externo: " + externalId);
        }
    }
}
