package com.desafio.transporte.ingestion.service;

import com.desafio.transporte.common.exception.UnauthorizedException;
import com.desafio.transporte.ingestion.component.StabilizationComponent;
import com.desafio.transporte.ingestion.component.ScaleAuthComponent;
import com.desafio.transporte.ingestion.component.WeighingBufferComponent;
import com.desafio.transporte.ingestion.config.IngestionSecurityProperties;
import com.desafio.transporte.ingestion.record.IngestionRequest;
import com.desafio.transporte.registration.truck.component.PlateNormalizer;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Recebe as leituras do ESP32 (fire-and-forget). No caminho síncrono da requisição valida a
 * autenticação da balança (feature extras), deduplica por {@code Idempotency-Key} quando presente, e
 * — se tudo passar — normaliza a placa e anexa a leitura ao buffer, devolvendo o controle para o 202.
 * A estabilização e a eventual persistência rodam <b>fora da thread da requisição</b>, em um executor
 * dedicado.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);
    private static final String IDEMPOTENCY_KEY_PREFIX = "idem:";

    WeighingBufferComponent buffer;
    StabilizationComponent stabilization;
    PlateNormalizer plateNormalizer;
    @Qualifier("ingestionExecutor")
    Executor executor;
    ScaleAuthComponent scaleAuth;
    StringRedisTemplate redis;
    IngestionSecurityProperties securityProperties;

    /**
     * Autentica, deduplica (se {@code idempotencyKey} vier preenchida) e registra a leitura no
     * buffer, disparando a estabilização assíncrona. Retorna rápido (fire-and-forget).
     *
     * @throws UnauthorizedException se {@code apiKey} estiver ausente ou não corresponder à balança
     *                               do {@code id} do payload — nada é anexado ao buffer nesse caso
     */
    public void receive(IngestionRequest request, String apiKey, String idempotencyKey) {
        String scaleExternalId = request.id();
        if (!scaleAuth.isAuthorized(scaleExternalId, apiKey)) {
            throw new UnauthorizedException("Credencial de balança ausente ou inválida");
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank() && isRetry(idempotencyKey)) {
            log.debug("Leitura ignorada: retentativa detectada [scale={}, idempotencyKey={}]",
                    scaleExternalId, idempotencyKey);
            return; // no-op idempotente: já processada dentro da janela de deduplicação
        }
        String plate = plateNormalizer.normalize(request.plate());
        List<BigDecimal> janela = buffer.append(scaleExternalId, plate, request.weight());
        executor.execute(() -> evaluateWithErrorHandling(scaleExternalId, plate, janela));
    }

    /**
     * {@code SET NX} atômico: a primeira chamada com uma chave adquire o marcador (não é
     * retentativa); chamadas subsequentes com a mesma chave, dentro do TTL, são retentativa.
     */
    private boolean isRetry(String idempotencyKey) {
        Boolean primeira = redis.opsForValue().setIfAbsent(
                IDEMPOTENCY_KEY_PREFIX + idempotencyKey, "1", securityProperties.idempotencyTtl());
        return !Boolean.TRUE.equals(primeira);
    }

    /**
     * Roda a estabilização fora da requisição. Como o 202 já foi devolvido, não há resposta HTTP para
     * carregar uma falha — por isso QUALQUER exceção é capturada e logada em ERROR com o identificador
     * {@code scale+plate}, em vez de desaparecer silenciosamente. Nunca propaga para fora do executor.
     */
    private void evaluateWithErrorHandling(String scaleExternalId, String plate, List<BigDecimal> janela) {
        try {
            stabilization.evaluate(scaleExternalId, plate, janela);
        } catch (Exception e) {
            log.error("Falha ao estabilizar/finalizar pesagem [scale={}, plate={}]", scaleExternalId, plate, e);
        }
    }
}
