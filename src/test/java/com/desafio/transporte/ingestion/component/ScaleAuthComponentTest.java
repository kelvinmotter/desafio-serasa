package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.IngestionSecurityProperties;
import com.desafio.transporte.registration.scale.entity.Scale;
import com.desafio.transporte.registration.scale.repository.ScaleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Valida a autenticação de balança (feature extras): cache Redis (hit evita ida ao repositório),
 * cache miss consulta e popula, balança inexistente/soft-deleted nunca autoriza nem cacheia, e
 * {@code evict} remove a entrada do cache.
 */
@ExtendWith(MockitoExtension.class)
class ScaleAuthComponentTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private ScaleRepository scaleRepository;

    private ScaleAuthComponent component;

    private static final String EXTERNAL_ID = "hash-scale-001";
    private static final String CACHE_KEY = "scale:auth:" + EXTERNAL_ID;

    @BeforeEach
    void setUp() {
        IngestionSecurityProperties properties =
                new IngestionSecurityProperties(Duration.ofSeconds(60), Duration.ofSeconds(5));
        component = new ScaleAuthComponent(redis, scaleRepository, properties);
        // lenient: alguns testes (ex. apiKeyNulaOuVaziaNuncaAutoriza, evictRemoveAEntradaDoCache)
        // nunca chegam a chamar redis.opsForValue(), o que deixaria esse stub "não usado" sob
        // strict stubbing do Mockito.
        lenient().when(redis.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    void apiKeyNulaOuVaziaNuncaAutoriza() {
        assertThat(component.isAuthorized(EXTERNAL_ID, null)).isFalse();
        assertThat(component.isAuthorized(EXTERNAL_ID, "")).isFalse();
        assertThat(component.isAuthorized(EXTERNAL_ID, "   ")).isFalse();
    }

    @Test
    void cacheHitAutorizaSemConsultarRepositorio() {
        when(valueOperations.get(CACHE_KEY)).thenReturn("chave-vigente");

        boolean autorizado = component.isAuthorized(EXTERNAL_ID, "chave-vigente");

        assertThat(autorizado).isTrue();
        verify(scaleRepository, never()).findByExternalIdAndDeletedAtIsNull(any());
    }

    @Test
    void cacheHitComChaveErradaNaoAutoriza() {
        when(valueOperations.get(CACHE_KEY)).thenReturn("chave-vigente");

        assertThat(component.isAuthorized(EXTERNAL_ID, "chave-errada")).isFalse();
    }

    @Test
    void cacheMissConsultaRepositorioEPopulaCache() {
        Scale scale = new Scale();
        scale.setExternalId(EXTERNAL_ID);
        scale.setApiKey("chave-do-banco");
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(EXTERNAL_ID)).thenReturn(Optional.of(scale));

        boolean autorizado = component.isAuthorized(EXTERNAL_ID, "chave-do-banco");

        assertThat(autorizado).isTrue();
        verify(valueOperations).set(eq(CACHE_KEY), eq("chave-do-banco"), eq(Duration.ofSeconds(60)));
    }

    @Test
    void balancaInexistenteNaoAutorizaENaoCacheia() {
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(scaleRepository.findByExternalIdAndDeletedAtIsNull(EXTERNAL_ID)).thenReturn(Optional.empty());

        boolean autorizado = component.isAuthorized(EXTERNAL_ID, "qualquer-chave");

        assertThat(autorizado).isFalse();
        verify(valueOperations, never()).set(any(), any(), any(Duration.class));
    }

    @Test
    void evictRemoveAEntradaDoCache() {
        component.evict(EXTERNAL_ID);

        verify(redis).delete(CACHE_KEY);
    }
}
