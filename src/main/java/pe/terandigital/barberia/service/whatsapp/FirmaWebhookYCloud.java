package pe.terandigital.barberia.service.whatsapp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verificación de la firma del webhook de YCloud.
 *
 * <p>Header esperado: {@code YCloud-Signature: t=<epoch_segundos>,s=<hex>} (puede repetirse
 * {@code s} para varias firmas durante la rotación del secreto). La firma es
 * HMAC-SHA256(secret, {@code t + "." + bytes_exactos_del_body}) en hexadecimal. Se valida
 * antes de parsear el JSON, con ventana de tolerancia de ±300 segundos y comparación en tiempo
 * constante.
 */
public final class FirmaWebhookYCloud {

    public static final long TOLERANCIA_SEGUNDOS = 300;

    private FirmaWebhookYCloud() {
    }

    /**
     * Verifica el header de firma contra los bytes crudos del cuerpo.
     *
     * @param encabezado         valor del header {@code YCloud-Signature}
     * @param cuerpo             bytes exactos recibidos (nunca re-serializar el JSON)
     * @param secreto            secreto compartido del webhook ({@code YCLOUD_WEBHOOK_SECRET})
     * @param ahoraEpochSegundos epoch actual en segundos
     * @return true solo si el header es válido, está dentro de la tolerancia y alguna firma
     *         coincide en tiempo constante
     */
    public static boolean verificar(
            String encabezado, byte[] cuerpo, String secreto, long ahoraEpochSegundos) {
        if (encabezado == null || encabezado.isBlank()
                || cuerpo == null || secreto == null || secreto.isBlank()) {
            return false;
        }
        Long timestamp = null;
        List<String> firmas = new ArrayList<>();
        String[] partes = encabezado.split(",", -1);
        for (String parte : partes) {
            String limpio = parte.trim();
            int igual = limpio.indexOf('=');
            if (limpio.isEmpty() || igual <= 0 || igual == limpio.length() - 1) {
                return false;
            }
            String clave = limpio.substring(0, igual).trim();
            String valor = limpio.substring(igual + 1).trim();
            if (clave.isEmpty() || valor.isEmpty()) {
                return false;
            }
            if ("t".equals(clave)) {
                if (timestamp != null || valor.length() > 12 || !valor.matches("^\\d+$")) {
                    return false;
                }
                try {
                    timestamp = Long.parseLong(valor);
                } catch (NumberFormatException ex) {
                    return false;
                }
            } else if ("s".equals(clave)) {
                if (!valor.matches("^[0-9a-fA-F]{64}$")) {
                    return false;
                }
                firmas.add(valor.toLowerCase(Locale.ROOT));
            } else {
                return false;
            }
        }
        if (timestamp == null || firmas.isEmpty()) {
            return false;
        }
        long minimo = ahoraEpochSegundos - TOLERANCIA_SEGUNDOS;
        long maximo = ahoraEpochSegundos + TOLERANCIA_SEGUNDOS;
        if (timestamp < minimo || timestamp > maximo) {
            return false;
        }
        byte[] esperado = hmacHex(secreto, timestamp, cuerpo).getBytes(StandardCharsets.US_ASCII);
        boolean coincide = false;
        for (String firma : firmas) {
            byte[] recibida = firma.getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(esperado, recibida)) {
                coincide = true;
            }
        }
        return coincide;
    }

    /** Genera un header de firma válido para pruebas y herramientas locales. */
    public static String firmar(long timestamp, byte[] cuerpo, String secreto) {
        if (cuerpo == null || secreto == null || secreto.isBlank()) {
            throw new IllegalArgumentException("Cuerpo y secreto son obligatorios para firmar");
        }
        return "t=" + timestamp + ",s=" + hmacHex(secreto, timestamp, cuerpo);
    }

    private static String hmacHex(String secreto, long timestamp, byte[] cuerpo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            byte[] firma = mac.doFinal(cuerpo);
            return HexFormat.of().formatHex(firma);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo calcular la firma del webhook");
        }
    }
}
