package com.desafio.transporte.registration.truck.controller;

import com.desafio.transporte.registration.truck.record.TruckResponse;
import com.desafio.transporte.registration.truck.service.TruckService;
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

/** Valida o contrato HTTP do TruckController: status, @Valid (placa/tara) e mapeamento de erros. */
@WebMvcTest(TruckController.class)
@Import(GlobalExceptionHandler.class)
class TruckControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TruckService service;

    private static final String VALID_BODY = """
            {"plate":"ABC1D23","tare":14.500}
            """;

    @Test
    void criaCaminhaoRetorna201ComLocation() throws Exception {
        when(service.create(any())).thenReturn(new TruckResponse(1L, "ABC1D23", new BigDecimal("14.500")));

        mockMvc.perform(post("/trucks").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/trucks/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.plate").value("ABC1D23"));
    }

    @Test
    void buscaPorIdRetorna200() throws Exception {
        when(service.findById(1L)).thenReturn(new TruckResponse(1L, "ABC1D23", new BigDecimal("14.500")));

        mockMvc.perform(get("/trucks/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plate").value("ABC1D23"));
    }

    @Test
    void atualizaCaminhaoRetorna200() throws Exception {
        when(service.update(eq(1L), any())).thenReturn(new TruckResponse(1L, "ABC1D23", new BigDecimal("15.000")));

        mockMvc.perform(put("/trucks/1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void buscaInexistenteRetorna404() throws Exception {
        when(service.findById(99L)).thenThrow(new ResourceNotFoundException("Caminhão", 99L));

        mockMvc.perform(get("/trucks/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void placaDuplicadaRetorna409() throws Exception {
        when(service.create(any())).thenThrow(new ConflictException("Caminhão já cadastrado com a placa: ABC1D23"));

        mockMvc.perform(post("/trucks").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void placaEmFormatoInvalidoRetorna400() throws Exception {
        String placaInvalida = """
                {"plate":"XX1234","tare":14.500}
                """;

        mockMvc.perform(post("/trucks").contentType(MediaType.APPLICATION_JSON).content(placaInvalida))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("plate"));
    }

    @Test
    void taraNaoPositivaRetorna400() throws Exception {
        String taraZero = """
                {"plate":"ABC1D23","tare":0}
                """;

        mockMvc.perform(post("/trucks").contentType(MediaType.APPLICATION_JSON).content(taraZero))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("tare"));
    }

    @Test
    void deletaRetorna204() throws Exception {
        mockMvc.perform(delete("/trucks/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(eq(1L));
    }
}
