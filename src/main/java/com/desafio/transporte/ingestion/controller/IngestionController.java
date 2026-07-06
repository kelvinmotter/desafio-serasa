package com.desafio.transporte.ingestion.controller;

import com.desafio.transporte.ingestion.record.IngestionRequest;
import com.desafio.transporte.ingestion.service.IngestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint de ingestão das leituras do ESP32. Comunicação fire-and-forget: a balança NÃO espera
 * resposta de negócio — só a validação de entrada (payload) e a autenticação são síncronas; a
 * leitura autenticada é registrada no buffer e o endpoint responde <b>202 Accepted</b> imediatamente.
 * Estabilização e persistência ocorrem fora da thread da requisição.
 */
@RestController
@RequestMapping("/ingestion")
@Tag(name = "Ingestão", description = "Recebimento das leituras de peso do ESP32 (fire-and-forget).")
public class IngestionController {

    /** Credencial da balança (feature extras): {@link com.desafio.transporte.registration.scale.entity.Scale#getApiKey()}. */
    public static final String API_KEY_HEADER = "X-Scale-Api-Key";

    /** Chave de idempotência opcional (feature extras): deduplica retentativas da mesma leitura física. */
    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    private final IngestionService service;

    public IngestionController(IngestionService service) {
        this.service = service;
    }

    @PostMapping("/readings")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(
            summary = "Recebe uma leitura do ESP32",
            description = "Payload { id, plate, weight }: id = externalId da balança, plate = placa do "
                    + "caminhão, weight = peso bruto em toneladas. Header obrigatório X-Scale-Api-Key "
                    + "(credencial da balança); header opcional Idempotency-Key para deduplicar "
                    + "retentativas da mesma leitura física. Fire-and-forget: registra a leitura no "
                    + "buffer e responde 202 imediatamente; estabilização e persistência ocorrem de forma "
                    + "assíncrona.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Leitura aceita (não há corpo de resposta)."),
            @ApiResponse(responseCode = "400", description = "Payload inválido (campo ausente, placa fora do "
                    + "formato Mercosul/antigo ou peso não-positivo)."),
            @ApiResponse(responseCode = "401", description = "X-Scale-Api-Key ausente ou inválida.")
    })
    public void receive(@Valid @RequestBody IngestionRequest request,
                        @RequestHeader(name = API_KEY_HEADER, required = false) String apiKey,
                        @RequestHeader(name = IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey) {
        service.receive(request, apiKey, idempotencyKey);
    }
}
