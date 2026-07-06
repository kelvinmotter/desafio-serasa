package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.StabilizationProperties;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Buffer de leituras de alta frequência do ESP32, sobre Redis. Cada par (balança, placa) tem sua
 * própria janela deslizante — uma LIST Redis capada nas últimas {@code window} leituras — isolada e
 * thread-safe, suportando múltiplas balanças/caminhões simultâneos. O TTL é renovado a cada leitura;
 * quando as leituras cessam (caminhão saiu sem sinalizar fim), o Redis expira o buffer sozinho, sem
 * scheduler de limpeza.
 *
 * <p>Este componente cuida apenas do armazenamento da janela (append/leitura/limpeza); a decisão de
 * estabilização fica no {@code StabilizationComponent}.
 *
 * <p><b>Risco residual (aceito):</b> {@link #append} faz {@code rightPush + trim + expire} em três
 * comandos não atômicos. Como a chave é isolada por balança+placa e o ESP32 emite serialmente por
 * balança, o {@code trim(-window, -1)} sempre preserva as N últimas leituras — o pior caso é ordem
 * transitória entre leituras adjacentes, nunca perda de janela. Atomicidade estrita (script Lua)
 * fica como hardening futuro; a persistência única, ponto realmente sensível, é garantida por
 * marcador atômico no {@code StabilizationComponent} e pela constraint UNIQUE do {@code WeighingRecord}.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class WeighingBufferComponent {

    private static final String KEY_PREFIX = "weighing:";

    StringRedisTemplate redis;
    StabilizationProperties properties;

    /**
     * Anexa uma leitura à janela da balança+placa, mantém apenas as últimas {@code window} leituras,
     * renova o TTL e devolve a janela corrente (para o chamador avaliar a estabilização).
     */
    public List<BigDecimal> append(String scaleExternalId, String plate, BigDecimal weight) {
        String key = key(scaleExternalId, plate);
        ListOperations<String, String> ops = redis.opsForList();
        ops.rightPush(key, weight.toPlainString());
        // mantém somente as últimas N leituras (janela deslizante)
        ops.trim(key, -properties.window(), -1);
        redis.expire(key, properties.ttl());
        return read(key);
    }

    /** Lê a janela corrente de leituras (mais antiga → mais recente); vazia se não houver buffer. */
    public List<BigDecimal> read(String scaleExternalId, String plate) {
        return read(key(scaleExternalId, plate));
    }

    /** Remove o buffer da balança+placa (ex.: após consumir uma pesagem estabilizada). */
    public void clear(String scaleExternalId, String plate) {
        redis.delete(key(scaleExternalId, plate));
    }

    private List<BigDecimal> read(String key) {
        List<String> raw = redis.opsForList().range(key, 0, -1);
        return raw == null ? List.of() : raw.stream().map(BigDecimal::new).toList();
    }

    private String key(String scaleExternalId, String plate) {
        return KEY_PREFIX + scaleExternalId + ":" + plate;
    }
}
