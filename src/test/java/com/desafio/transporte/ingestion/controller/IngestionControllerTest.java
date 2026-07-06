package com.desafio.transporte.ingestion.controller;

import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.UnauthorizedException;
import com.desafio.transporte.ingestion.service.IngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Valida o contrato HTTP da ingestão: 202 fire-and-forget no happy path, 400 em payload inválido e
 * 401 quando a autenticação da balança (feature extras) falha.
 */
@WebMvcTest(IngestionController.class)
@Import(GlobalExceptionHandler.class)
class IngestionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IngestionService service;

    private static final String VALID_BODY = """
            {"id":"hash-scale-001","plate":"ABC1D23","weight":25.480}
            """;

    @Test
    void aceitaLeituraComHeaderValidoRetorna202() throws Exception {
        mockMvc.perform(post("/ingestion/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IngestionController.API_KEY_HEADER, "chave-valida")
                        .content(VALID_BODY))
                .andExpect(status().isAccepted());

        verify(service).receive(any(), eq("chave-valida"), isNull());
    }

    @Test
    void repassaIdempotencyKeyAoService() throws Exception {
        mockMvc.perform(post("/ingestion/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IngestionController.API_KEY_HEADER, "chave-valida")
                        .header(IngestionController.IDEMPOTENCY_KEY_HEADER, "retry-1")
                        .content(VALID_BODY))
                .andExpect(status().isAccepted());

        verify(service).receive(any(), eq("chave-valida"), eq("retry-1"));
    }

    @Test
    void semHeaderDeAutenticacaoRetorna401() throws Exception {
        doThrow(new UnauthorizedException("Credencial de balança ausente ou inválida"))
                .when(service).receive(any(), isNull(), isNull());

        mockMvc.perform(post("/ingestion/readings").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void pesoAusenteRetorna400() throws Exception {
        String semPeso = """
                {"id":"hash-scale-001","plate":"ABC1D23"}
                """;

        mockMvc.perform(post("/ingestion/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IngestionController.API_KEY_HEADER, "chave-valida")
                        .content(semPeso))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("weight"));

        verify(service, never()).receive(any(), any(), any());
    }

    @Test
    void placaInvalidaRetorna400() throws Exception {
        String placaRuim = """
                {"id":"hash-scale-001","plate":"XX","weight":25.480}
                """;

        mockMvc.perform(post("/ingestion/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IngestionController.API_KEY_HEADER, "chave-valida")
                        .content(placaRuim))
                .andExpect(status().isBadRequest());

        verify(service, never()).receive(any(), any(), any());
    }

    @Test
    void pesoNegativoRetorna400() throws Exception {
        String pesoNegativo = """
                {"id":"hash-scale-001","plate":"ABC1D23","weight":-1.0}
                """;

        mockMvc.perform(post("/ingestion/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(IngestionController.API_KEY_HEADER, "chave-valida")
                        .content(pesoNegativo))
                .andExpect(status().isBadRequest());

        verify(service, never()).receive(any(), any(), any());
    }
}
