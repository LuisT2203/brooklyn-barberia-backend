package pe.terandigital.barberia.validation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * La granularidad de la agenda solo admite 15, 30 o 60 minutos (inicios alineados a múltiplos
 * de ese valor desde las 00:00).
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = GranularidadValidaValidator.class)
public @interface GranularidadValida {

    String message() default "La granularidad debe ser 15, 30 o 60 minutos";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
