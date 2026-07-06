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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Valida a orquestração do ScaleService: validação da filial (422), unicidade (409), 404, soft
 * delete, geração de {@code apiKey} no create (feature extras) e invalidação do cache de auth no
 * update/delete.
 */
@ExtendWith(MockitoExtension.class)
class ScaleServiceTest {

    @Mock
    private ScaleRepository repository;

    @Mock
    private ScaleMapper mapper;

    @Mock
    private BranchRepository branchRepository;

    @Mock
    private ScaleAuthInvalidationPort authInvalidation;

    @InjectMocks
    private ScaleService service;

    private static ScaleRequest request(String externalId, Long branchId) {
        return new ScaleRequest(externalId, branchId);
    }

    @Test
    void criaBalancaGerandoApiKeyQuandoFilialExisteEHashDisponivel() {
        ScaleRequest req = request("hash-001", 10L);
        Scale entity = new Scale();
        when(branchRepository.existsByIdAndDeletedAtIsNull(10L)).thenReturn(true);
        when(repository.existsByExternalIdAndDeletedAtIsNull("hash-001")).thenReturn(false);
        when(mapper.toEntity(req)).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toCreatedResponse(entity)).thenAnswer(inv ->
                new ScaleCreatedResponse(1L, "hash-001", 10L, entity.getApiKey()));

        ScaleCreatedResponse response = service.create(req);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.apiKey()).isNotBlank();
        assertThat(entity.getApiKey()).isEqualTo(response.apiKey());
        verify(repository).save(entity);
    }

    @Test
    void rejeitaCriacaoComFilialInexistente() {
        when(branchRepository.existsByIdAndDeletedAtIsNull(99L)).thenReturn(false);

        assertThatThrownBy(() -> service.create(request("hash-001", 99L)))
                .isInstanceOf(UnprocessableEntityException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void rejeitaCriacaoComHashDuplicado() {
        when(branchRepository.existsByIdAndDeletedAtIsNull(10L)).thenReturn(true);
        when(repository.existsByExternalIdAndDeletedAtIsNull("hash-001")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("hash-001", 10L)))
                .isInstanceOf(ConflictException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void buscaInexistenteLanca404() {
        when(repository.findByIdAndDeletedAtIsNull(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void atualizaTrocandoFilialInexistenteLanca422() {
        Scale existente = new Scale();
        existente.setExternalId("hash-001");
        existente.setBranchId(10L);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(branchRepository.existsByIdAndDeletedAtIsNull(20L)).thenReturn(false);

        assertThatThrownBy(() -> service.update(1L, request("hash-001", 20L)))
                .isInstanceOf(UnprocessableEntityException.class);
        verify(mapper, never()).updateEntity(any(), any());
        verifyNoInteractions(authInvalidation);
    }

    @Test
    void atualizaComHashJaUsadoLanca409() {
        Scale existente = new Scale();
        existente.setExternalId("hash-001");
        existente.setBranchId(10L);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByExternalIdAndDeletedAtIsNull("hash-002")).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, request("hash-002", 10L)))
                .isInstanceOf(ConflictException.class);
        verify(mapper, never()).updateEntity(any(), any());
        verifyNoInteractions(authInvalidation);
    }

    @Test
    void atualizaMantendoMesmaFilialEHashNaoRevalidaMasAindaInvalidaCache() {
        Scale existente = new Scale();
        existente.setExternalId("hash-001");
        existente.setBranchId(10L);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new ScaleResponse(1L, "hash-001", 10L));

        service.update(1L, request("hash-001", 10L));

        verify(branchRepository, never()).existsByIdAndDeletedAtIsNull(any());
        verify(repository, never()).existsByExternalIdAndDeletedAtIsNull(any());
        verify(mapper).updateEntity(any(), any());
        // best-effort: invalida o externalId (não mudou), mas não invalida um segundo (não houve troca)
        verify(authInvalidation).evict("hash-001");
        verify(authInvalidation, never()).evict("hash-002");
    }

    @Test
    void atualizaTrocandoExternalIdInvalidaCacheDoAntigoEDoNovo() {
        Scale existente = new Scale();
        existente.setExternalId("hash-001");
        existente.setBranchId(10L);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByExternalIdAndDeletedAtIsNull("hash-002")).thenReturn(false);
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new ScaleResponse(1L, "hash-002", 10L));

        service.update(1L, request("hash-002", 10L));

        verify(authInvalidation).evict("hash-001");
        verify(authInvalidation).evict("hash-002");
    }

    @Test
    void deletaFazendoSoftDeleteEInvalidandoCache() {
        Scale existente = new Scale();
        existente.setExternalId("hash-001");
        existente.setBranchId(10L);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));

        service.delete(1L);

        assertThat(existente.isDeleted()).isTrue();
        verify(repository).save(existente);
        verify(authInvalidation).evict("hash-001");
    }
}
