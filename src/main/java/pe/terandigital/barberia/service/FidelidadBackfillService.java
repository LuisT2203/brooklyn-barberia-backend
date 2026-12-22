package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;

import pe.terandigital.barberia.dto.TarjetaCredenciales;
import pe.terandigital.barberia.model.TarjetaFidelidad;
/**
 * Backfill idempotente de fidelidad (se ejecuta al iniciar la aplicación y también lo invoca
 * el seed demo):
 * <ul>
 *   <li>Crea la configuración por defecto de tarjeta_fidelidad para todo negocio que no la tenga.</li>
 *   <li>Completa tarjeta_token (43 chars) y tarjeta_codigo (6 chars, único por negocio) de los
 *       clientes existentes que aún no los tengan, sin tocar los que ya son válidos.</li>
 *   <li>Inserta un SELLO_CITA (+1, usuario NULL = sistema/migración) por cada cita COMPLETADA
 *       que todavía no tenga sello, usando completado_en / actualizado_en / creado_en.</li>
 * </ul>
 * Es seguro ejecutarlo varias veces: las inserciones usan restricciones únicas y NOT EXISTS.
 */
@Service
public class FidelidadBackfillService {

    public record Resultado(int configuracionesCreadas, int tarjetasCompletadas, int sellosHistoricosCreados) {
        public int total() {
            return configuracionesCreadas + tarjetasCompletadas + sellosHistoricosCreados;
        }
    }

    private static final int MAX_INTENTOS = 25;

    private final JdbcTemplate jdbcTemplate;
    private final ClienteRepository clienteRepository;
    private final Clock reloj;

    public FidelidadBackfillService(JdbcTemplate jdbcTemplate, ClienteRepository clienteRepository, Clock reloj) {
        this.jdbcTemplate = jdbcTemplate;
        this.clienteRepository = clienteRepository;
        this.reloj = reloj;
    }

    @Transactional
    public Resultado ejecutarBackfill() {
        int configuraciones = asegurarConfiguraciones();
        int tarjetas = asegurarCredenciales();
        int sellos = asegurarSellosHistoricos();
        return new Resultado(configuraciones, tarjetas, sellos);
    }

    private int asegurarConfiguraciones() {
        Instant ahora = ahora();
        LocalDateTime ahoraUtc = LocalDateTime.ofInstant(ahora, ZoneOffset.UTC);
        return jdbcTemplate.update(
                """
                INSERT INTO tarjeta_fidelidad
                    (negocio_id, nombre, sellos_requeridos, premio, activa, creado_en, actualizado_en)
                SELECT n.id, ?, ?, ?, TRUE, ?, ?
                FROM negocio n
                LEFT JOIN tarjeta_fidelidad tf ON tf.negocio_id = n.id
                WHERE tf.id IS NULL
                """,
                TarjetaFidelidad.NOMBRE_POR_DEFECTO,
                TarjetaFidelidad.SELLOS_POR_DEFECTO,
                TarjetaFidelidad.PREMIO_POR_DEFECTO,
                ahoraUtc,
                ahoraUtc);
    }

    private int asegurarCredenciales() {
        int completadas = 0;
        Instant ahora = ahora();
        for (Cliente cliente : clienteRepository.buscarSinCredencialesTarjeta()) {
            Long negocioId = cliente.getNegocio().getId();
            String token = cliente.getTarjetaToken();
            String codigo = cliente.getTarjetaCodigo();
            if (token == null || token.isBlank()) {
                token = generarTokenUnico();
            }
            if (codigo == null || codigo.isBlank()) {
                codigo = generarCodigoUnico(negocioId);
            }
            cliente.setCredencialesTarjeta(token, codigo, ahora);
            clienteRepository.saveAndFlush(cliente);
            completadas++;
        }
        return completadas;
    }

    private String generarTokenUnico() {
        for (int intento = 0; intento < MAX_INTENTOS; intento++) {
            String token = TarjetaCredenciales.generarToken();
            if (!clienteRepository.existsByTarjetaToken(token)) {
                return token;
            }
        }
        throw new IllegalStateException("No se pudo generar un tarjeta_token único para el backfill");
    }

    private String generarCodigoUnico(Long negocioId) {
        for (int intento = 0; intento < MAX_INTENTOS; intento++) {
            String codigo = TarjetaCredenciales.generarCodigo();
            if (!clienteRepository.existsByNegocioIdAndTarjetaCodigo(negocioId, codigo)) {
                return codigo;
            }
        }
        throw new IllegalStateException("No se pudo generar un tarjeta_codigo único para el backfill");
    }

    private int asegurarSellosHistoricos() {
        return jdbcTemplate.update(
                """
                INSERT INTO evento_sello
                    (negocio_id, cliente_id, cita_id, tipo, delta, motivo, servicio_id, barbero_id,
                     usuario_id, clave_idempotencia, creado_en)
                SELECT c.negocio_id, c.cliente_id, c.id, 'SELLO_CITA', 1, NULL,
                       c.servicio_id, c.barbero_id, NULL, NULL,
                       COALESCE(c.completado_en, c.actualizado_en, c.creado_en)
                FROM cita c
                LEFT JOIN evento_sello e ON e.cita_id = c.id
                WHERE c.estado = 'COMPLETADA' AND e.id IS NULL
                """);
    }

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
