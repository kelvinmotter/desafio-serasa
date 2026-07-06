package com.desafio.transporte.registration.branch.service;

import com.desafio.transporte.registration.branch.entity.Branch;
import com.desafio.transporte.registration.branch.mapper.BranchMapper;
import com.desafio.transporte.registration.branch.record.BranchRequest;
import com.desafio.transporte.registration.branch.record.BranchResponse;
import com.desafio.transporte.registration.branch.repository.BranchRepository;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Valida a orquestração do BranchService: unicidade, 404 e soft delete. */
@ExtendWith(MockitoExtension.class)
class BranchServiceTest {

    @Mock
    private BranchRepository repository;

    @Mock
    private BranchMapper mapper;

    @Mock
    private ScaleRepository scaleRepository;

    @Mock
    private TransportTransactionRepository transactionRepository;

    @InjectMocks
    private BranchService service;

    private static BranchRequest request(String code) {
        return new BranchRequest(code, "Filial " + code, "Londrina", "PR", "Rua X");
    }

    @Test
    void criaFilialQuandoCodigoDisponivel() {
        BranchRequest req = request("FIL-001");
        Branch entity = new Branch();
        when(repository.existsByCodeAndDeletedAtIsNull("FIL-001")).thenReturn(false);
        when(mapper.toEntity(req)).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(new BranchResponse(1L, "FIL-001", "Filial FIL-001", "Londrina", "PR", "Rua X"));

        BranchResponse response = service.create(req);

        assertThat(response.id()).isEqualTo(1L);
        verify(repository).save(entity);
    }

    @Test
    void rejeitaCriacaoComCodigoDuplicado() {
        when(repository.existsByCodeAndDeletedAtIsNull("FIL-001")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("FIL-001")))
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
    void atualizaComNovoCodigoDuplicadoLancaConflito() {
        Branch existente = new Branch();
        existente.setCode("FIL-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByCodeAndDeletedAtIsNull("FIL-002")).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, request("FIL-002")))
                .isInstanceOf(ConflictException.class);
        verify(mapper, never()).updateEntity(any(), any());
    }

    @Test
    void atualizaComSucessoTrocandoCodigo() {
        Branch existente = new Branch();
        existente.setCode("FIL-001");
        BranchRequest req = request("FIL-002");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByCodeAndDeletedAtIsNull("FIL-002")).thenReturn(false);
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new BranchResponse(1L, "FIL-002", "Filial FIL-002", "Londrina", "PR", "Rua X"));

        BranchResponse response = service.update(1L, req);

        assertThat(response.code()).isEqualTo("FIL-002");
        verify(mapper).updateEntity(req, existente);
        verify(repository).save(existente);
    }

    @Test
    void atualizaMantendoMesmoCodigoNaoRevalidaUnicidade() {
        Branch existente = new Branch();
        existente.setCode("FIL-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new BranchResponse(1L, "FIL-001", "Nova Filial", "Londrina", "PR", "Rua X"));

        service.update(1L, request("FIL-001"));

        // código não mudou → não deve consultar unicidade
        verify(repository, never()).existsByCodeAndDeletedAtIsNull(any());
        verify(mapper).updateEntity(any(), any());
    }

    @Test
    void listaApenasAtivos() {
        Branch ativa = new Branch();
        when(repository.findAllByDeletedAtIsNull()).thenReturn(List.of(ativa));
        when(mapper.toResponseList(List.of(ativa)))
                .thenReturn(List.of(new BranchResponse(1L, "FIL-001", "Filial", "Londrina", "PR", "Rua X")));

        assertThat(service.findAll()).hasSize(1);
        verify(repository).findAllByDeletedAtIsNull();
    }

    @Test
    void deletaFazendoSoftDeleteQuandoNaoHaDependencias() {
        Branch existente = new Branch();
        existente.setCode("FIL-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(scaleRepository.existsByBranchIdAndDeletedAtIsNull(1L)).thenReturn(false);
        when(transactionRepository.existsByBranchIdAndDeletedAtIsNull(1L)).thenReturn(false);

        service.delete(1L);

        assertThat(existente.isDeleted()).isTrue();
        verify(repository).save(existente);
    }

    @Test
    void deletaComBalancasAssociadasLanca409() {
        Branch existente = new Branch();
        existente.setCode("FIL-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(scaleRepository.existsByBranchIdAndDeletedAtIsNull(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ConflictException.class);
        assertThat(existente.isDeleted()).isFalse();
        verify(repository, never()).save(existente);
    }

    @Test
    void deletaComTransacoesAssociadasLanca409() {
        Branch existente = new Branch();
        existente.setCode("FIL-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(scaleRepository.existsByBranchIdAndDeletedAtIsNull(1L)).thenReturn(false);
        when(transactionRepository.existsByBranchIdAndDeletedAtIsNull(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ConflictException.class);
        assertThat(existente.isDeleted()).isFalse();
        verify(repository, never()).save(existente);
    }
}
