package com.desafio.transporte.pricing.component;

import com.desafio.transporte.pricing.config.MarginProperties;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Calcula a margem de lucro por escassez e o preço de venda — lógica <b>pura</b> (sem I/O),
 * reutilizada pela cotação on-demand e pelo snapshot congelado na finalização. A margem interpola
 * <b>linearmente</b> entre o limiar de escassez (→ máximo) e o de abundância (→ mínimo), presa
 * (clamp) em {@code [minPercent, maxPercent]}: monotonicamente decrescente com a quantidade, contínua.
 *
 * <p>Estoque {@code 0} (ou qualquer {@code q ≤ scarceThreshold}) recai no clamp superior — máxima
 * escassez → margem máxima —, sem ramo especial.
 */
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class MarginCalculatorComponent {

    private static final BigDecimal CEM = new BigDecimal("100");
    /** Escala de trabalho para as divisões intermediárias (antes do arredondamento final). */
    private static final int ESCALA_CALCULO = 10;

    MarginProperties properties;

    /**
     * Margem aplicável (em %, ex.: {@code 12.34}) para uma quantidade disponível do grão na filial.
     * Presa em {@code [minPercent, maxPercent]}; decrescente com a quantidade.
     *
     * @param quantidade estoque disponível (toneladas); {@code ≤ escasso} satura no máximo,
     *                   {@code ≥ abundante} satura no mínimo
     */
    public BigDecimal marginPercentage(BigDecimal quantidade) {
        Objects.requireNonNull(quantidade, "quantidade");
        BigDecimal escasso = properties.scarceThreshold();
        BigDecimal abundante = properties.abundantThreshold();
        BigDecimal min = properties.minPercent();
        BigDecimal max = properties.maxPercent();

        if (quantidade.compareTo(escasso) <= 0) {
            return max.setScale(2, RoundingMode.HALF_UP);   // clamp superior (grão escasso)
        }
        if (quantidade.compareTo(abundante) >= 0) {
            return min.setScale(2, RoundingMode.HALF_UP);   // clamp inferior (grão farto)
        }
        // Interpolação linear no trecho intermediário: max − (max − min) · (q − escasso)/(abundante − escasso).
        // (abundante − escasso) > 0 é garantido pela validação de MarginProperties.
        BigDecimal fracao = quantidade.subtract(escasso)
                .divide(abundante.subtract(escasso), ESCALA_CALCULO, RoundingMode.HALF_UP);
        BigDecimal margem = max.subtract(max.subtract(min).multiply(fracao));
        return margem.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Preço de venda por tonelada = preço de compra × (1 + margem%). Calculado como
     * {@code compra × (100 + margem) / 100} — uma única divisão/arredondamento final (HALF_UP, escala 2),
     * evitando dupla passagem de rounding. {@code purchasePricePerTon = 0 ⇒ 0} (consequência do cadastro).
     */
    public BigDecimal sellingPrice(BigDecimal purchasePricePerTon, BigDecimal marginPercentage) {
        Objects.requireNonNull(purchasePricePerTon, "purchasePricePerTon");
        Objects.requireNonNull(marginPercentage, "marginPercentage");
        return purchasePricePerTon.multiply(CEM.add(marginPercentage))
                .divide(CEM, 2, RoundingMode.HALF_UP);
    }
}
