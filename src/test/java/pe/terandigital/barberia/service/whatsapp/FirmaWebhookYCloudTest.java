package pe.terandigital.barberia.service.whatsapp;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;

/** Unitarias de la firma del webhook YCloud: HMAC, múltiples s, formato y tolerancia ±300 s. */
class FirmaWebhookYCloudTest {

    private static final String SECRETO = "secreto-ficticio-webhook";
    private static final byte[] CUERPO = "{\"id\":\"evt_1\",\"type\":\"whatsapp.message.updated\",\"texto\":\"ñandú\"}"
            .getBytes(StandardCharsets.UTF_8);
    private static final long AHORA = Instant.parse("2026-12-21T15:10:00Z").getEpochSecond();

    private static String hexValido(long timestamp, byte[] cuerpo, String secreto) {
        String header = FirmaWebhookYCloud.firmar(timestamp, cuerpo, secreto);
        return header.substring(header.indexOf("s=") + 2);
    }

    @Test
    void aceptaFirmaValidaConBytesExactosDelCuerpo() {
        String header = FirmaWebhookYCloud.firmar(AHORA, CUERPO, SECRETO);
        assertTrue(header.startsWith("t=" + AHORA + ",s="));
        assertTrue(FirmaWebhookYCloud.verificar(header, CUERPO, SECRETO, AHORA));
    }

    @Test
    void rechazaSecretoIncorrectoOCuerpoAlterado() {
        String header = FirmaWebhookYCloud.firmar(AHORA, CUERPO, SECRETO);
        assertFalse(FirmaWebhookYCloud.verificar(header, CUERPO, "otro-secreto", AHORA));
        byte[] alterado = (new String(CUERPO, StandardCharsets.UTF_8) + " ")
                .getBytes(StandardCharsets.UTF_8);
        assertFalse(FirmaWebhookYCloud.verificar(header, alterado, SECRETO, AHORA));
        assertFalse(FirmaWebhookYCloud.verificar(header, "{\"id\":\"evt_1\"}".getBytes(StandardCharsets.UTF_8),
                SECRETO, AHORA));
    }

    @Test
    void aceptaMultiplesFirmasSiAlgunaCoincide() {
        String valida = hexValido(AHORA, CUERPO, SECRETO);
        String invalida = "0".repeat(64);
        String header = "t=" + AHORA + ",s=" + invalida + ",s=" + valida;
        assertTrue(FirmaWebhookYCloud.verificar(header, CUERPO, SECRETO, AHORA));
        String todasInvalidas = "t=" + AHORA + ",s=" + invalida + ",s=" + "f".repeat(64);
        assertFalse(FirmaWebhookYCloud.verificar(todasInvalidas, CUERPO, SECRETO, AHORA));
        // Hex en mayúsculas también se compara en minúsculas.
        assertTrue(FirmaWebhookYCloud.verificar(
                "t=" + AHORA + ",s=" + valida.toUpperCase(), CUERPO, SECRETO, AHORA));
    }

    @Test
    void rechazaHeaderMalformado() {
        String valida = hexValido(AHORA, CUERPO, SECRETO);
        for (String header : new String[] {
                null,
                "",
                "   ",
                "t=" + AHORA,
                "s=" + valida,
                "t=" + AHORA + ",s=",
                "t=,s=" + valida,
                "t=abc,s=" + valida,
                "t=" + AHORA + "s=" + valida,
                "t=" + AHORA + ",s=corta",
                "t=" + AHORA + ",s=" + "z".repeat(64),
                "t=" + AHORA + ",s=" + "0".repeat(63),
                "t=" + AHORA + ",s=" + valida + ",otro=1",
                "t=" + AHORA + ",t=" + AHORA + ",s=" + valida,
                "t=" + AHORA + ",s=" + valida + ",",
                ";t=" + AHORA + ",s=" + valida
        }) {
            assertFalse(FirmaWebhookYCloud.verificar(header, CUERPO, SECRETO, AHORA),
                    "header malformado debió rechazarse: " + header);
        }
        assertFalse(FirmaWebhookYCloud.verificar("t=" + AHORA + ",s=" + valida, CUERPO, "", AHORA));
        assertFalse(FirmaWebhookYCloud.verificar("t=" + AHORA + ",s=" + valida, null, SECRETO, AHORA));
    }

    @Test
    void toleraRelojHasta300SegundosEnAmbosSentidos() {
        long dentroPasado = AHORA - 300;
        long fueraPasado = AHORA - 301;
        long dentroFuturo = AHORA + 300;
        long fueraFuturo = AHORA + 301;
        assertTrue(FirmaWebhookYCloud.verificar(
                FirmaWebhookYCloud.firmar(dentroPasado, CUERPO, SECRETO), CUERPO, SECRETO, AHORA));
        assertFalse(FirmaWebhookYCloud.verificar(
                FirmaWebhookYCloud.firmar(fueraPasado, CUERPO, SECRETO), CUERPO, SECRETO, AHORA));
        assertTrue(FirmaWebhookYCloud.verificar(
                FirmaWebhookYCloud.firmar(dentroFuturo, CUERPO, SECRETO), CUERPO, SECRETO, AHORA));
        assertFalse(FirmaWebhookYCloud.verificar(
                FirmaWebhookYCloud.firmar(fueraFuturo, CUERPO, SECRETO), CUERPO, SECRETO, AHORA));
    }
}
