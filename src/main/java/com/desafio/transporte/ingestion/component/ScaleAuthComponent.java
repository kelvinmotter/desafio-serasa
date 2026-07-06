package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.IngestionSecurityProperties;
import com.desafio.transporte.registration.scale.entity.Scale;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
import com.desafio.transporte.registration.scale.spi.ScaleAuthInvalidationPort;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Autentica leituras de ingestão comparando o header {@code X-Scale-Api-Key} com a {@code apiKey}
 * cadastrada da {@code Scale} — sem isso, qualquer cliente HTTP poderia injetar leituras falsas em
 * nome de uma balança existente. Cacheia a {@code apiKey} vigente no Redis
 * ({@code scale:auth:{externalId}}, TTL {@link IngestionSecurityProperties#cacheTtl()}) para evitar
 * um SELECT indexado a cada leitura (100ms/balança) no caminho síncrono do 202 — em cache miss,
 * consulta o {@link ScaleRepository} e popula o cache.
 *
 * <p><b>Balança inexistente ou soft-deleted nunca é cacheada</b> (nem positivo, nem negativo): evita
 * amplificar enumeração de {@code externalId} via cache, e o caminho de "balança desconhecida" já é
 * o caso raro (leitura malformada/mal configurada), não o caminho quente.
 *
 * <p>Implementa {@link ScaleAuthInvalidationPort} — a porta é <b>declarada por</b>
 * {@code registration.scale} (o consumidor que precisa notificar mudanças), esta classe é o
 * <b>provedor</b>; dependência de compilação sempre {@code ingestion -> registration.scale.spi}.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ScaleAuthComponent implements ScaleAuthInvalidationPort {

    private static final String CACHE_PREFIX = "scale:auth:";

    StringRedisTemplate redis;
    ScaleRepository scaleRepository;
    IngestionSecurityProperties properties;

    /**
     * Devolve {@code true} apenas se {@code scaleExternalId} corresponder a uma {@code Scale} ativa
     * cuja {@code apiKey} bate exatamente com a fornecida. {@code apiKey} nula/vazia nunca autoriza.
     */
    public boolean isAuthorized(String scaleExternalId, String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return false;
        }
        String vigente = resolveApiKey(scaleExternalId);
        return vigente != null && vigente.equals(apiKey);
    }

    private String resolveApiKey(String scaleExternalId) {
        String cacheKey = cacheKey(scaleExternalId);
        String cached = redis.opsForValue().get(cacheKey);
        if (cached != null) {
            return cached;
        }
        Optional<Scale> scale = scaleRepository.findByExternalIdAndDeletedAtIsNull(scaleExternalId);
        if (scale.isEmpty()) {
            return null; // balança inexistente/removida: não cacheia (nem positivo, nem negativo)
        }
        String apiKey = scale.get().getApiKey();
        redis.opsForValue().set(cacheKey, apiKey, properties.cacheTtl());
        return apiKey;
    }

    @Override
    public void evict(String externalId) {
        redis.delete(cacheKey(externalId));
    }

    private String cacheKey(String externalId) {
        return CACHE_PREFIX + externalId;
    }
}
