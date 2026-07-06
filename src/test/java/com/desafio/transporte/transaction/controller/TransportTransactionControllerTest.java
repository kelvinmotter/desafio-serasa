package com.desafio.transporte.transaction.controller;

import com.desafio.transporte.common.error.GlobalExceptionHandler;
import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.common.exception.UnprocessableEntityException;
import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.record.TransportTransactionResponse;
import com.desafio.transporte.transaction.service.TransportTransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Valida o contrato HTTP da Transação: abertura, transições, e mapeamento de erros (400/404/409/422). */
@WebMvcTest(TransportTransactionController.class)
@Import(GlobalExceptionHandler.class)
class TransportTransactionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TransportTransactionService service;

    private static final String VALID_BODY = """
            {"truckId":1,"grainTypeId":2,"branchId":3,"supplierId":4}
            """;

    private static TransportTransactionResponse response(TransactionStatus status) {
        return new TransportTransactionResponse(1L, 1L, 2L, 3L, 4L, status, Instant.now(), null);
    }

    @Test
    void abreTransacaoRetorna201ComLocation() throws Exception {
        when(service.open(any())).thenReturn(response(TransactionStatus.OPEN));

        mockMvc.perform(post("/transactions").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/transactions/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void finalizaRetorna200() throws Exception {
        when(service.finish(1L)).thenReturn(response(TransactionStatus.FINISHED));

        mockMvc.perform(post("/transactions/1/finish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINISHED"));
    }

    @Test
    void cancelaRetorna200() throws Exception {
        when(service.cancel(1L)).thenReturn(response(TransactionStatus.CANCELLED));

        mockMvc.perform(post("/transactions/1/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void transicaoInvalidaRetorna409() throws Exception {
        when(service.finish(1L)).thenThrow(new ConflictException("Não é possível finalizar uma transação com status FINISHED"));

        mockMvc.perform(post("/transactions/1/finish"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void transacaoInexistenteRetorna404() throws Exception {
        when(service.findById(99L)).thenThrow(new ResourceNotFoundException("Transação de Transporte", 99L));

        mockMvc.perform(get("/transactions/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void referenciaInexistenteNaAberturaRetorna422() throws Exception {
        when(service.open(any())).thenThrow(new UnprocessableEntityException("Caminhão", 1L));

        mockMvc.perform(post("/transactions").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void referenciaNulaRetorna400() throws Exception {
        String semTruck = """
                {"grainTypeId":2,"branchId":3,"supplierId":4}
                """;

        mockMvc.perform(post("/transactions").contentType(MediaType.APPLICATION_JSON).content(semTruck))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("truckId"));
    }

    @Test
    void deletaRetorna204() throws Exception {
        mockMvc.perform(delete("/transactions/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(eq(1L));
    }
}
