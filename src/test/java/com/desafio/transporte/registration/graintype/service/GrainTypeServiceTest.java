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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Valida a orquestração do GrainTypeService: unicidade de nome, 404, soft delete e derivação de availableQuantity. */
@ExtendWith(MockitoExtension.class)
class GrainTypeServiceTest {

    @Mock
    private GrainTypeRepository repository;

    @Mock
    private GrainTypeMapper mapper;

    @Mock
    private TransportTransactionRepository transactionRepository;

    @Mock
    private WeighingRecordRepository weighingRecordRepository;

    @InjectMocks
    private GrainTypeService service;

    private static GrainTypeRequest request(String name) {
        return new GrainTypeRequest(name, new BigDecimal("1250.50"));
    }

    private static GrainTypeResponse response(String name) {
        return new GrainTypeResponse(1L, name, new BigDecimal("1250.50"), BigDecimal.ZERO);
    }

    @Test
    void criaGraoComAvailableQuantityZero() {
        GrainTypeRequest req = request("Soja");
        GrainType entity = new GrainType();
        when(repository.existsByNameAndDeletedAtIsNull("Soja")).thenReturn(false);
        when(mapper.toEntity(req)).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity, BigDecimal.ZERO)).thenReturn(response("Soja"));

        GrainTypeResponse response = service.create(req);

        assertThat(response.availableQuantity()).isEqualByComparingTo("0");
        // a derivação atual sempre injeta 0 na montagem da resposta
        verify(mapper).toResponse(eq(entity), eq(BigDecimal.ZERO));
    }

    @Test
    void rejeitaCriacaoComNomeDuplicado() {
        when(repository.existsByNameAndDeletedAtIsNull("Soja")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("Soja")))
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
    void atualizaComNovoNomeDuplicadoLancaConflito() {
        GrainType existente = new GrainType();
        existente.setName("Soja");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByNameAndDeletedAtIsNull("Milho")).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, request("Milho")))
                .isInstanceOf(ConflictException.class);
        verify(mapper, never()).updateEntity(any(), any());
    }

    @Test
    void atualizaMantendoMesmoNomeNaoRevalidaUnicidade() {
        GrainType existente = new GrainType();
        existente.setName("Soja");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(eq(existente), any())).thenReturn(response("Soja"));

        service.update(1L, request("Soja"));

        verify(repository, never()).existsByNameAndDeletedAtIsNull(any());
        verify(mapper).updateEntity(any(), any());
    }

    @Test
    void findByIdDerivaAvailableQuantityDasPesagens() {
        GrainType entity = new GrainType();
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(entity));
        when(weighingRecordRepository.sumNetWeightByGrainType(1L)).thenReturn(new BigDecimal("42.500"));
        when(mapper.toResponse(entity, new BigDecimal("42.500")))
                .thenReturn(new GrainTypeResponse(1L, "Soja", new BigDecimal("1250.50"), new BigDecimal("42.500")));

        GrainTypeResponse resp = service.findById(1L);

        assertThat(resp.availableQuantity()).isEqualByComparingTo("42.500");
    }

    @Test
    void listaApenasAtivosDerivandoEstoqueEmLote() {
        GrainType ativo = new GrainType();
        when(repository.findAllByDeletedAtIsNull()).thenReturn(List.of(ativo));
        when(weighingRecordRepository.sumNetWeightGroupedByGrainType()).thenReturn(List.of());
        when(mapper.toResponse(eq(ativo), any())).thenReturn(response("Soja"));

        assertThat(service.findAll()).hasSize(1);
        verify(repository).findAllByDeletedAtIsNull();
        // findAll usa a agregação em lote (1 query), não a derivação por grão — evita N+1
        verify(weighingRecordRepository).sumNetWeightGroupedByGrainType();
        verify(weighingRecordRepository, never()).sumNetWeightByGrainType(any());
    }

    @Test
    void deletaFazendoSoftDeleteQuandoNaoHaTransacoes() {
        GrainType existente = new GrainType();
        existente.setName("Soja");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(transactionRepository.existsByGrainTypeIdAndDeletedAtIsNull(1L)).thenReturn(false);

        service.delete(1L);

        assertThat(existente.isDeleted()).isTrue();
        verify(repository).save(existente);
    }

    @Test
    void deletaComTransacoesAssociadasLanca409() {
        GrainType existente = new GrainType();
        existente.setName("Soja");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(transactionRepository.existsByGrainTypeIdAndDeletedAtIsNull(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ConflictException.class);
        assertThat(existente.isDeleted()).isFalse();
        verify(repository, never()).save(existente);
    }
}
