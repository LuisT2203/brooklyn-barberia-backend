package pe.terandigital.barberia.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.terandigital.barberia.dto.AccesoRecienteDto;
import pe.terandigital.barberia.model.Auditoria;
import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.model.Usuario;
import pe.terandigital.barberia.repository.AuditoriaRepository;
import pe.terandigital.barberia.security.UsuarioPrincipal;
import pe.terandigital.barberia.util.TiempoNegocio;

/**
 * Lista los últimos inicios de sesión registrados en auditoría para el panel del dueño.
 * Solo lectura; la autorización (rol DUENO) la aplica SecurityConfig en /api/admin/**.
 */
@Service
public class AccesoPanelService {

    public static final String ACCION_LOGIN = "auth.login";
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final Pattern PATRON_IP = Pattern.compile("\"ip\"\\s*:\\s*\"([^\"]+)\"");

    private final AuditoriaRepository auditoriaRepository;
    private final UsuarioActualService usuarioActual;

    public AccesoPanelService(
            AuditoriaRepository auditoriaRepository,
            UsuarioActualService usuarioActual) {
        this.auditoriaRepository = auditoriaRepository;
        this.usuarioActual = usuarioActual;
    }

    @Transactional(readOnly = true)
    public List<AccesoRecienteDto> recientes(UsuarioPrincipal principal) {
        Usuario usuario = usuarioActual.cargarActivo(principal);
        Negocio negocio = usuario.getNegocio();
        ZoneId zona = TiempoNegocio.zona(negocio.getZonaHoraria());
        List<Auditoria> registros = auditoriaRepository
                .findTop50ByNegocioIdAndAccionOrderByCreadoEnDescIdDesc(
                        negocio.getId(), ACCION_LOGIN);

        List<AccesoRecienteDto> respuesta = new ArrayList<>(registros.size());
        for (Auditoria registro : registros) {
            Usuario actor = registro.getUsuario();
            respuesta.add(new AccesoRecienteDto(
                    registro.getId(),
                    TiempoNegocio.aLocal(registro.getCreadoEn(), zona).format(FORMATO_FECHA),
                    actor == null ? null : actor.getId(),
                    actor == null ? null : actor.getCorreo(),
                    actor == null ? null : actor.getRol().name(),
                    leerIp(registro.getDatosJson())));
        }
        return respuesta;
    }

    private static String leerIp(String datosJson) {
        if (datosJson == null || datosJson.isBlank()) {
            return null;
        }
        Matcher matcher = PATRON_IP.matcher(datosJson);
        if (!matcher.find()) {
            return null;
        }
        String ip = matcher.group(1).trim();
        return ip.isEmpty() ? null : ip;
    }
}
