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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Valida a orquestração da Transação: abertura com validação das 4 FKs, transições e soft delete. */
@ExtendWith(MockitoExtension.class)
class TransportTransactionServiceTest {

    @Mock
    private TransportTransactionRepository repository;
    @Mock
    private TransportTransactionMapper mapper;
    @Mock
    private TransactionStateMachine stateMachine;
    @Mock
    private TruckRepository truckRepository;
    @Mock
    private GrainTypeRepository grainTypeRepository;
    @Mock
    private BranchRepository branchRepository;
    @Mock
    private SupplierRepository supplierRepository;

    @InjectMocks
    private TransportTransactionService service;

    private static TransportTransactionRequest request() {
        return new TransportTransactionRequest(1L, 2L, 3L, 4L);
    }

    private void allReferencesExist() {
        when(truckRepository.existsByIdAndDeletedAtIsNull(1L)).thenReturn(true);
        when(grainTypeRepository.existsByIdAndDeletedAtIsNull(2L)).thenReturn(true);
        when(branchRepository.existsByIdAndDeletedAtIsNull(3L)).thenReturn(true);
        when(supplierRepository.existsByIdAndDeletedAtIsNull(4L)).thenReturn(true);
    }

    @Test
    void abreTransacaoEmOpenComStartedAt() {
        TransportTransaction entity = new TransportTransaction();
        allReferencesExist();
        when(mapper.toEntity(any())).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(sampleResponse(TransactionStatus.OPEN));

        TransportTransactionResponse response = service.open(request());

        assertThat(entity.getStatus()).isEqualTo(TransactionStatus.OPEN);
        assertThat(entity.getStartedAt()).isNotNull();
        assertThat(response.status()).isEqualTo(TransactionStatus.OPEN);
        verify(repository).save(entity);
    }

    @Test
    void abrirSegundaTransacaoOpenParaMesmoCaminhaoLanca409() {
        allReferencesExist();
        when(repository.existsByTruckIdAndStatusAndDeletedAtIsNull(1L, TransactionStatus.OPEN))
                .thenReturn(true);

        assertThatThrownBy(() -> service.open(request()))
                .isInstanceOf(ConflictException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void abreComCaminhaoInexistenteLanca422() {
        when(truckRepository.existsByIdAndDeletedAtIsNull(1L)).thenReturn(false);

        assertThatThrownBy(() -> service.open(request()))
                .isInstanceOf(UnprocessableEntityException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void abreComFornecedorInexistenteLanca422() {
        when(truckRepository.existsByIdAndDeletedAtIsNull(1L)).thenReturn(true);
        when(grainTypeRepository.existsByIdAndDeletedAtIsNull(2L)).thenReturn(true);
        when(branchRepository.existsByIdAndDeletedAtIsNull(3L)).thenReturn(true);
        when(supplierRepository.existsByIdAndDeletedAtIsNull(4L)).thenReturn(false);

        assertThatThrownBy(() -> service.open(request()))
                .isInstanceOf(UnprocessableEntityException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void finalizaDelegandoAMaquinaDeEstados() {
        TransportTransaction entity = new TransportTransaction();
        entity.setStatus(TransactionStatus.OPEN);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(entity));
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(sampleResponse(TransactionStatus.FINISHED));

        service.finish(1L);

        verify(stateMachine).finish(entity);
        verify(repository).save(entity);
    }

    @Test
    void cancelaDelegandoAMaquinaDeEstados() {
        TransportTransaction entity = new TransportTransaction();
        entity.setStatus(TransactionStatus.OPEN);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(entity));
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(sampleResponse(TransactionStatus.CANCELLED));

        service.cancel(1L);

        verify(stateMachine).cancel(entity);
        verify(repository).save(entity);
    }

    @Test
    void finalizarInexistenteLanca404() {
        when(repository.findByIdAndDeletedAtIsNull(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.finish(99L))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void deletaFazendoSoftDelete() {
        TransportTransaction entity = new TransportTransaction();
        entity.setStatus(TransactionStatus.OPEN);
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(entity));

        service.delete(1L);

        assertThat(entity.isDeleted()).isTrue();
        verify(repository).save(entity);
    }

    private static TransportTransactionResponse sampleResponse(TransactionStatus status) {
        return new TransportTransactionResponse(1L, 1L, 2L, 3L, 4L, status, Instant.now(), null);
    }
}
