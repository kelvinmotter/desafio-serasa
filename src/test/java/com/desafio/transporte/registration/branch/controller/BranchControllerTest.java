package com.desafio.transporte.registration.branch.controller;

import com.desafio.transporte.registration.branch.record.BranchResponse;
import com.desafio.transporte.registration.branch.service.BranchService;
import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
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

/** Valida o contrato HTTP do BranchController: códigos de status, @Valid e mapeamento de erros. */
@WebMvcTest(BranchController.class)
@Import(GlobalExceptionHandler.class)
class BranchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BranchService service;

    private static final String VALID_BODY = """
            {"code":"FIL-001","name":"Filial Centro","city":"Londrina","state":"PR","address":"Rua X"}
            """;

    @Test
    void criaFilialRetorna201ComLocation() throws Exception {
        when(service.create(any())).thenReturn(
                new BranchResponse(1L, "FIL-001", "Filial Centro", "Londrina", "PR", "Rua X"));

        mockMvc.perform(post("/branches").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/branches/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.code").value("FIL-001"));
    }

    @Test
    void buscaPorIdRetorna200() throws Exception {
        when(service.findById(1L)).thenReturn(
                new BranchResponse(1L, "FIL-001", "Filial Centro", "Londrina", "PR", "Rua X"));

        mockMvc.perform(get("/branches/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void atualizaFilialRetorna200() throws Exception {
        when(service.update(eq(1L), any())).thenReturn(
                new BranchResponse(1L, "FIL-001", "Filial Renomeada", "Londrina", "PR", "Rua X"));

        mockMvc.perform(put("/branches/1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Filial Renomeada"));
    }

    @Test
    void buscaInexistenteRetorna404() throws Exception {
        when(service.findById(99L)).thenThrow(new ResourceNotFoundException("Filial", 99L));

        mockMvc.perform(get("/branches/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void corpoInvalidoRetorna400() throws Exception {
        String semCodigo = """
                {"code":"","name":"Filial","city":"Londrina","state":"PR","address":"Rua X"}
                """;

        mockMvc.perform(post("/branches").contentType(MediaType.APPLICATION_JSON).content(semCodigo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("code"));
    }

    @Test
    void ufInvalidaRetorna400() throws Exception {
        String ufMinuscula = """
                {"code":"FIL-001","name":"Filial","city":"Londrina","state":"pr","address":"Rua X"}
                """;

        mockMvc.perform(post("/branches").contentType(MediaType.APPLICATION_JSON).content(ufMinuscula))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("state"));
    }

    @Test
    void deletaRetorna204() throws Exception {
        mockMvc.perform(delete("/branches/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(eq(1L));
    }
}
