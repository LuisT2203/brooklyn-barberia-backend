package pe.terandigital.barberia.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;

import pe.terandigital.barberia.dto.TarjetaCredenciales;
/**
 * Genera pares token/código únicos para la tarjeta de un cliente. El token es único global y
 * el código corto es único por negocio; si hay colisión se reintenta. Todas las vías de alta
 * de clientes usan este servicio (panel, reserva pública, "Quiero mi tarjeta", seed y backfill).
 */
@Service
public class TarjetaCredencialService {

    private static final int MAX_INTENTOS = 25;

    public record Credenciales(String token, String codigo) {
    }

    private final ClienteRepository clienteRepository;

    public TarjetaCredencialService(ClienteRepository clienteRepository) {
        this.clienteRepository = clienteRepository;
    }

    @Transactional(readOnly = true)
    public Credenciales generarPara(Long negocioId) {
        for (int intento = 0; intento < MAX_INTENTOS; intento++) {
            String token = TarjetaCredenciales.generarToken();
            if (clienteRepository.existsByTarjetaToken(token)) {
                continue;
            }
            String codigo = TarjetaCredenciales.generarCodigo();
            if (clienteRepository.existsByNegocioIdAndTarjetaCodigo(negocioId, codigo)) {
                continue;
            }
            return new Credenciales(token, codigo);
        }
        throw new IllegalStateException("No se pudieron generar credenciales de tarjeta únicas");
    }

    /** Asigna credenciales nuevas al cliente (antes de guardarlo). */
    public void asignar(Cliente cliente) {
        Credenciales credenciales = generarPara(cliente.getNegocio().getId());
        cliente.setCredencialesTarjeta(credenciales.token(), credenciales.codigo());
    }
}
