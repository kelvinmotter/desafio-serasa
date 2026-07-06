package com.desafio.transporte.ingestion.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.desafio.transporte.common.exception.UnauthorizedException;
import com.desafio.transporte.ingestion.component.StabilizationComponent;
import com.desafio.transporte.ingestion.component.ScaleAuthComponent;
import com.desafio.transporte.ingestion.component.WeighingBufferComponent;
import com.desafio.transporte.ingestion.config.IngestionSecurityProperties;
import com.desafio.transporte.ingestion.record.IngestionRequest;
import com.desafio.transporte.registration.truck.component.PlateNormalizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Valida a orquestração da ingestão: autentica a balança, deduplica por Idempotency-Key quando
 * presente, normaliza a placa, anexa ao buffer e dispara a estabilização no executor. Usa um
 * executor síncrono para determinismo. Cobre o requisito central de que uma falha na estabilização
 * (após o 202) NÃO propaga e é logada em ERROR com scale+plate.
 */
@ExtendWith(MockitoExtension.class)
class IngestionServiceTest {

    @Mock
    private WeighingBufferComponent buffer;
    @Mock
    private StabilizationComponent stabilization;
    @Mock
    private PlateNormalizer plateNormalizer;
    @Mock
    private ScaleAuthComponent scaleAuth;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOperations;

    // executor síncrono: roda a tarefa na própria thread, tornando o teste determinístico
    private final Executor syncExecutor = Runnable::run;

    private IngestionService service;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger serviceLogger;

    private static final List<BigDecimal> JANELA = List.of(new BigDecimal("25.48"), new BigDecimal("25.49"));
    private static final String API_KEY = "chave-valida";

    @BeforeEach
    void setUp() {
        IngestionSecurityProperties properties = new IngestionSecurityProperties(Duration.ofSeconds(60), Duration.ofSeconds(5));
        service = new IngestionService(buffer, stabilization, plateNormalizer, syncExecutor, scaleAuth, redis, properties);
        serviceLogger = (Logger) LoggerFactory.getLogger(IngestionService.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        serviceLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        serviceLogger.detachAppender(logAppender);
    }

    private IngestionRequest request() {
        return new IngestionRequest("hash-scale-001", "abc1d23", new BigDecimal("25.480"));
    }

    private void autenticado() {
        when(scaleAuth.isAuthorized("hash-scale-001", API_KEY)).thenReturn(true);
    }

    @Test
    void normalizaPlacaAnexaNoBufferEDisparaEstabilizacao() {
        autenticado();
        when(plateNormalizer.normalize("abc1d23")).thenReturn("ABC1D23");
        when(buffer.append("hash-scale-001", "ABC1D23", new BigDecimal("25.480"))).thenReturn(JANELA);

        service.receive(request(), API_KEY, null);

        verify(buffer).append("hash-scale-001", "ABC1D23", new BigDecimal("25.480"));
        verify(stabilization).evaluate("hash-scale-001", "ABC1D23", JANELA);
    }

    @Test
    void falhaNaEstabilizacaoNaoPropagaEEhLogadaEmError() {
        autenticado();
        when(plateNormalizer.normalize("abc1d23")).thenReturn("ABC1D23");
        when(buffer.append(eq("hash-scale-001"), eq("ABC1D23"), any())).thenReturn(JANELA);
        doThrow(new RuntimeException("boom")).when(stabilization).evaluate(any(), any(), any());

        // o 202 já foi devolvido: a falha não pode propagar para fora do executor
        assertThatCode(() -> service.receive(request(), API_KEY, null)).doesNotThrowAnyException();

        verify(stabilization).evaluate("hash-scale-001", "ABC1D23", JANELA);
        assertThat(logAppender.list)
                .anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                    assertThat(event.getFormattedMessage())
                            .contains("hash-scale-001")
                            .contains("ABC1D23");
                });
    }

    @Test
    void chaveAusenteLancaUnauthorizedENaoTocaOBuffer() {
        when(scaleAuth.isAuthorized("hash-scale-001", null)).thenReturn(false);

        assertThatThrownBy(() -> service.receive(request(), null, null))
                .isInstanceOf(UnauthorizedException.class);

        verifyNoInteractions(buffer, stabilization);
    }

    @Test
    void chaveInvalidaLancaUnauthorizedENaoTocaOBuffer() {
        when(scaleAuth.isAuthorized("hash-scale-001", "chave-errada")).thenReturn(false);

        assertThatThrownBy(() -> service.receive(request(), "chave-errada", null))
                .isInstanceOf(UnauthorizedException.class);

        verifyNoInteractions(buffer, stabilization);
    }

    @Test
    void primeiraChamadaComIdempotencyKeyProcessaNormalmente() {
        autenticado();
        when(plateNormalizer.normalize("abc1d23")).thenReturn("ABC1D23");
        when(buffer.append("hash-scale-001", "ABC1D23", new BigDecimal("25.480"))).thenReturn(JANELA);
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(eq("idem:retry-1"), anyString(), any(Duration.class))).thenReturn(true);

        service.receive(request(), API_KEY, "retry-1");

        verify(buffer).append("hash-scale-001", "ABC1D23", new BigDecimal("25.480"));
    }

    @Test
    void segundaChamadaComMesmaIdempotencyKeyEhNoOpNaoAnexaNoBuffer() {
        autenticado();
        when(redis.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(eq("idem:retry-1"), anyString(), any(Duration.class))).thenReturn(false);

        service.receive(request(), API_KEY, "retry-1");

        verify(buffer, never()).append(any(), any(), any());
        verifyNoInteractions(stabilization);
    }

    @Test
    void semIdempotencyKeyLeiturasRepetidasComMesmoPesoSaoTodasProcessadas() {
        autenticado();
        when(plateNormalizer.normalize("abc1d23")).thenReturn("ABC1D23");
        when(buffer.append("hash-scale-001", "ABC1D23", new BigDecimal("25.480"))).thenReturn(JANELA);

        service.receive(request(), API_KEY, null);
        service.receive(request(), API_KEY, null);

        verify(buffer, org.mockito.Mockito.times(2)).append("hash-scale-001", "ABC1D23", new BigDecimal("25.480"));
        verifyNoInteractions(redis);
    }
}
