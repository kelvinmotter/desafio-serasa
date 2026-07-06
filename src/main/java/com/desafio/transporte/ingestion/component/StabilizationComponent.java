package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.StabilizationProperties;
import com.desafio.transporte.ingestion.service.WeighingFinalizer;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Orquestra a detecção de estabilização: aplica a {@link StabilizationStrategy} sobre a janela e, ao
 * estabilizar, garante <b>persistência única</b> antes de finalizar a pesagem. A unicidade usa um
 * marcador atômico no Redis ({@code SET NX} na chave {@code weighing:lock:{scale}:{plate}}): apenas a
 * primeira execução adquire o lock e delega ao {@link WeighingFinalizer}; leituras concorrentes ou
 * subsequentes da mesma janela não disparam uma segunda pesagem. A constraint UNIQUE de
 * {@code WeighingRecord} é a rede de segurança final.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class StabilizationComponent {

    private static final String LOCK_PREFIX = "weighing:lock:";

    StabilizationStrategy strategy;
    WeighingBufferComponent buffer;
    StringRedisTemplate redis;
    StabilizationProperties properties;
    WeighingFinalizer finalizer;

    /**
     * Avalia a janela da balança+placa; se estabilizou e o marcador atômico é adquirido, finaliza a
     * pesagem e limpa o buffer. Idempotente: chamadas repetidas após a estabilização não persistem
     * uma segunda pesagem.
     */
    public void evaluate(String scaleExternalId, String plate, List<BigDecimal> janela) {
        Optional<BigDecimal> estabilizado = strategy.evaluate(janela);
        if (estabilizado.isEmpty()) {
            return; // ainda instável / janela insuficiente
        }
        String lockKey = LOCK_PREFIX + scaleExternalId + ":" + plate;
        // TTL PRÓPRIO do marcador (lockTtl), independente do TTL do buffer: governa a supressão de
        // dupla persistência e o prazo até uma finalização que falhou ser re-tentada, sem acoplar à
        // janela "caminhão saiu" do buffer. Precisa exceder a latência máxima da finalização.
        Boolean primeiro = redis.opsForValue().setIfAbsent(lockKey, "1", properties.lockTtl());
        if (!Boolean.TRUE.equals(primeiro)) {
            return; // outra execução já consumiu esta pesagem (persistência única)
        }
        // Se finalizar lançar, a exceção propaga (a T4.3 captura/loga no executor) e o buffer NÃO é
        // limpo; o marcador permanece até o lockTtl, então a re-tentativa só ocorre após ele expirar —
        // coerente com a janela de risco detecção↔commit documentada como trade-off aceito no plan.md.
        finalizer.finalize(scaleExternalId, plate, estabilizado.get());
        buffer.clear(scaleExternalId, plate);
    }
}
