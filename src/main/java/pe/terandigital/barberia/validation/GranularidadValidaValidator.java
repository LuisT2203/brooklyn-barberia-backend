package pe.terandigital.barberia.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class GranularidadValidaValidator implements ConstraintValidator<GranularidadValida, Integer> {

    @Override
    public boolean isValid(Integer valor, ConstraintValidatorContext context) {
        // null lo reporta @NotNull; aquí solo validamos los valores presentes.
        return valor == null || valor == 15 || valor == 30 || valor == 60;
    }
}
