package pe.terandigital.barberia.soporte;

import java.util.ArrayList;
import java.util.List;

import pe.terandigital.barberia.service.whatsapp.EnvioPlantillaWhatsApp;
import pe.terandigital.barberia.service.whatsapp.ErrorEnvioWhatsAppException;
import pe.terandigital.barberia.service.whatsapp.ProveedorWhatsApp;
import pe.terandigital.barberia.service.whatsapp.ResultadoEnvioWhatsApp;

/**
 * Proveedor de WhatsApp falso en memoria para pruebas (sin red). Captura los envíos y permite
 * simular fallos del proveedor para verificar que una reserva no se rompa si YCloud falla.
 */
public class ProveedorWhatsAppFalso implements ProveedorWhatsApp {

    private final List<EnvioPlantillaWhatsApp> envios = new ArrayList<>();
    private int fallos;
    private int siguienteId;
    private boolean fallarSiempre;
    private boolean fallarProximo;
    private String mensajeError = "Fallo simulado del proveedor";

    @Override
    public synchronized ResultadoEnvioWhatsApp enviarPlantilla(EnvioPlantillaWhatsApp envio) {
        if (fallarSiempre || fallarProximo) {
            if (fallarProximo) {
                fallarProximo = false;
            }
            fallos++;
            throw new ErrorEnvioWhatsAppException("SIMULADO", mensajeError);
        }
        envios.add(envio);
        int numero = ++siguienteId;
        return new ResultadoEnvioWhatsApp("fake-msg-" + numero, "wamid-fake-" + numero);
    }

    public synchronized void limpiar() {
        envios.clear();
        fallos = 0;
        siguienteId = 0;
        fallarSiempre = false;
        fallarProximo = false;
        mensajeError = "Fallo simulado del proveedor";
    }

    /** Cambia el mensaje con el que se simula el error del proveedor. */
    public synchronized void configurarMensajeError(String mensaje) {
        this.mensajeError = mensaje == null || mensaje.isBlank()
                ? "Fallo simulado del proveedor"
                : mensaje;
    }

    /** Hace fallar solo el siguiente envío; los posteriores vuelven a funcionar. */
    public synchronized void fallarProximo() {
        fallarProximo = true;
    }

    public synchronized void fallarSiempre(boolean fallar) {
        fallarSiempre = fallar;
    }

    public synchronized List<EnvioPlantillaWhatsApp> envios() {
        return List.copyOf(envios);
    }

    public synchronized int totalEnvios() {
        return envios.size();
    }

    public synchronized int totalFallos() {
        return fallos;
    }

    public synchronized EnvioPlantillaWhatsApp ultimoEnvio() {
        return envios.isEmpty() ? null : envios.get(envios.size() - 1);
    }

    /** Primer parámetro del cuerpo del último envío (el código OTP en verificación_telefono). */
    public synchronized String ultimoCodigo() {
        EnvioPlantillaWhatsApp envio = ultimoEnvio();
        if (envio == null || envio.parametrosCuerpo().isEmpty()) {
            return null;
        }
        return envio.parametrosCuerpo().get(0);
    }
}
