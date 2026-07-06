package com.desafio.transporte.pricing.service;

import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.ingestion.spi.CurrentMargin;
import com.desafio.transporte.ingestion.spi.CurrentMarginProvider;
import com.desafio.transporte.pricing.component.MarginCalculatorComponent;
import com.desafio.transporte.pricing.record.QuoteResponse;
import com.desafio.transporte.registration.branch.repository.BranchRepository;
import com.desafio.transporte.registration.graintype.entity.GrainType;
import com.desafio.transporte.registration.graintype.repository.GrainTypeRepository;
import com.desafio.transporte.transaction.repository.WeighingRecordRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Precificação por escassez. Serve duas facetas sobre a MESMA semântica (estoque FINISHED corrente da
 * filial + curva de margem), evitando duplicar a regra:
 * <ul>
 *   <li>{@link #quote} — cotação on-demand (endpoint REST), com validação de grão/filial e o estoque
 *       exposto na resposta;</li>
 *   <li>{@link #currentMargin} — implementação da porta {@link CurrentMarginProvider} (SPI declarada
 *       na ingestão), usada pela finalização da pesagem para congelar o snapshot no {@code WeighingRecord}.</li>
 * </ul>
 * É uma feature de leitura: não escreve nada aqui (o snapshot é gravado pela finalização).
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class PricingService implements CurrentMarginProvider {

    GrainTypeRepository grainTypeRepository;
    BranchRepository branchRepository;
    WeighingRecordRepository weighingRecordRepository;
    MarginCalculatorComponent calculator;

    /**
     * Cotação atual do preço de venda de um grão numa filial. Grão ou filial inexistente/inativo → 404.
     * Leitura pura: reflete o estoque no instante da consulta, sem congelar nada.
     */
    @Transactional(readOnly = true)
    public QuoteResponse quote(Long grainTypeId, Long branchId) {
        GrainType grain = activeGrainOrThrow(grainTypeId);
        if (!branchRepository.existsByIdAndDeletedAtIsNull(branchId)) {
            throw new ResourceNotFoundException("Filial", branchId);
        }
        Calculation c = calculate(grainTypeId, grain, branchId);
        return new QuoteResponse(grainTypeId, branchId, grain.getPurchasePricePerTon(),
                c.margin(), c.sellingPrice(), c.stock());
    }

    /**
     * Porta consumida pela finalização da pesagem (SPI). Resolve a margem/preço vigentes do grão na
     * filial. Chamada dentro da transação de finalização: como a transação em curso ainda está OPEN,
     * seu peso não entra no estoque FINISHED — precifica-se contra a escassez antes desta carga.
     * Grão inexistente/inativo → 404 (aborta a finalização, coerente com o fail-fast).
     */
    // Sem @Transactional de propósito: herda a transação do chamador (a finalização, @Transactional),
    // para ver o mesmo estado do estoque e sofrer rollback junto no fail-fast.
    @Override
    public CurrentMargin currentMargin(Long grainTypeId, Long branchId) {
        GrainType grain = activeGrainOrThrow(grainTypeId);
        Calculation c = calculate(grainTypeId, grain, branchId);
        return new CurrentMargin(c.margin(), c.sellingPrice());
    }

    private GrainType activeGrainOrThrow(Long grainTypeId) {
        return grainTypeRepository.findByIdAndDeletedAtIsNull(grainTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Tipo de Grão", grainTypeId));
    }

    private Calculation calculate(Long grainTypeId, GrainType grain, Long branchId) {
        BigDecimal stock = weighingRecordRepository.sumNetWeightByGrainTypeAndBranch(grainTypeId, branchId);
        BigDecimal margin = calculator.marginPercentage(stock);
        BigDecimal sellingPrice = calculator.sellingPrice(grain.getPurchasePricePerTon(), margin);
        return new Calculation(stock, margin, sellingPrice);
    }

    /** Resultado interno do cálculo, reutilizado pelas duas facetas. */
    private record Calculation(BigDecimal stock, BigDecimal margin, BigDecimal sellingPrice) {
    }
}
