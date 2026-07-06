package com.desafio.transporte.ingestion.service;

import com.desafio.transporte.ingestion.spi.CurrentMargin;
import com.desafio.transporte.ingestion.spi.CurrentMarginProvider;
import com.desafio.transporte.registration.graintype.entity.GrainType;
import com.desafio.transporte.registration.graintype.repository.GrainTypeRepository;
import com.desafio.transporte.registration.scale.entity.Scale;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
import com.desafio.transporte.registration.truck.entity.Truck;
import com.desafio.transporte.registration.truck.repository.TruckRepository;
import com.desafio.transporte.transaction.component.TransactionStateMachine;
import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.entity.TransportTransaction;
import com.desafio.transporte.transaction.entity.WeighingRecord;
import com.desafio.transporte.transaction.repository.TransportTransactionRepository;
import com.desafio.transporte.transaction.repository.WeighingRecordRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Valida a finalização da pesagem: happy path (cria WeighingRecord com líquido/custo/snapshot de
 * margem corretos e finaliza a transação), os descartes de anomalia (balança/placa desconhecida, sem
 * OPEN, filial divergente, pesagem duplicada, líquido não-positivo) — nenhum persiste ou finaliza — e
 * o <b>fail-fast</b>: falha no cálculo da margem aborta a pesagem (exceção propaga, nada é gravado).
 */
@ExtendWith(MockitoExtension.class)
class WeighingFinalizationServiceTest {

    @Mock
    private ScaleRepository scaleRepository;
    @Mock
    private TruckRepository truckRepository;
    @Mock
    private TransportTransactionRepository transactionRepository;
    @Mock
    private GrainTypeRepository grainTypeRepository;
    @Mock
    private WeighingRecordRepository weighingRecordRepository;
    @Mock
    private TransactionStateMachine stateMachine;
    @Mock
    private CurrentMarginProvider currentMarginProvider;

    private WeighingFinalizationService service;

    private static final String SCALE = "hash-scale-001";
    private static final String PLATE = "ABC1D23";

    private WeighingFinalizationService service() {
        if (service == null) {
            service = new WeighingFinalizationService(scaleRepository, truckRepository, transactionRepository,
                    grainTypeRepository, weighingRecordRepository, stateMachine, currentMarginProvider);
        }
        return service;
    }

    private Scale scale(Long branchId) {
        Scale s = new Scale();
        s.setExternalId(SCALE);
        s.setBranchId(branchId);
        return s;
    }

    private Truck truck(String tare) {
        Truck t = new Truck();
        t.setPlate(PLATE);
        t.setTare(new BigDecimal(tare));
        return t;
    }

    private TransportTransaction openTransaction(Long branchId, Long grainTypeId) {
        TransportTransaction tx = new TransportTransaction();
        tx.setTruckId(10L);
        tx.setGrainTypeId(grainTypeId);
        tx.setBranchId(branchId);
        tx.setSupplierId(1L);
        tx.setStatus(TransactionStatus.OPEN);
        tx.setStartedAt(Instant.now());
        return tx;
    }

    private GrainType grain(String price) {
        GrainType g = new GrainType();
        g.setName("Soja");
        g.setPurchasePricePerTon(new BigDecimal(price));
        return g;
    }

    @Test
    void criaWeighingRecordEFinalizaTransacaoNoHappyPath() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        TransportTransaction tx = openTransaction(3L, 2L);
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(tx));
        when(weighingRecordRepository.existsByTransportTransactionId(any())).thenReturn(false);
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(grain("1000.00")));
        // porta de precificação resolve o snapshot para grão=2, filial-destino=3
        when(currentMarginProvider.currentMargin(2L, 3L))
                .thenReturn(new CurrentMargin(new BigDecimal("15.00"), new BigDecimal("1150.00")));

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        ArgumentCaptor<WeighingRecord> captor = ArgumentCaptor.forClass(WeighingRecord.class);
        verify(weighingRecordRepository).save(captor.capture());
        WeighingRecord saved = captor.getValue();
        assertThat(saved.getPlate()).isEqualTo(PLATE);
        assertThat(saved.getGrossWeight()).isEqualByComparingTo("40.000");
        assertThat(saved.getTare()).isEqualByComparingTo("14.500");
        assertThat(saved.getNetWeight()).isEqualByComparingTo("25.500");         // 40.000 − 14.500
        assertThat(saved.getLoadCost()).isEqualByComparingTo("25500.00");        // 25.500 × 1000.00
        assertThat(saved.getGrainTypeId()).isEqualTo(2L);
        assertThat(saved.getAppliedMarginPercent()).isEqualByComparingTo("15.00");   // snapshot da porta
        assertThat(saved.getSellingPricePerTon()).isEqualByComparingTo("1150.00");   // snapshot da porta
        assertThat(saved.getWeighedAt()).isNotNull();

        verify(stateMachine).finish(tx);
        verify(transactionRepository).save(tx);
    }

    @Test
    void balancaDesconhecidaDescartaSemPersistir() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.empty());

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void caminhaoDesconhecidoDescartaSemPersistir() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.empty());

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void semTransacaoOpenDescartaSemPersistir() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.empty());

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void filialDaBalancaDivergenteDaTransacaoRejeita() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(openTransaction(999L, 2L))); // filial da transação ≠ da balança (3)

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void pesagemDuplicadaNaTransacaoEhIgnorada() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(openTransaction(3L, 2L)));
        when(weighingRecordRepository.existsByTransportTransactionId(any())).thenReturn(true);

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void tipoDeGraoInativoDescarta() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(openTransaction(3L, 2L)));
        when(weighingRecordRepository.existsByTransportTransactionId(any())).thenReturn(false);
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.empty());

        service().finalize(SCALE, PLATE, new BigDecimal("40.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void custoBaseArredondaParaDuasCasas() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("10.000")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(openTransaction(3L, 2L)));
        when(weighingRecordRepository.existsByTransportTransactionId(any())).thenReturn(false);
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(grain("1000.007")));
        when(currentMarginProvider.currentMargin(any(), any()))
                .thenReturn(new CurrentMargin(new BigDecimal("20.00"), new BigDecimal("1200.01")));

        // net = 15.000 − 10.000 = 5.000; custo = 5.000 × 1000.007 = 5000.035 → HALF_UP(2) = 5000.04
        service().finalize(SCALE, PLATE, new BigDecimal("15.000"));

        ArgumentCaptor<WeighingRecord> captor = ArgumentCaptor.forClass(WeighingRecord.class);
        verify(weighingRecordRepository).save(captor.capture());
        assertThat(captor.getValue().getLoadCost()).isEqualByComparingTo("5000.04");
    }

    @Test
    void falhaNoCalculoDaMargemAbortaAPesagem() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(openTransaction(3L, 2L)));
        when(weighingRecordRepository.existsByTransportTransactionId(any())).thenReturn(false);
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(grain("1000.00")));
        // fail-fast: se a porta de precificação falhar, a exceção propaga (→ rollback da @Transactional)
        when(currentMarginProvider.currentMargin(any(), any()))
                .thenThrow(new IllegalStateException("falha no cálculo da margem"));

        assertThatThrownBy(() -> service().finalize(SCALE, PLATE, new BigDecimal("40.000")))
                .isInstanceOf(IllegalStateException.class);

        // nada é persistido e a transação NÃO é finalizada
        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }

    @Test
    void pesoLiquidoNaoPositivoDescarta() {
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(SCALE)).thenReturn(Optional.of(scale(3L)));
        when(truckRepository.findByPlateAndDeletedAtIsNull(PLATE)).thenReturn(Optional.of(truck("14.500")));
        when(transactionRepository.findByTruckIdAndStatusAndDeletedAtIsNull(any(), eq(TransactionStatus.OPEN)))
                .thenReturn(Optional.of(openTransaction(3L, 2L)));
        when(weighingRecordRepository.existsByTransportTransactionId(any())).thenReturn(false);
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(grain("1000.00")));

        // peso bruto (10.000) menor que a tara (14.500) → líquido negativo
        service().finalize(SCALE, PLATE, new BigDecimal("10.000"));

        verify(weighingRecordRepository, never()).save(any());
        verify(stateMachine, never()).finish(any());
    }
}
