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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Valida a orquestração do TruckService: normalização de placa, unicidade, 404 e soft delete. */
@ExtendWith(MockitoExtension.class)
class TruckServiceTest {

    @Mock
    private TruckRepository repository;

    @Mock
    private TruckMapper mapper;

    @Mock
    private PlateNormalizer plateNormalizer;

    @Mock
    private TransportTransactionRepository transactionRepository;

    @InjectMocks
    private TruckService service;

    private static TruckRequest request(String plate) {
        return new TruckRequest(plate, new BigDecimal("14.500"));
    }

    @Test
    void criaCaminhaoNormalizandoPlacaAntesDePersistir() {
        TruckRequest req = request("abc-1d23");
        Truck entity = new Truck();
        entity.setPlate("abc-1d23"); // placa crua vinda do mapper — service deve sobrescrever
        when(plateNormalizer.normalize("abc-1d23")).thenReturn("ABC1D23");
        when(repository.existsByPlateAndDeletedAtIsNull("ABC1D23")).thenReturn(false);
        when(mapper.toEntity(req)).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toResponse(entity)).thenReturn(new TruckResponse(1L, "ABC1D23", new BigDecimal("14.500")));

        TruckResponse response = service.create(req);

        // a placa persistida é a forma normalizada
        assertThat(entity.getPlate()).isEqualTo("ABC1D23");
        assertThat(response.plate()).isEqualTo("ABC1D23");
        verify(repository).save(entity);
    }

    @Test
    void rejeitaCriacaoComPlacaDuplicadaAposNormalizacao() {
        when(plateNormalizer.normalize("abc1d23")).thenReturn("ABC1D23");
        when(repository.existsByPlateAndDeletedAtIsNull("ABC1D23")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("abc1d23")))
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
    void atualizaComNovaPlacaDuplicadaLancaConflito() {
        Truck existente = new Truck();
        existente.setPlate("ABC1234");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(plateNormalizer.normalize("DEF4G56")).thenReturn("DEF4G56");
        when(repository.existsByPlateAndDeletedAtIsNull("DEF4G56")).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, request("DEF4G56")))
                .isInstanceOf(ConflictException.class);
        verify(mapper, never()).updateEntity(any(), any());
    }

    @Test
    void atualizaMantendoMesmaPlacaNaoRevalidaUnicidade() {
        Truck existente = new Truck();
        existente.setPlate("ABC1234");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(plateNormalizer.normalize("abc1234")).thenReturn("ABC1234");
        when(repository.save(existente)).thenReturn(existente);
        when(mapper.toResponse(existente)).thenReturn(new TruckResponse(1L, "ABC1234", new BigDecimal("14.500")));

        service.update(1L, request("abc1234"));

        verify(repository, never()).existsByPlateAndDeletedAtIsNull(any());
        verify(mapper).updateEntity(any(), any());
    }

    @Test
    void deletaFazendoSoftDeleteQuandoNaoHaTransacoes() {
        Truck existente = new Truck();
        existente.setPlate("ABC1234");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(transactionRepository.existsByTruckIdAndDeletedAtIsNull(1L)).thenReturn(false);

        service.delete(1L);

        assertThat(existente.isDeleted()).isTrue();
        verify(repository).save(existente);
    }

    @Test
    void deletaComTransacoesAssociadasLanca409() {
        Truck existente = new Truck();
        existente.setPlate("ABC1234");
        when(repository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(existente));
        when(transactionRepository.existsByTruckIdAndDeletedAtIsNull(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(ConflictException.class);
        assertThat(existente.isDeleted()).isFalse();
        verify(repository, never()).save(existente);
    }
}
