package com.desafio.transporte.registration.supplier.service;

import com.desafio.transporte.registration.supplier.entity.Supplier;
import com.desafio.transporte.registration.supplier.mapper.SupplierMapper;
import com.desafio.transporte.registration.supplier.record.SupplierRequest;
import com.desafio.transporte.registration.supplier.record.SupplierResponse;
import com.desafio.transporte.registration.supplier.repository.SupplierRepository;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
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

/** Valida a orquestração do SupplierService: unicidade, 404 e soft delete. */
@ExtendWith(MockitoExtension.class)
class SupplierServiceTest {

    @Mock
    private SupplierRepository repository;

    @Mock
    private SupplierMapper mapper;

    @Mock
    private TransportTransactionRepository transactionRepository;

    @InjectMocks
    private SupplierService service;

    private static SupplierRequest request(String code) {
        return new SupplierRequest(code, "Fazenda " + code, "Cambé", "PR", "Estrada Rural");
    }

    @Test
    void criaFornecedorQuandoCodigoDisponivel() {
        SupplierRequest req = request("FOR-001");
        Supplier entity = new Supplier();
        when(repository.existsByCodeAndDeletedAtIsNull("FOR-001")).thenReturn(false);
        when(mapper.toEntity(req)).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(new SupplierResponse(1L, "FOR-001", "Fazenda FOR-001", "Cambé", "PR", "Estrada Rural"));

        SupplierResponse response = service.create(req);

        assertThat(response.id()).isEqualTo(1L);
        verify(repository).save(entity);
    }

    @Test
    void rejeitaCriacaoComCodigoDuplicado() {
        when(repository.existsByCodeAndDeletedAtIsNull("FOR-001")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("FOR-001")))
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
        Supplier existente = new Supplier();
        existente.setCode("FOR-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByCodeAndDeletedAtIsNull("FOR-002")).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, request("FOR-002")))
                .isInstanceOf(ConflictException.class);
        verify(mapper, never()).updateEntity(any(), any());
    }

    @Test
    void atualizaComSucessoTrocandoCodigo() {
        Supplier existente = new Supplier();
        existente.setCode("FOR-001");
        SupplierRequest req = request("FOR-002");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.existsByCodeAndDeletedAtIsNull("FOR-002")).thenReturn(false);
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new SupplierResponse(1L, "FOR-002", "Fazenda FOR-002", "Cambé", "PR", "Estrada Rural"));

        SupplierResponse response = service.update(1L, req);

        assertThat(response.code()).isEqualTo("FOR-002");
        verify(mapper).updateEntity(req, existente);
        verify(repository).save(existente);
    }

    @Test
    void atualizaMantendoMesmoCodigoNaoRevalidaUnicidade() {
        Supplier existente = new Supplier();
        existente.setCode("FOR-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new SupplierResponse(1L, "FOR-001", "Novo Nome", "Cambé", "PR", "Estrada Rural"));

        service.update(1L, request("FOR-001"));

        verify(repository, never()).existsByCodeAndDeletedAtIsNull(any());
        verify(mapper).updateEntity(any(), any());
    }

    @Test
    void listaApenasAtivos() {
        Supplier ativo = new Supplier();
        when(repository.findAllByDeletedAtIsNull()).thenReturn(List.of(ativo));
        when(mapper.toResponseList(List.of(ativo)))
                .thenReturn(List.of(new SupplierResponse(1L, "FOR-001", "Fazenda", "Cambé", "PR", "Estrada Rural")));

        assertThat(service.findAll()).hasSize(1);
        verify(repository).findAllByDeletedAtIsNull();
    }

    @Test
    void deletaFazendoSoftDeleteQuandoNaoHaTransacoes() {
        Supplier existente = new Supplier();
        existente.setCode("FOR-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(transactionRepository.existsBySupplierIdAndDeletedAtIsNull(1L)).thenReturn(false);

        service.delete(1L);

        assertThat(existente.isDeleted()).isTrue();
        verify(repository).save(existente);
    }

    @Test
    void deletaComTransacoesAssociadasLanca409() {
        Supplier existente = new Supplier();
        existente.setCode("FOR-001");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(transactionRepository.existsBySupplierIdAndDeletedAtIsNull(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ConflictException.class);
        assertThat(existente.isDeleted()).isFalse();
        verify(repository, never()).save(existente);
    }
}
