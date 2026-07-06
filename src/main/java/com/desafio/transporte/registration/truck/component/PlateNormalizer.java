package com.desafio.transporte.registration.truck.component;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normaliza e valida placas de caminhão. Aceita os dois formatos brasileiros:
 * Mercosul ({@code AAA0A00}) e antigo ({@code AAA0000}). A normalização remove separadores
 * e espaços e coloca em maiúsculas, de modo que a unicidade e a persistência usem sempre a
 * forma canônica de 7 caracteres.
 */
@Component
public class PlateNormalizer {

    // AAA + dígito + (dígito|letra) + 2 dígitos → cobre antigo (AAA0000) e Mercosul (AAA0A00)
    private static final Pattern CANONICAL = Pattern.compile("[A-Z]{3}[0-9][0-9A-Z][0-9]{2}");

    /** Remove tudo que não é letra/dígito e coloca em maiúsculas. Retorna null para entrada nula. */
    public String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        return raw.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    /** Verdadeiro se a placa (já normalizada) está em um dos formatos aceitos. */
    public boolean isValid(String normalized) {
        return normalized != null && CANONICAL.matcher(normalized).matches();
    }
}
