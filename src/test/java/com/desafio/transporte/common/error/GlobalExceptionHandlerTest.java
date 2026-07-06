package com.desafio.transporte.common.error;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Valida que o {@link GlobalExceptionHandler} mapeia cada exceção para o código HTTP
 * e o corpo padrão {@link ApiError} corretos.
 */
@WebMvcTest(ErrorProbeController.class)
@Import(GlobalExceptionHandler.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void validacaoDeCorpoRetorna400ComFieldErrors() throws Exception {
        mockMvc.perform(post("/__probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/__probe/validate"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
    }

    @Test
    void corpoMalformadoRetorna400() throws Exception {
        mockMvc.perform(post("/__probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ malformed json "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void recursoInexistenteRetorna404() throws Exception {
        mockMvc.perform(get("/__probe/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Branch não encontrado(a): 1"));
    }

    @Test
    void conflitoRetorna409() throws Exception {
        mockMvc.perform(get("/__probe/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Código já cadastrado"));
    }

    @Test
    void referenciaInexistenteRetorna422() throws Exception {
        mockMvc.perform(get("/__probe/unprocessable"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("Referência inexistente para Branch: 99"));
    }

    @Test
    void violacaoDeUnicidadeNoBancoRetorna409ComMensagemGenerica() throws Exception {
        mockMvc.perform(get("/__probe/data-integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                // não vaza o nome do índice/constraint do banco
                .andExpect(jsonPath("$.message").value("Violação de integridade de dados"));
    }

    @Test
    void credencialAusenteOuInvalidaRetorna401() throws Exception {
        mockMvc.perform(get("/__probe/unauthorized"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }
}
