package com.desafio.transporte.registration.supplier.controller;

import com.desafio.transporte.registration.supplier.record.SupplierResponse;
import com.desafio.transporte.registration.supplier.service.SupplierService;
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

/** Valida o contrato HTTP do SupplierController: códigos de status, @Valid e mapeamento de erros. */
@WebMvcTest(SupplierController.class)
@Import(GlobalExceptionHandler.class)
class SupplierControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SupplierService service;

    private static final String VALID_BODY = """
            {"code":"FOR-001","name":"Fazenda Boa Vista","city":"Cambé","state":"PR","address":"Estrada Rural"}
            """;

    @Test
    void criaFornecedorRetorna201ComLocation() throws Exception {
        when(service.create(any())).thenReturn(
                new SupplierResponse(1L, "FOR-001", "Fazenda Boa Vista", "Cambé", "PR", "Estrada Rural"));

        mockMvc.perform(post("/suppliers").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/suppliers/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.code").value("FOR-001"));
    }

    @Test
    void buscaPorIdRetorna200() throws Exception {
        when(service.findById(1L)).thenReturn(
                new SupplierResponse(1L, "FOR-001", "Fazenda Boa Vista", "Cambé", "PR", "Estrada Rural"));

        mockMvc.perform(get("/suppliers/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void atualizaFornecedorRetorna200() throws Exception {
        when(service.update(eq(1L), any())).thenReturn(
                new SupplierResponse(1L, "FOR-001", "Fazenda Renomeada", "Cambé", "PR", "Estrada Rural"));

        mockMvc.perform(put("/suppliers/1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Fazenda Renomeada"));
    }

    @Test
    void buscaInexistenteRetorna404() throws Exception {
        when(service.findById(99L)).thenThrow(new ResourceNotFoundException("Fornecedor", 99L));

        mockMvc.perform(get("/suppliers/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void corpoInvalidoRetorna400() throws Exception {
        String semCodigo = """
                {"code":"","name":"Fazenda","city":"Cambé","state":"PR","address":"Estrada Rural"}
                """;

        mockMvc.perform(post("/suppliers").contentType(MediaType.APPLICATION_JSON).content(semCodigo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("code"));
    }

    @Test
    void ufInvalidaRetorna400() throws Exception {
        String ufMinuscula = """
                {"code":"FOR-001","name":"Fazenda","city":"Cambé","state":"pr","address":"Estrada Rural"}
                """;

        mockMvc.perform(post("/suppliers").contentType(MediaType.APPLICATION_JSON).content(ufMinuscula))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("state"));
    }

    @Test
    void deletaRetorna204() throws Exception {
        mockMvc.perform(delete("/suppliers/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(eq(1L));
    }
}
