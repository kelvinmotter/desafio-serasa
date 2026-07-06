package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.StabilizationProperties;
import com.desafio.transporte.ingestion.service.WeighingFinalizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Valida a orquestração da estabilização: dispara finalização uma única vez e respeita o marcador atômico. */
@ExtendWith(MockitoExtension.class)
class StabilizationComponentTest {

    @Mock
    private StabilizationStrategy strategy;
    @Mock
    private WeighingBufferComponent buffer;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private WeighingFinalizer finalizer;

    private static final String SCALE = "hash-scale-001";
    private static final String PLATE = "ABC1D23";
    private static final List<BigDecimal> JANELA = List.of(new BigDecimal("20.00"), new BigDecimal("20.01"));
    // TTL do buffer (2s) e lockTtl (1s) DISTINTOS de propósito: o teste assegura que o marcador usa o lockTtl.
    private static final Duration BUFFER_TTL = Duration.ofSeconds(2);
    private static final Duration LOCK_TTL = Duration.ofSeconds(1);

    private StabilizationComponent component() {
        StabilizationProperties props =
                new StabilizationProperties(2, new BigDecimal("0.05"), BUFFER_TTL, LOCK_TTL);
        return new StabilizationComponent(strategy, buffer, redis, props, finalizer);
    }

    @Test
    void estabilizaAdquireLockComLockTtlEFinalizaUmaVez() {
        when(strategy.evaluate(JANELA)).thenReturn(Optional.of(new BigDecimal("20.005")));
        when(redis.opsForValue()).thenReturn(valueOps);
        // o marcador precisa ser criado com o lockTtl (1s), NÃO com o TTL do buffer (2s)
        when(valueOps.setIfAbsent(anyString(), eq("1"), eq(LOCK_TTL))).thenReturn(true);

        component().evaluate(SCALE, PLATE, JANELA);

        // ordem é o invariante da persistência única: adquire o lock ANTES de finalizar,
        // e só limpa o buffer DEPOIS de finalizar (não limpa pesagem que falhou)
        InOrder ordem = inOrder(valueOps, finalizer, buffer);
        ordem.verify(valueOps).setIfAbsent(anyString(), eq("1"), eq(LOCK_TTL));
        ordem.verify(finalizer).finalize(SCALE, PLATE, new BigDecimal("20.005"));
        ordem.verify(buffer).clear(SCALE, PLATE);
    }

    @Test
    void janelaInstavelNaoFinalizaNemTocaRedis() {
        when(strategy.evaluate(JANELA)).thenReturn(Optional.empty());

        component().evaluate(SCALE, PLATE, JANELA);

        verify(finalizer, never()).finalize(anyString(), anyString(), any());
        verify(redis, never()).opsForValue();
        verify(buffer, never()).clear(anyString(), anyString());
    }

    @Test
    void quandoLockJaConsumidoNaoFinalizaSegundaVez() {
        when(strategy.evaluate(JANELA)).thenReturn(Optional.of(new BigDecimal("20.005")));
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), eq(LOCK_TTL))).thenReturn(false);

        component().evaluate(SCALE, PLATE, JANELA);

        verify(finalizer, never()).finalize(anyString(), anyString(), any());
        verify(buffer, never()).clear(anyString(), anyString());
    }
}
