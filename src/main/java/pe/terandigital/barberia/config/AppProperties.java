package pe.terandigital.barberia.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propiedades propias de la aplicación (prefijo {@code app}).
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(boolean seedDemo, Auth auth) {

    public record Auth(int maxIntentos, Duration ventanaIntentos, Duration duracionBloqueo) {
    }
}
