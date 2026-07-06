package com.desafio.transporte.registration.scale.controller;

import com.desafio.transporte.registration.scale.record.ScaleCreatedResponse;
import com.desafio.transporte.registration.scale.record.ScaleResponse;
import com.desafio.transporte.registration.scale.service.ScaleService;
import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Valida o contrato HTTP do ScaleController: status, @Valid e mapeamento de erros (400/422/409). */
@WebMvcTest(ScaleController.class)
@Import(GlobalExceptionHandler.class)
class ScaleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ScaleService service;

    private static final String VALID_BODY = """
            {"externalId":"hash-001","branchId":10}
            """;

    @Test
    void criaBalancaRetorna201ComLocationEApiKey() throws Exception {
        when(service.create(any())).thenReturn(new ScaleCreatedResponse(1L, "hash-001", 10L, "chave-gerada"));

        mockMvc.perform(post("/scales").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/scales/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.externalId").value("hash-001"))
                .andExpect(jsonPath("$.branchId").value(10))
                .andExpect(jsonPath("$.apiKey").value("chave-gerada"));
    }

    @Test
    void buscaPorIdRetorna200SemApiKey() throws Exception {
        when(service.findById(1L)).thenReturn(new ScaleResponse(1L, "hash-001", 10L));

        mockMvc.perform(get("/scales/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalId").value("hash-001"))
                .andExpect(jsonPath("$.apiKey").doesNotExist());
    }

    @Test
    void atualizaBalancaRetorna200SemApiKey() throws Exception {
        when(service.update(eq(1L), any())).thenReturn(new ScaleResponse(1L, "hash-001", 20L));

        mockMvc.perform(put("/scales/1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiKey").doesNotExist());
    }

    @Test
    void branchIdNuloRetorna400() throws Exception {
        String semBranch = """
                {"externalId":"hash-001"}
                """;

        mockMvc.perform(post("/scales").contentType(MediaType.APPLICATION_JSON).content(semBranch))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("branchId"));
    }

    @Test
    void filialInexistenteRetorna422() throws Exception {
        when(service.create(any())).thenThrow(new UnprocessableEntityException("Filial", 99L));

        mockMvc.perform(post("/scales").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void externalIdDuplicadoRetorna409() throws Exception {
        when(service.create(any())).thenThrow(new ConflictException("Balança já cadastrada com o id externo: hash-001"));

        mockMvc.perform(post("/scales").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void deletaRetorna204() throws Exception {
        mockMvc.perform(delete("/scales/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(eq(1L));
    }
}
