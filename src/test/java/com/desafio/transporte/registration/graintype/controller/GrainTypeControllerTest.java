package com.desafio.transporte.registration.graintype.controller;

import com.desafio.transporte.registration.graintype.record.GrainTypeResponse;
import com.desafio.transporte.registration.graintype.service.GrainTypeService;
import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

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

/** Valida o contrato HTTP do GrainTypeController: status, @Valid e mapeamento de erros (409/400). */
@WebMvcTest(GrainTypeController.class)
@Import(GlobalExceptionHandler.class)
class GrainTypeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GrainTypeService service;

    private static final String VALID_BODY = """
            {"name":"Soja","purchasePricePerTon":1250.50}
            """;

    @Test
    void criaGrainTypeRetorna201ComLocationEAvailableQuantity() throws Exception {
        when(service.create(any())).thenReturn(
                new GrainTypeResponse(1L, "Soja", new BigDecimal("1250.50"), BigDecimal.ZERO));

        mockMvc.perform(post("/grain-types").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/grain-types/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.availableQuantity").value(0));
    }

    @Test
    void buscaPorIdRetorna200() throws Exception {
        when(service.findById(1L)).thenReturn(
                new GrainTypeResponse(1L, "Soja", new BigDecimal("1250.50"), BigDecimal.ZERO));

        mockMvc.perform(get("/grain-types/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Soja"));
    }

    @Test
    void atualizaGrainTypeRetorna200() throws Exception {
        when(service.update(eq(1L), any())).thenReturn(
                new GrainTypeResponse(1L, "Soja", new BigDecimal("1300.00"), BigDecimal.ZERO));

        mockMvc.perform(put("/grain-types/1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void buscaInexistenteRetorna404() throws Exception {
        when(service.findById(99L)).thenThrow(new ResourceNotFoundException("Tipo de Grão", 99L));

        mockMvc.perform(get("/grain-types/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void nomeDuplicadoRetorna409() throws Exception {
        when(service.create(any())).thenThrow(new ConflictException("Tipo de Grão já cadastrado com o nome: Soja"));

        mockMvc.perform(post("/grain-types").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void precoNegativoRetorna400() throws Exception {
        String precoNegativo = """
                {"name":"Soja","purchasePricePerTon":-1}
                """;

        mockMvc.perform(post("/grain-types").contentType(MediaType.APPLICATION_JSON).content(precoNegativo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("purchasePricePerTon"));
    }

    @Test
    void nomeEmBrancoRetorna400() throws Exception {
        String semNome = """
                {"name":"","purchasePricePerTon":1250.50}
                """;

        mockMvc.perform(post("/grain-types").contentType(MediaType.APPLICATION_JSON).content(semNome))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
    }

    @Test
    void deletaRetorna204() throws Exception {
        mockMvc.perform(delete("/grain-types/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(eq(1L));
    }
}
