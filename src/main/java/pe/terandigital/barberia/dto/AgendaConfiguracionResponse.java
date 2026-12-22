package pe.terandigital.barberia.dto;

import pe.terandigital.barberia.model.Negocio;

/** Parámetros de agenda vigentes del negocio (GET/PUT /api/admin/agenda/configuracion). */
public record AgendaConfiguracionResponse(
        boolean agendaPublicaActiva,
        int retencionMin,
        int granularidadMin,
        int antelacionMinimaMin,
        int horizonteDias,
        int ventanaCancelacionMin,
        int maxCitasActivasTelefono,
        int umbralNoShows,
        int resenaCooldownDias) {

    public static AgendaConfiguracionResponse desde(Negocio negocio) {
        return new AgendaConfiguracionResponse(
                negocio.isAgendaPublicaActiva(),
                negocio.getRetencionMin(),
                negocio.getGranularidadMin(),
                negocio.getAntelacionMinimaMin(),
                negocio.getHorizonteDias(),
                negocio.getVentanaCancelacionMin(),
                negocio.getMaxCitasActivasTelefono(),
                negocio.getUmbralNoShows(),
                negocio.getResenaCooldownDias());
    }
}
