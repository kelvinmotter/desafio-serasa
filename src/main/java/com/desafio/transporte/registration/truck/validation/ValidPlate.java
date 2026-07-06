package com.desafio.transporte.registration.truck.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Valida que a String é uma placa aceita (Mercosul ou antiga) após normalização.
 * Entrada nula/branca é ignorada (deixe {@code @NotBlank} tratar), evitando mensagem duplicada.
 */
@Documented
@Constraint(validatedBy = PlateValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPlate {

    String message() default "placa inválida: use o formato Mercosul (AAA0A00) ou antigo (AAA0000)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
