package com.desafio.transporte.pricing.service;

import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.ingestion.spi.CurrentMargin;
import com.desafio.transporte.pricing.component.MarginCalculatorComponent;
import com.desafio.transporte.pricing.record.QuoteResponse;
import com.desafio.transporte.registration.branch.repository.BranchRepository;
import com.desafio.transporte.registration.graintype.entity.GrainType;
import com.desafio.transporte.registration.graintype.repository.GrainTypeRepository;
import com.desafio.transporte.transaction.repository.WeighingRecordRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Valida a orquestração da precificação (fórmula é testada em MarginCalculatorComponentTest — aqui
 * o cálculo é mockado). Cobre: cotação com grão/filial ativos, 404 de grão e de filial, preço de
 * compra zero, e a porta {@code currentMargin} (incluindo o 404 que aborta a finalização).
 */
@ExtendWith(MockitoExtension.class)
class PricingServiceTest {

    @Mock
    private GrainTypeRepository grainTypeRepository;
    @Mock
    private BranchRepository branchRepository;
    @Mock
    private WeighingRecordRepository weighingRecordRepository;
    @Mock
    private MarginCalculatorComponent calculator;

    private PricingService service;

    private static final Long GRAIN = 2L;
    private static final Long BRANCH = 3L;

    private PricingService service() {
        if (service == null) {
            service = new PricingService(grainTypeRepository, branchRepository,
                    weighingRecordRepository, calculator);
        }
        return service;
    }

    private GrainType grain(String purchasePrice) {
        GrainType g = new GrainType();
        g.setName("Soja");
        g.setPurchasePricePerTon(new BigDecimal(purchasePrice));
        return g;
    }

    @Test
    void cotarComGraoEFilialAtivosRetornaCotacao() {
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(GRAIN)).thenReturn(Optional.of(grain("1000.00")));
        when(branchRepository.existsByIdAndDeletedAtIsNull(BRANCH)).thenReturn(true);
        when(weighingRecordRepository.sumNetWeightByGrainTypeAndBranch(GRAIN, BRANCH))
                .thenReturn(new BigDecimal("275.000"));
        when(calculator.marginPercentage(new BigDecimal("275.000"))).thenReturn(new BigDecimal("12.50"));
        when(calculator.sellingPrice(new BigDecimal("1000.00"), new BigDecimal("12.50")))
                .thenReturn(new BigDecimal("1125.00"));

        QuoteResponse cotacao = service().quote(GRAIN, BRANCH);

        assertThat(cotacao.grainTypeId()).isEqualTo(GRAIN);
        assertThat(cotacao.branchId()).isEqualTo(BRANCH);
        assertThat(cotacao.purchasePricePerTon()).isEqualByComparingTo("1000.00");
        assertThat(cotacao.appliedMarginPercent()).isEqualByComparingTo("12.50");
        assertThat(cotacao.sellingPricePerTon()).isEqualByComparingTo("1125.00");
        assertThat(cotacao.availableQuantity()).isEqualByComparingTo("275.000");
    }

    @Test
    void cotarGraoInexistenteOuInativoLanca404() {
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(GRAIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().quote(GRAIN, BRANCH))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cotarFilialInexistenteOuInativaLanca404() {
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(GRAIN)).thenReturn(Optional.of(grain("1000.00")));
        when(branchRepository.existsByIdAndDeletedAtIsNull(BRANCH)).thenReturn(false);

        assertThatThrownBy(() -> service().quote(GRAIN, BRANCH))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cotarComPrecoDeCompraZeroRetornaVendaZero() {
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(GRAIN)).thenReturn(Optional.of(grain("0.00")));
        when(branchRepository.existsByIdAndDeletedAtIsNull(BRANCH)).thenReturn(true);
        when(weighingRecordRepository.sumNetWeightByGrainTypeAndBranch(GRAIN, BRANCH))
                .thenReturn(BigDecimal.ZERO);
        when(calculator.marginPercentage(BigDecimal.ZERO)).thenReturn(new BigDecimal("20.00"));
        when(calculator.sellingPrice(new BigDecimal("0.00"), new BigDecimal("20.00")))
                .thenReturn(new BigDecimal("0.00"));

        QuoteResponse cotacao = service().quote(GRAIN, BRANCH);

        assertThat(cotacao.sellingPricePerTon()).isEqualByComparingTo("0.00");
        assertThat(cotacao.appliedMarginPercent()).isEqualByComparingTo("20.00");
    }

    @Test
    void currentMarginResolveSnapshotParaFinalizacao() {
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(GRAIN)).thenReturn(Optional.of(grain("1200.00")));
        when(weighingRecordRepository.sumNetWeightByGrainTypeAndBranch(GRAIN, BRANCH))
                .thenReturn(new BigDecimal("10.000"));
        when(calculator.marginPercentage(new BigDecimal("10.000"))).thenReturn(new BigDecimal("20.00"));
        when(calculator.sellingPrice(new BigDecimal("1200.00"), new BigDecimal("20.00")))
                .thenReturn(new BigDecimal("1440.00"));

        CurrentMargin mv = service().currentMargin(GRAIN, BRANCH);

        assertThat(mv.appliedMarginPercent()).isEqualByComparingTo("20.00");
        assertThat(mv.sellingPricePerTon()).isEqualByComparingTo("1440.00");
    }

    @Test
    void currentMarginComGraoInexistenteLanca404AbortandoFinalizacao() {
        when(grainTypeRepository.findByIdAndDeletedAtIsNull(GRAIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().currentMargin(GRAIN, BRANCH))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
