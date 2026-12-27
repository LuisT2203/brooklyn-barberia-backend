package pe.terandigital.barberia.service.whatsapp;

import java.util.List;

/**
 * Datos de una plantilla de WhatsApp a enviar por el proveedor. {@code directo=true} usa el
 * envío síncrono (OTP); {@code directo=false} usa la cola normal (avisos y recordatorios).
 * {@code parametroBotonUrl} es el parámetro del componente {@code button} ({@code sub_type=url},
 * {@code index=0}): en plantillas Utility ({@code directo=false}) es el sufijo dinámico del
 * botón URL (p. ej. el gestionToken); en plantillas Authentication enviadas con
 * {@code directo=true} es el mismo código OTP del body para el botón Copy code. null si la
 * plantilla no lleva botón.
 *
 * <p>El {@code toString} omite los parámetros para no filtrar códigos OTP en logs.
 */
public record EnvioPlantillaWhatsApp(
        String telefonoE164,
        String plantilla,
        List<String> parametrosCuerpo,
        String parametroBotonUrl,
        String externalId,
        boolean directo) {

    public EnvioPlantillaWhatsApp {
        parametrosCuerpo = parametrosCuerpo == null ? List.of() : List.copyOf(parametrosCuerpo);
    }

    @Override
    public String toString() {
        return "EnvioPlantillaWhatsApp[plantilla=" + plantilla
                + ", directo=" + directo
                + ", parametrosCuerpo=" + parametrosCuerpo.size()
                + ", conBoton=" + (parametroBotonUrl != null && !parametroBotonUrl.isBlank()) + "]";
    }
}
