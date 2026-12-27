package pe.terandigital.barberia.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * Pruebas unitarias de las reglas puras del OTP: generación, HMAC con pepper, comparación en
 * tiempo constante, vencimiento, intentos agotados, cooldown y ventana de emisiones.
 */
class CodigoWhatsAppServiceTest {

    private static final Instant AHORA = Instant.parse("2026-12-21T15:10:00Z");
    private static final String PEPPER = "pepper-ficticio-de-prueba";

    @Test
    void generaCodigosDeSeisDigitosConSecureRandom() {
        Set<String> distintos = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            String codigo = CodigoWhatsAppService.generarCodigo();
            assertTrue(codigo.matches("^\\d{6}$"), "código de 6 dígitos: " + codigo);
            distintos.add(codigo);
        }
        assertTrue(distintos.size() > 100, "la generación debe variar entre llamadas");
    }

    @Test
    void hashEsHmacSha256HexDiferenteDelCodigoYSensibleAlPepper() {
        String codigo = "482913";
        String hash = CodigoWhatsAppService.hashCodigo(codigo, PEPPER);
        assertTrue(hash.matches("^[0-9a-f]{64}$"), "HMAC-SHA256 hex de 64 caracteres: " + hash);
        assertNotEquals(codigo, hash);
        assertFalse(hash.contains(codigo), "el hash no contiene el código en claro");
        assertEquals(hash, CodigoWhatsAppService.hashCodigo(codigo, PEPPER));
        assertNotEquals(hash, CodigoWhatsAppService.hashCodigo(codigo, "otro-pepper"));
        assertNotEquals(hash, CodigoWhatsAppService.hashCodigo("482914", PEPPER));
        assertThrows(IllegalStateException.class, () -> CodigoWhatsAppService.hashCodigo(codigo, ""));
        assertThrows(IllegalStateException.class, () -> CodigoWhatsAppService.hashCodigo(codigo, null));
    }

    @Test
    void coincideCodigoComparaContraElHashYRechazaIncorrectoONulos() {
        String codigo = "123456";
        String hash = CodigoWhatsAppService.hashCodigo(codigo, PEPPER);
        assertTrue(CodigoWhatsAppService.coincideCodigo(codigo, hash, PEPPER));
        assertFalse(CodigoWhatsAppService.coincideCodigo("654321", hash, PEPPER));
        assertFalse(CodigoWhatsAppService.coincideCodigo(codigo, hash, "otro-pepper"));
        assertFalse(CodigoWhatsAppService.coincideCodigo(null, hash, PEPPER));
        assertFalse(CodigoWhatsAppService.coincideCodigo(codigo, null, PEPPER));
    }

    @Test
    void codigoVenceExactamenteEnExpiraEn() {
        Instant expira = AHORA.plusSeconds(600);
        assertFalse(CodigoWhatsAppService.expirado(expira, AHORA));
        assertFalse(CodigoWhatsAppService.expirado(expira, AHORA.plusSeconds(599)));
        assertTrue(CodigoWhatsAppService.expirado(expira, AHORA.plusSeconds(600)), "límite inclusive");
        assertTrue(CodigoWhatsAppService.expirado(expira, AHORA.plusSeconds(601)));
        assertTrue(CodigoWhatsAppService.expirado(null, AHORA));
    }

    @Test
    void intentosSeAgotanAlLlegarAlMaximo() {
        assertFalse(CodigoWhatsAppService.intentosAgotados(0, 5));
        assertFalse(CodigoWhatsAppService.intentosAgotados(4, 5));
        assertTrue(CodigoWhatsAppService.intentosAgotados(5, 5));
        assertTrue(CodigoWhatsAppService.intentosAgotados(6, 5));
    }

    @Test
    void cooldownDeReenvioEsDeSesentaSegundos() {
        assertEquals(0, CodigoWhatsAppService.segundosCooldownRestantes(null, AHORA));
        assertEquals(60, CodigoWhatsAppService.segundosCooldownRestantes(AHORA, AHORA));
        assertEquals(1, CodigoWhatsAppService.segundosCooldownRestantes(AHORA, AHORA.plusSeconds(59)));
        assertEquals(0, CodigoWhatsAppService.segundosCooldownRestantes(AHORA, AHORA.plusSeconds(60)));
        assertEquals(0, CodigoWhatsAppService.segundosCooldownRestantes(AHORA, AHORA.plusSeconds(120)));
    }

    @Test
    void ventanaDeEmisionesCalculaSegundosHastaPoderEmitir() {
        assertEquals(3600, CodigoWhatsAppService.segundosHastaVentana(null, AHORA));
        Instant primero = AHORA.minusSeconds(60);
        assertEquals(3540, CodigoWhatsAppService.segundosHastaVentana(primero, AHORA));
        assertEquals(1, CodigoWhatsAppService.segundosHastaVentana(
                AHORA.minusSeconds(3599), AHORA));
        assertEquals(0, CodigoWhatsAppService.segundosHastaVentana(
                AHORA.minusSeconds(3600), AHORA));
    }

    @Test
    void codigoEmitidoNoExponeElCodigoEnToString() {
        CodigoWhatsAppService.CodigoEmitido emitido =
                new CodigoWhatsAppService.CodigoEmitido(7L, "123456");
        String texto = emitido.toString();
        assertTrue(texto.contains("id=7"));
        assertFalse(texto.contains("123456"));
    }
}
