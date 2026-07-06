package com.desafio.transporte.reports.service;

import com.desafio.transporte.common.exception.UnprocessableEntityException;
import com.desafio.transporte.reports.record.GrainMarginReportItem;
import com.desafio.transporte.reports.record.SupplierRankingItem;
import com.desafio.transporte.reports.record.WeighingVolumeReportItem;
import com.desafio.transporte.reports.repository.ReportRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Orquestra os 3 relatórios administrativos: valida os parâmetros de consulta, delega a agregação ao
 * {@link ReportRepository} e converte as projeções para os records de saída (arredondamento e
 * numeração do ranking). Leitura pura — nenhuma escrita, nenhuma regra de negócio de domínio.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ReportService {

    ReportRepository repository;

    /** Volume de pesagens por filial, num período opcional (ambos os limites inclusive). */
    @Transactional(readOnly = true)
    public List<WeighingVolumeReportItem> weighingVolumeByBranch(Instant startDate, Instant endDate) {
        validatePeriod(startDate, endDate);
        return repository.weighingVolumeByBranch(startDate, endDate).stream()
                .map(p -> new WeighingVolumeReportItem(
                        p.getBranchId(), p.getBranchName(), p.getWeighingCount(), p.getTotalNetWeight()))
                .toList();
    }

    /**
     * Margem média aplicada e preço de venda médio por tonelada, por tipo de grão — usando o
     * snapshot congelado na estabilização. Grãos sem nenhuma pesagem com snapshot não aparecem.
     */
    @Transactional(readOnly = true)
    public List<GrainMarginReportItem> averageMarginByGrain() {
        return repository.averageMarginByGrain().stream()
                .map(p -> new GrainMarginReportItem(
                        p.getGrainTypeId(),
                        p.getGrainTypeName(),
                        round(p.getAverageMarginPercent()),
                        round(p.getAverageSellingPricePerTon()),
                        p.getSampleCount()))
                .toList();
    }

    /**
     * Ranking de fornecedores por volume entregue, num período opcional, do maior para o menor.
     * {@code limit}, se informado, corta o topo N; a posição (1-based) é atribuída após o corte.
     */
    @Transactional(readOnly = true)
    public List<SupplierRankingItem> supplierRanking(Instant startDate, Instant endDate, Integer limit) {
        validatePeriod(startDate, endDate);
        validateLimit(limit);

        List<ReportRepository.SupplierVolume> volumes = repository.supplierVolumeRanking(startDate, endDate);
        if (limit != null && limit < volumes.size()) {
            // cópia explícita: subList(...) devolveria uma view sobre a lista original, frágil a
            // mudanças futuras no tipo concreto retornado pelo repositório.
            volumes = new ArrayList<>(volumes.subList(0, limit));
        }

        List<SupplierRankingItem> ranking = new ArrayList<>(volumes.size());
        int position = 1;
        for (ReportRepository.SupplierVolume volume : volumes) {
            ranking.add(new SupplierRankingItem(
                    position++, volume.getSupplierId(), volume.getSupplierName(),
                    volume.getTotalNetWeight(), volume.getWeighingCount()));
        }
        return ranking;
    }

    /** Combinação de valores individualmente válidos, porém semanticamente inconsistente — 422. */
    private void validatePeriod(Instant startDate, Instant endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new UnprocessableEntityException("startDate não pode ser posterior a endDate");
        }
    }

    private void validateLimit(Integer limit) {
        if (limit != null && limit <= 0) {
            throw new UnprocessableEntityException("limit deve ser maior que zero");
        }
    }

    /** Escala monetária/percentual padrão do projeto (consistente com loadCost/sellingPricePerTon). */
    private BigDecimal round(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }
}
