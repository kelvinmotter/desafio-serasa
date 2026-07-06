package com.desafio.transporte.reports.controller;

import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.UnprocessableEntityException;
import com.desafio.transporte.reports.record.GrainMarginReportItem;
import com.desafio.transporte.reports.record.SupplierRankingItem;
import com.desafio.transporte.reports.record.WeighingVolumeReportItem;
import com.desafio.transporte.reports.service.ReportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Valida o contrato HTTP dos 3 relatórios: 200 com corpo, 400 em parâmetro de data malformado, 422
 * propagado do service (intervalo/limit inválidos). A lógica de agregação/validação é do
 * {@code ReportService} (mockado aqui).
 */
@WebMvcTest(ReportController.class)
@Import(GlobalExceptionHandler.class)
class ReportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReportService service;

    // ---------- /reports/weighing-volume ----------

    @Test
    void volumePorFilialRetorna200ComCorpo() throws Exception {
        when(service.weighingVolumeByBranch(isNull(), isNull())).thenReturn(List.of(
                new WeighingVolumeReportItem(1L, "Filial A", 3L, new BigDecimal("15.000"))));

        mockMvc.perform(get("/reports/weighing-volume"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].branchId").value(1))
                .andExpect(jsonPath("$[0].branchName").value("Filial A"))
                .andExpect(jsonPath("$[0].weighingCount").value(3))
                .andExpect(jsonPath("$[0].totalNetWeight").value(15.000));
    }

    @Test
    void volumePorFilialComDataInvalidaRetorna400() throws Exception {
        mockMvc.perform(get("/reports/weighing-volume").param("startDate", "não-é-uma-data"))
                .andExpect(status().isBadRequest());

        verify(service, never()).weighingVolumeByBranch(any(), any());
    }

    @Test
    void volumePorFilialComPeriodoInvalidoRetorna422() throws Exception {
        when(service.weighingVolumeByBranch(any(), any()))
                .thenThrow(new UnprocessableEntityException("startDate não pode ser posterior a endDate"));

        mockMvc.perform(get("/reports/weighing-volume")
                        .param("startDate", "2026-06-10T00:00:00Z")
                        .param("endDate", "2026-06-01T00:00:00Z"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    // ---------- /reports/average-margin-by-grain ----------

    @Test
    void margemMediaPorGraoRetorna200ComCorpo() throws Exception {
        when(service.averageMarginByGrain()).thenReturn(List.of(
                new GrainMarginReportItem(5L, "Soja", new BigDecimal("12.35"), new BigDecimal("1348.08"), 4L)));

        mockMvc.perform(get("/reports/average-margin-by-grain"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].grainTypeId").value(5))
                .andExpect(jsonPath("$[0].grainTypeName").value("Soja"))
                .andExpect(jsonPath("$[0].averageMarginPercent").value(12.35))
                .andExpect(jsonPath("$[0].averageSellingPricePerTon").value(1348.08))
                .andExpect(jsonPath("$[0].sampleCount").value(4));
    }

    // ---------- /reports/supplier-ranking ----------

    @Test
    void rankingDeFornecedoresRetorna200ComCorpo() throws Exception {
        when(service.supplierRanking(isNull(), isNull(), eq(2))).thenReturn(List.of(
                new SupplierRankingItem(1, 1L, "Fornecedor A", new BigDecimal("60.000"), 2L)));

        mockMvc.perform(get("/reports/supplier-ranking").param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].position").value(1))
                .andExpect(jsonPath("$[0].supplierId").value(1))
                .andExpect(jsonPath("$[0].supplierName").value("Fornecedor A"))
                .andExpect(jsonPath("$[0].totalNetWeight").value(60.000));
    }

    @Test
    void rankingComLimitInvalidoRetorna422() throws Exception {
        when(service.supplierRanking(any(), any(), eq(0)))
                .thenThrow(new UnprocessableEntityException("limit deve ser maior que zero"));

        mockMvc.perform(get("/reports/supplier-ranking").param("limit", "0"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void rankingComLimitNaoNumericoRetorna400() throws Exception {
        mockMvc.perform(get("/reports/supplier-ranking").param("limit", "abc"))
                .andExpect(status().isBadRequest());

        verify(service, never()).supplierRanking(any(), any(), any());
    }

    @Test
    void rankingSemParametrosRetorna200() throws Exception {
        when(service.supplierRanking(isNull(), isNull(), isNull())).thenReturn(List.of());

        mockMvc.perform(get("/reports/supplier-ranking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }
}
