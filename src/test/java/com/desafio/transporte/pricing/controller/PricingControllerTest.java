package com.desafio.transporte.pricing.controller;

import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.pricing.record.QuoteResponse;
import com.desafio.transporte.pricing.service.PricingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Valida o contrato HTTP da cotação: 200 com corpo, 400 em parâmetro ausente/inválido, 404 mapeado. */
@WebMvcTest(PricingController.class)
@Import(GlobalExceptionHandler.class)
class PricingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PricingService service;

    @Test
    void cotacaoRetorna200ComCorpo() throws Exception {
        when(service.quote(2L, 3L)).thenReturn(new QuoteResponse(
                2L, 3L, new BigDecimal("1000.00"), new BigDecimal("12.50"),
                new BigDecimal("1125.00"), new BigDecimal("275.000")));

        mockMvc.perform(get("/pricing/quote").param("grainTypeId", "2").param("branchId", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grainTypeId").value(2))
                .andExpect(jsonPath("$.branchId").value(3))
                .andExpect(jsonPath("$.appliedMarginPercent").value(12.50))
                .andExpect(jsonPath("$.sellingPricePerTon").value(1125.00))
                .andExpect(jsonPath("$.availableQuantity").value(275.000));
    }

    @Test
    void parametroObrigatorioAusenteRetorna400() throws Exception {
        mockMvc.perform(get("/pricing/quote").param("grainTypeId", "2")) // sem branchId
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("branchId"));

        verify(service, never()).quote(any(), any());
    }

    @Test
    void parametroNaoNumericoRetorna400() throws Exception {
        mockMvc.perform(get("/pricing/quote").param("grainTypeId", "abc").param("branchId", "3"))
                .andExpect(status().isBadRequest());

        verify(service, never()).quote(any(), any());
    }

    @Test
    void graoOuFilialInexistenteRetorna404() throws Exception {
        when(service.quote(9L, 3L)).thenThrow(new ResourceNotFoundException("Tipo de Grão", 9L));

        mockMvc.perform(get("/pricing/quote").param("grainTypeId", "9").param("branchId", "3"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
