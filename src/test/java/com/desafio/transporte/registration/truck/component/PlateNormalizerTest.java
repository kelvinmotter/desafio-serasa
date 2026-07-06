package com.desafio.transporte.registration.truck.component;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Testa a normalização e validação de placa isoladamente (Mercosul + antigo, inválidos, normalização). */
class PlateNormalizerTest {

    private final PlateNormalizer normalizer = new PlateNormalizer();

    @Test
    void normalizaRemovendoSeparadoresEMaiusculizando() {
        assertThat(normalizer.normalize("abc-1d23")).isEqualTo("ABC1D23");
        assertThat(normalizer.normalize(" abc 1234 ")).isEqualTo("ABC1234");
        assertThat(normalizer.normalize("aBc1234")).isEqualTo("ABC1234");
    }

    @Test
    void normalizeDeNuloRetornaNulo() {
        assertThat(normalizer.normalize(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ABC1234", "ABC1D23"})
    void aceitaFormatosAntigoEMercosul(String plate) {
        assertThat(normalizer.isValid(plate)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "AB1234",     // curta demais
            "ABC12345",   // longa demais
            "1BC1234",    // começa com dígito
            "ABCD234",    // 4ª posição não é dígito
            "ABC12A4",    // 6ª posição é letra (deve ser dígito)
            "AAA0AA0",    // Mercosul com letra indevida na 6ª posição
            "AAAAAAA"      // sem dígitos
    })
    void rejeitaFormatosInvalidos(String plate) {
        assertThat(normalizer.isValid(plate)).isFalse();
    }

    @Test
    void isValidDeNuloEhFalso() {
        assertThat(normalizer.isValid(null)).isFalse();
    }

    @Test
    void normalizaEntaoValida() {
        assertThat(normalizer.isValid(normalizer.normalize("abc-1d23"))).isTrue();
        assertThat(normalizer.isValid(normalizer.normalize("xyz1234"))).isTrue();
    }
}
