package com.desafio.transporte.pricing.component;

import com.desafio.transporte.pricing.config.MarginProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Teste unitário puro (sem Spring) da curva de margem: clamps superior/inferior, estoque zero,
 * ponto médio, monotonicidade, bordas exatas dos limiares e arredondamento do preço de venda.
 * Config de referência: escasso=50, abundante=500, min=5%, max=20%.
 */
class MarginCalculatorComponentTest {

    private final MarginCalculatorComponent calc = new MarginCalculatorComponent(
            new MarginProperties(new BigDecimal("50"), new BigDecimal("500"),
                    new BigDecimal("5"), new BigDecimal("20")));

    @Test
    void estoqueZeroSaturaNaMargemMaxima() {
        assertThat(calc.marginPercentage(BigDecimal.ZERO)).isEqualByComparingTo("20");
    }

    @Test
    void abaixoDoLimiarDeEscassezSaturaNoMaximo() {
        assertThat(calc.marginPercentage(new BigDecimal("30"))).isEqualByComparingTo("20");
    }

    @Test
    void bordaExataDoLimiarDeEscassezDaMaximo() {
        assertThat(calc.marginPercentage(new BigDecimal("50"))).isEqualByComparingTo("20");
    }

    @Test
    void bordaExataDoLimiarDeAbundanciaDaMinimo() {
        assertThat(calc.marginPercentage(new BigDecimal("500"))).isEqualByComparingTo("5");
    }

    @Test
    void acimaDoLimiarDeAbundanciaSaturaNoMinimo() {
        assertThat(calc.marginPercentage(new BigDecimal("800"))).isEqualByComparingTo("5");
    }

    @Test
    void pontoMedioInterpolaLinearmente() {
        // q=275 (meio de 50..500): 20 − (20−5)·(275−50)/(500−50) = 20 − 15·0,5 = 12,5
        assertThat(calc.marginPercentage(new BigDecimal("275"))).isEqualByComparingTo("12.50");
    }

    @Test
    void margemNaoExataEhArredondadaParaDuasCasasHalfUp() {
        // q=51: 20 − (20−5)·(51−50)/450 = 20 − 15/450 = 20 − 0,0333… = 19,9666… → 19,97
        assertThat(calc.marginPercentage(new BigDecimal("51"))).isEqualByComparingTo("19.97");
    }

    @Test
    void quantidadeNegativaTratadaComoEscassezMaxima() {
        // estoque não é negativo na prática; se vier, cai no clamp superior (q ≤ escasso) → máximo
        assertThat(calc.marginPercentage(new BigDecimal("-10"))).isEqualByComparingTo("20");
    }

    @Test
    void margemEhMonotonicamenteDecrescenteComOEstoque() {
        BigDecimal menosEstoque = calc.marginPercentage(new BigDecimal("100"));
        BigDecimal maisEstoque = calc.marginPercentage(new BigDecimal("300"));
        assertThat(menosEstoque).isGreaterThanOrEqualTo(maisEstoque);
    }

    @Test
    void margemSempreDentroDoIntervaloConfigurado() {
        for (String q : new String[]{"0", "49.999", "50", "123.45", "275", "499.999", "500", "10000"}) {
            BigDecimal m = calc.marginPercentage(new BigDecimal(q));
            assertThat(m).isBetween(new BigDecimal("5"), new BigDecimal("20"));
        }
    }

    @Test
    void sellingPriceAplicaMargemSobreOPrecoDeCompra() {
        // 1000 × (1 + 12,5%) = 1125,00
        assertThat(calc.sellingPrice(new BigDecimal("1000.00"), new BigDecimal("12.50")))
                .isEqualByComparingTo("1125.00");
    }

    @Test
    void sellingPriceArredondaParaDuasCasasHalfUp() {
        // 1000 × (1 + 12,34%) = 1123,40
        assertThat(calc.sellingPrice(new BigDecimal("1000.00"), new BigDecimal("12.34")))
                .isEqualByComparingTo("1123.40");
    }

    @Test
    void sellingPriceZeroQuandoPrecoDeCompraZero() {
        assertThat(calc.sellingPrice(BigDecimal.ZERO, new BigDecimal("20")))
                .isEqualByComparingTo("0.00");
    }

    @Test
    void quantidadeNulaRejeitada() {
        assertThatThrownBy(() -> calc.marginPercentage(null))
                .isInstanceOf(NullPointerException.class);
    }
}
