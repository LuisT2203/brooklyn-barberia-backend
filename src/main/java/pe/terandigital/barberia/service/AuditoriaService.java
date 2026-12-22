package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.repository.AuditoriaRepository;
/**
 * Escribe registros de auditoría dentro de la transacción de la acción que los origina
 * ({@code Propagation.MANDATORY}). El JSON de datos se arma con un serializador mínimo para
 * mapas/listas/valores simples y nunca debe incluir contraseñas.
 */
@Service
public class AuditoriaService {

    private final AuditoriaRepository auditoriaRepository;
    private final EntityManager entityManager;
    private final Clock reloj;

    public AuditoriaService(AuditoriaRepository auditoriaRepository, EntityManager entityManager, Clock reloj) {
        this.auditoriaRepository = auditoriaRepository;
        this.entityManager = entityManager;
        this.reloj = reloj;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Auditoria registrar(
            Long negocioId,
            Long usuarioId,
            String accion,
            String entidad,
            Long entidadId,
            Map<String, Object> datos) {
        Negocio negocio = entityManager.getReference(Negocio.class, negocioId);
        Usuario usuario = usuarioId == null ? null : entityManager.getReference(Usuario.class, usuarioId);
        Instant ahora = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
        String json = datos == null ? null : serializar(datos);
        Auditoria auditoria = new Auditoria(negocio, usuario, accion, entidad, entidadId, json, ahora);
        return auditoriaRepository.save(auditoria);
    }

    /** Serializador JSON mínimo para los datos breves de auditoría (mapas, listas, strings, números, booleanos). */
    static String serializar(Object valor) {
        StringBuilder sb = new StringBuilder();
        escribir(sb, valor);
        return sb.toString();
    }

    private static void escribir(StringBuilder sb, Object valor) {
        if (valor == null) {
            sb.append("null");
        } else if (valor instanceof String texto) {
            escribirTexto(sb, texto);
        } else if (valor instanceof Number || valor instanceof Boolean) {
            sb.append(valor);
        } else if (valor instanceof Map<?, ?> mapa) {
            sb.append('{');
            boolean primero = true;
            for (Map.Entry<?, ?> entrada : mapa.entrySet()) {
                if (!primero) {
                    sb.append(',');
                }
                primero = false;
                escribirTexto(sb, String.valueOf(entrada.getKey()));
                sb.append(':');
                escribir(sb, entrada.getValue());
            }
            sb.append('}');
        } else if (valor instanceof Iterable<?> iterable) {
            sb.append('[');
            boolean primero = true;
            for (Object elemento : iterable) {
                if (!primero) {
                    sb.append(',');
                }
                primero = false;
                escribir(sb, elemento);
            }
            sb.append(']');
        } else {
            escribirTexto(sb, valor.toString());
        }
    }

    private static void escribirTexto(StringBuilder sb, String texto) {
        sb.append('"');
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }
}
