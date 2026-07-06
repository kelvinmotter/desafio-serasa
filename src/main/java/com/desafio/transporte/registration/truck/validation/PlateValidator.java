package com.desafio.transporte.registration.truck.validation;

import com.desafio.transporte.registration.truck.component.PlateNormalizer;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Aplica {@link ValidPlate} normalizando a entrada e checando o formato canônico.
 * Reusa {@link PlateNormalizer} (stateless) para manter a regra de placa em um único lugar.
 */
public class PlateValidator implements ConstraintValidator<ValidPlate, String> {

    private final PlateNormalizer normalizer = new PlateNormalizer();

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // Nota: aqui null/branco é VÁLIDO (deixa @NotBlank reportar o obrigatório, sem duplicar
        // mensagem). Difere de PlateNormalizer.isValid(null)==false, que é usado após normalização.
        if (value == null || value.isBlank()) {
            return true;
        }
        return normalizer.isValid(normalizer.normalize(value));
    }
}
