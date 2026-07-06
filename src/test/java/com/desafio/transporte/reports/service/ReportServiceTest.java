package com.desafio.transporte.reports.service;

import com.desafio.transporte.common.exception.UnprocessableEntityException;
import com.desafio.transporte.reports.record.GrainMarginReportItem;
import com.desafio.transporte.reports.record.SupplierRankingItem;
import com.desafio.transporte.reports.record.WeighingVolumeReportItem;
import com.desafio.transporte.reports.repository.ReportRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Valida a orquestração do {@code ReportService}: validação de período/limit (422), arredondamento
 * HALF_UP escala 2 na margem/preço médios, e numeração/corte do ranking de fornecedores. As
 * agregações em si (SQL/JPQL) são cobertas por {@code ReportRepositoryTest}; aqui o repositório é
 * mockado.
 */
@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private ReportRepository repository;

    private ReportService service() {
        return new ReportService(repository);
    }

    // ---------- weighingVolumeByBranch ----------

    @Test
    void devolveVolumePorFilialSemParametros() {
        ReportRepository.WeighingVolumeByBranch projecao = mock(ReportRepository.WeighingVolumeByBranch.class);
        when(projecao.getBranchId()).thenReturn(1L);
        when(projecao.getBranchName()).thenReturn("Filial A");
        when(projecao.getWeighingCount()).thenReturn(3L);
        when(projecao.getTotalNetWeight()).thenReturn(new BigDecimal("15.000"));
        when(repository.weighingVolumeByBranch(null, null)).thenReturn(List.of(projecao));

        List<WeighingVolumeReportItem> resultado = service().weighingVolumeByBranch(null, null);

        assertThat(resultado).containsExactly(
                new WeighingVolumeReportItem(1L, "Filial A", 3L, new BigDecimal("15.000")));
    }

    @Test
    void rejeitaVolumePorFilialComStartDateAposEndDate() {
        Instant inicio = Instant.parse("2026-06-10T00:00:00Z");
        Instant fim = Instant.parse("2026-06-01T00:00:00Z");

        assertThatThrownBy(() -> service().weighingVolumeByBranch(inicio, fim))
                .isInstanceOf(UnprocessableEntityException.class);
    }

    @Test
    void aceitaVolumePorFilialComStartDateIgualEndDate() {
        Instant instante = Instant.parse("2026-06-10T00:00:00Z");
        when(repository.weighingVolumeByBranch(instante, instante)).thenReturn(List.of());

        assertThat(service().weighingVolumeByBranch(instante, instante)).isEmpty();
    }

    // ---------- averageMarginByGrain ----------

    @Test
    void arredondaMargemEPrecoMedioParaEscalaDoisHalfUp() {
        ReportRepository.AverageMarginByGrain projecao = mock(ReportRepository.AverageMarginByGrain.class);
        when(projecao.getGrainTypeId()).thenReturn(5L);
        when(projecao.getGrainTypeName()).thenReturn("Soja");
        when(projecao.getAverageMarginPercent()).thenReturn(new BigDecimal("12.345"));
        when(projecao.getAverageSellingPricePerTon()).thenReturn(new BigDecimal("1348.075"));
        when(projecao.getSampleCount()).thenReturn(4L);
        when(repository.averageMarginByGrain()).thenReturn(List.of(projecao));

        List<GrainMarginReportItem> resultado = service().averageMarginByGrain();

        assertThat(resultado).containsExactly(
                new GrainMarginReportItem(5L, "Soja", new BigDecimal("12.35"), new BigDecimal("1348.08"), 4L));
    }

    @Test
    void margemMediaSemNenhumGraoComSnapshotDevolveListaVazia() {
        when(repository.averageMarginByGrain()).thenReturn(List.of());

        assertThat(service().averageMarginByGrain()).isEmpty();
    }

    // ---------- supplierRanking ----------

    @Test
    void numeraRankingDeFornecedoresAPartirDeUm() {
        ReportRepository.SupplierVolume maior = mock(ReportRepository.SupplierVolume.class);
        when(maior.getSupplierId()).thenReturn(1L);
        when(maior.getSupplierName()).thenReturn("Fornecedor Maior");
        when(maior.getTotalNetWeight()).thenReturn(new BigDecimal("60.000"));
        when(maior.getWeighingCount()).thenReturn(2L);

        ReportRepository.SupplierVolume menor = mock(ReportRepository.SupplierVolume.class);
        when(menor.getSupplierId()).thenReturn(2L);
        when(menor.getSupplierName()).thenReturn("Fornecedor Menor");
        when(menor.getTotalNetWeight()).thenReturn(new BigDecimal("10.000"));
        when(menor.getWeighingCount()).thenReturn(1L);

        when(repository.supplierVolumeRanking(null, null)).thenReturn(List.of(maior, menor));

        List<SupplierRankingItem> resultado = service().supplierRanking(null, null, null);

        assertThat(resultado).containsExactly(
                new SupplierRankingItem(1, 1L, "Fornecedor Maior", new BigDecimal("60.000"), 2L),
                new SupplierRankingItem(2, 2L, "Fornecedor Menor", new BigDecimal("10.000"), 1L));
    }

    @Test
    void aplicaLimitCortandoOTopoDoRanking() {
        ReportRepository.SupplierVolume primeiro = mock(ReportRepository.SupplierVolume.class);
        when(primeiro.getSupplierId()).thenReturn(1L);
        when(primeiro.getSupplierName()).thenReturn("Fornecedor 1");
        when(primeiro.getTotalNetWeight()).thenReturn(new BigDecimal("100.000"));
        when(primeiro.getWeighingCount()).thenReturn(1L);

        ReportRepository.SupplierVolume segundo = mock(ReportRepository.SupplierVolume.class);

        when(repository.supplierVolumeRanking(null, null)).thenReturn(List.of(primeiro, segundo));

        List<SupplierRankingItem> resultado = service().supplierRanking(null, null, 1);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).position()).isEqualTo(1);
        assertThat(resultado.get(0).supplierId()).isEqualTo(1L);
        verify(segundo, never()).getSupplierId();
    }

    @Test
    void limitMaiorQueOTamanhoDaListaDevolveTudoSemErro() {
        ReportRepository.SupplierVolume unico = mock(ReportRepository.SupplierVolume.class);
        when(unico.getSupplierId()).thenReturn(1L);
        when(unico.getSupplierName()).thenReturn("Fornecedor Único");
        when(unico.getTotalNetWeight()).thenReturn(new BigDecimal("5.000"));
        when(unico.getWeighingCount()).thenReturn(1L);
        when(repository.supplierVolumeRanking(null, null)).thenReturn(List.of(unico));

        List<SupplierRankingItem> resultado = service().supplierRanking(null, null, 100);

        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0).position()).isEqualTo(1);
    }

    @Test
    void rejeitaLimitZeroOuNegativo() {
        assertThatThrownBy(() -> service().supplierRanking(null, null, 0))
                .isInstanceOf(UnprocessableEntityException.class);
        assertThatThrownBy(() -> service().supplierRanking(null, null, -1))
                .isInstanceOf(UnprocessableEntityException.class);
    }

    @Test
    void rejeitaRankingComStartDateAposEndDate() {
        Instant inicio = Instant.parse("2026-06-10T00:00:00Z");
        Instant fim = Instant.parse("2026-06-01T00:00:00Z");

        assertThatThrownBy(() -> service().supplierRanking(inicio, fim, null))
                .isInstanceOf(UnprocessableEntityException.class);
    }

    @Test
    void semLimiteDevolveRankingCompleto() {
        ReportRepository.SupplierVolume unico = mock(ReportRepository.SupplierVolume.class);
        when(unico.getSupplierId()).thenReturn(9L);
        when(unico.getSupplierName()).thenReturn("Fornecedor Único");
        when(unico.getTotalNetWeight()).thenReturn(new BigDecimal("1.000"));
        when(unico.getWeighingCount()).thenReturn(1L);
        when(repository.supplierVolumeRanking(null, null)).thenReturn(List.of(unico));

        assertThat(service().supplierRanking(null, null, null)).hasSize(1);
    }
}
