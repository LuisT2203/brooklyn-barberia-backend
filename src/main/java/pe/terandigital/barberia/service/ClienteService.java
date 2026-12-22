package pe.terandigital.barberia.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.model.Cita;
import pe.terandigital.barberia.dto.CitaDto;
import pe.terandigital.barberia.repository.CitaRepository;
import pe.terandigital.barberia.exception.ConflictoException;
import pe.terandigital.barberia.exception.RecursoNoEncontradoException;
import pe.terandigital.barberia.exception.SolicitudInvalidaException;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Usuario;

import pe.terandigital.barberia.dto.ClienteDetalleResponse;
import pe.terandigital.barberia.dto.ClienteEditarRequest;
import pe.terandigital.barberia.dto.ClienteRequest;
import pe.terandigital.barberia.dto.ClienteResponse;
import pe.terandigital.barberia.model.Cliente;
import pe.terandigital.barberia.repository.ClienteRepository;
import pe.terandigital.barberia.validation.TelefonoPeru;
/**
 * Gestión de clientes del negocio autenticado: alta con teléfono normalizado (RN-01), búsqueda por
 * nombre o teléfono, ficha con historial, edición de nombre/notas y bloqueo/desbloqueo. Todas las
 * acciones sensibles se auditan en la misma transacción. El negocio sale siempre de la sesión.
 */
@Service
public class ClienteService {

    public static final int LIMITE_LISTADO = 100;

    private final ClienteRepository clienteRepository;
    private final CitaRepository citaRepository;
    private final AuditoriaService auditoriaService;
    private final UsuarioActualService usuarioActual;
    private final TarjetaCredencialService tarjetaCredencialService;
    private final SelloService selloService;
    private final Clock reloj;

    public ClienteService(
            ClienteRepository clienteRepository,
            CitaRepository citaRepository,
            AuditoriaService auditoriaService,
            UsuarioActualService usuarioActual,
            TarjetaCredencialService tarjetaCredencialService,
            SelloService selloService,
            Clock reloj) {
        this.clienteRepository = clienteRepository;
        this.citaRepository = citaRepository;
        this.auditoriaService = auditoriaService;
        this.usuarioActual = usuarioActual;
        this.tarjetaCredencialService = tarjetaCredencialService;
        this.selloService = selloService;
        this.reloj = reloj;
    }

    @Transactional
    public ClienteResponse crear(UsuarioPrincipal principal, ClienteRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        Long negocioId = negocio.getId();
        String nombre = normalizarNombre(solicitud.nombre());
        String telefono = TelefonoPeru.normalizar(solicitud.telefono());

        if (clienteRepository.existsByNegocioIdAndTelefonoE164(negocioId, telefono)) {
            throw new ConflictoException("Ya existe un cliente con ese teléfono en este negocio");
        }

        Cliente cliente = new Cliente(negocio, telefono, nombre, null);
        if (Boolean.TRUE.equals(solicitud.aceptaDatos())) {
            cliente.setAceptaDatosEn(ahora());
        }
        // Toda alta de cliente recibe su par token/código de tarjeta (nunca derivados del teléfono/ID).
        tarjetaCredencialService.asignar(cliente);
        try {
            cliente = clienteRepository.saveAndFlush(cliente);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictoException("Ya existe un cliente con ese teléfono en este negocio");
        }

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("clienteId", cliente.getId());
        datos.put("telefono", telefono);
        auditoriaService.registrar(negocioId, usuario.getId(), "cliente.crear", "cliente", cliente.getId(), datos);

        return ClienteResponse.desde(cliente, 0L, zona(negocio));
    }

    @Transactional(readOnly = true)
    public List<ClienteResponse> listar(UsuarioPrincipal principal, String buscar) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        ZoneId zona = zona(usuario.getNegocio());
        Pageable limite = PageRequest.of(0, LIMITE_LISTADO);
        List<Cliente> clientes;
        if (buscar == null || buscar.isBlank()) {
            clientes = clienteRepository.findByNegocioIdOrderByNombreAscIdAsc(negocioId, limite);
        } else {
            String consulta = buscar.trim();
            String patron = "%" + escaparLike(consulta.toLowerCase(Locale.ROOT)) + "%";
            String digitos = consulta.replaceAll("\\D", "");
            String baseTelefono = digitos.isEmpty() ? consulta.toLowerCase(Locale.ROOT) : digitos;
            String patronTelefono = "%" + escaparLike(baseTelefono) + "%";
            clientes = clienteRepository.buscar(negocioId, patron, patronTelefono, limite);
        }
        Map<Long, Long> conteos = contarCitasPorCliente(clientes);
        List<ClienteResponse> respuesta = new ArrayList<>(clientes.size());
        for (Cliente cliente : clientes) {
            respuesta.add(ClienteResponse.desde(cliente, conteos.getOrDefault(cliente.getId(), 0L), zona));
        }
        return respuesta;
    }

    @Transactional(readOnly = true)
    public ClienteDetalleResponse detalle(UsuarioPrincipal principal, Long id) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        Cliente cliente = cargarCliente(negocioId, id);
        ZoneId zona = zona(usuario.getNegocio());
        List<Cita> citas = citaRepository.findByClienteIdOrderByInicioDescIdDesc(id);
        List<CitaDto> citasDto = citas.stream()
                .map(cita -> CitaDto.desde(cita, zona, true))
                .toList();
        SelloService.ResumenTarjeta resumen = selloService.resumenTarjeta(negocioId, id);
        return new ClienteDetalleResponse(
                cliente.getId(),
                cliente.getNombre(),
                cliente.getTelefonoE164(),
                cliente.getNotas(),
                cliente.estaBloqueado(),
                ClienteResponse.aLocal(cliente.getBloqueadoEn(), zona),
                cliente.getNoShowTotal() == null ? 0 : cliente.getNoShowTotal(),
                ClienteResponse.aLocal(cliente.getUltimoNoShowEn(), zona),
                citasDto.size(),
                ClienteResponse.aLocal(cliente.getCreadoEn(), zona),
                ClienteResponse.aLocal(cliente.getActualizadoEn(), zona),
                citasDto,
                cliente.getTarjetaToken(),
                cliente.getTarjetaCodigo(),
                resumen.tarjetaNombre(),
                resumen.premio(),
                resumen.sellosActuales(),
                resumen.sellosRequeridos(),
                resumen.premioListo(),
                resumen.programaActivo());
    }

    @Transactional
    public ClienteResponse actualizar(UsuarioPrincipal principal, Long id, ClienteEditarRequest solicitud) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        Cliente cliente = cargarCliente(negocioId, id);
        String nombre = normalizarNombre(solicitud.nombre());
        String notas = normalizarNotas(solicitud.notas());

        cliente.setNombre(nombre);
        cliente.setNotas(notas);
        cliente.setActualizadoEn(ahora());
        Cliente guardado = clienteRepository.saveAndFlush(cliente);

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("clienteId", id);
        datos.put("campos", List.of("nombre", "notas"));
        auditoriaService.registrar(negocioId, usuario.getId(), "cliente.editar", "cliente", id, datos);

        ZoneId zona = zona(usuario.getNegocio());
        return ClienteResponse.desde(guardado, citaRepository.countByClienteId(id), zona);
    }

    /** Bloquea al cliente (idempotente). Un cliente bloqueado no se puede usar en citas nuevas. */
    @Transactional
    public ClienteResponse bloquear(UsuarioPrincipal principal, Long id) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        Cliente cliente = cargarCliente(negocioId, id);
        if (!cliente.estaBloqueado()) {
            cliente.bloquear(ahora());
            clienteRepository.saveAndFlush(cliente);
            Map<String, Object> datos = new LinkedHashMap<>();
            datos.put("clienteId", id);
            auditoriaService.registrar(negocioId, usuario.getId(), "cliente.bloquear", "cliente", id, datos);
        }
        ZoneId zona = zona(usuario.getNegocio());
        return ClienteResponse.desde(cliente, citaRepository.countByClienteId(id), zona);
    }

    /** Desbloquea al cliente (idempotente). */
    @Transactional
    public ClienteResponse desbloquear(UsuarioPrincipal principal, Long id) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Long negocioId = usuario.getNegocio().getId();
        Cliente cliente = cargarCliente(negocioId, id);
        if (cliente.estaBloqueado()) {
            cliente.desbloquear(ahora());
            clienteRepository.saveAndFlush(cliente);
            Map<String, Object> datos = new LinkedHashMap<>();
            datos.put("clienteId", id);
            auditoriaService.registrar(negocioId, usuario.getId(), "cliente.desbloquear", "cliente", id, datos);
        }
        ZoneId zona = zona(usuario.getNegocio());
        return ClienteResponse.desde(cliente, citaRepository.countByClienteId(id), zona);
    }

    // ------------------------------------------------------------------ Internos

    private Instant ahora() {
        return reloj.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private ZoneId zona(Negocio negocio) {
        return TiempoNegocio.zona(negocio.getZonaHoraria());
    }

    private Cliente cargarCliente(Long negocioId, Long id) {
        return clienteRepository.findByIdAndNegocioId(id, negocioId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));
    }

    private Map<Long, Long> contarCitasPorCliente(List<Cliente> clientes) {
        Map<Long, Long> conteos = new HashMap<>();
        if (clientes.isEmpty()) {
            return conteos;
        }
        List<Long> ids = clientes.stream().map(Cliente::getId).toList();
        for (Object[] fila : citaRepository.contarPorClientes(ids)) {
            conteos.put((Long) fila[0], (Long) fila[1]);
        }
        return conteos;
    }

    private static String normalizarNombre(String nombre) {
        if (nombre == null || nombre.trim().isEmpty()) {
            throw new SolicitudInvalidaException("El nombre del cliente es obligatorio");
        }
        String limpio = nombre.trim().replaceAll("\\s+", " ");
        if (limpio.length() > 120) {
            throw new SolicitudInvalidaException("El nombre del cliente no puede superar 120 caracteres");
        }
        return limpio;
    }

    private static String normalizarNotas(String notas) {
        if (notas == null) {
            return null;
        }
        String limpio = notas.trim();
        if (limpio.isEmpty()) {
            return null;
        }
        if (limpio.length() > 2000) {
            throw new SolicitudInvalidaException("Las notas no pueden superar 2000 caracteres");
        }
        return limpio;
    }

    private static String escaparLike(String texto) {
        return texto.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
