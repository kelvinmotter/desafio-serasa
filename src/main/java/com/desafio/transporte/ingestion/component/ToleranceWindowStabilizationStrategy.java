package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.StabilizationProperties;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * Opção A (default): a janela é considerada estável quando reúne pelo menos {@code window} leituras
 * e a amplitude das últimas N ({@code max − min}) está dentro da tolerância {@code tolerance} (ε).
 * O peso estabilizado é a <b>mediana</b> da janela — uma leitura representativa e robusta a um
 * outlier isolado. Critério explícito e configurável via {@link StabilizationProperties}.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ToleranceWindowStabilizationStrategy implements StabilizationStrategy {

    StabilizationProperties properties;

    @Override
    public Optional<BigDecimal> evaluate(List<BigDecimal> janela) {
        int n = properties.window();
        if (janela == null || janela.size() < n) {
            return Optional.empty();
        }
        // considera apenas as últimas N leituras (o buffer já capa em N, mas isto é defensivo)
        List<BigDecimal> ultimas = janela.subList(janela.size() - n, janela.size());

        BigDecimal min = ultimas.stream().min(BigDecimal::compareTo).orElseThrow();
        BigDecimal max = ultimas.stream().max(BigDecimal::compareTo).orElseThrow();
        if (max.subtract(min).compareTo(properties.tolerance()) > 0) {
            return Optional.empty(); // ainda oscilando além da tolerância
        }
        return Optional.of(median(ultimas));
    }

    /** Mediana da janela: valor central (N ímpar) ou média dos dois centrais (N par), escala 3 (toneladas). */
    private BigDecimal median(List<BigDecimal> valores) {
        List<BigDecimal> ordenados = valores.stream().sorted().toList();
        int n = ordenados.size();
        int meio = n / 2;
        if (n % 2 == 1) {
            // normaliza a escala do valor persistido (3 casas = toneladas), independente do input do ESP32
            return ordenados.get(meio).setScale(3, RoundingMode.HALF_UP);
        }
        return ordenados.get(meio - 1).add(ordenados.get(meio))
                .divide(BigDecimal.valueOf(2), 3, RoundingMode.HALF_UP);
    }
}
