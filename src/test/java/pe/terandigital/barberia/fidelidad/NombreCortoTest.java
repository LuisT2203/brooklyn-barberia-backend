package pe.terandigital.barberia.fidelidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.dto.TarjetaCredenciales;
import pe.terandigital.barberia.util.NombreCorto;
/** Helpers puros de la tarjeta: nombre corto seguro y credenciales aleatorias. */
class NombreCortoTest {

    @Test
    void abreviaNombreSeguroParaLaTarjetaPublica() {
        assertEquals("María G.", NombreCorto.abreviar("María García López"));
        assertEquals("Juan P.", NombreCorto.abreviar("Juan P."));
        assertEquals("Ana", NombreCorto.abreviar("Ana"));
        assertEquals("Ana T.", NombreCorto.abreviar("  ana   torres "));
        assertEquals("José C.", NombreCorto.abreviar("José de la Cruz"));
        assertEquals("", NombreCorto.abreviar("   "));
        assertEquals("", NombreCorto.abreviar(null));
        assertFalse(NombreCorto.abreviar("María García López").contains("García"));
        assertFalse(NombreCorto.abreviar("María García López").contains("López"));
    }

    @Test
    void credencialesAleatoriasTienenFormatoYAlfabetoSinAmbiguos() {
        Set<String> tokens = new HashSet<>();
        Set<String> codigos = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String token = TarjetaCredenciales.generarToken();
            assertTrue(token.matches("^[A-Za-z0-9_-]{43}$"), "token: " + token);
            assertTrue(TarjetaCredenciales.tokenTieneFormatoValido(token));
            tokens.add(token);

            String codigo = TarjetaCredenciales.generarCodigo();
            assertTrue(codigo.matches("^[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{6}$"), "código: " + codigo);
            for (char prohibido : new char[] {'0', 'O', '1', 'I', 'L'}) {
                assertFalse(codigo.indexOf(prohibido) >= 0, "código con carácter ambiguo: " + codigo);
            }
            codigos.add(codigo);
        }
        assertTrue(tokens.size() >= 49, "los tokens deben ser aleatorios");
        assertTrue(codigos.size() >= 45, "los códigos deben variar");
    }

    @Test
    void normalizaCodigoTecleadoYRechazaTokensInvalidos() {
        assertEquals("AB2C3D", TarjetaCredenciales.normalizarCodigo("  ab2c3d "));
        assertNull(TarjetaCredenciales.normalizarCodigo("   "));
        assertNull(TarjetaCredenciales.normalizarCodigo(null));
        assertFalse(TarjetaCredenciales.tokenTieneFormatoValido("corto"));
        assertFalse(TarjetaCredenciales.tokenTieneFormatoValido("x".repeat(43) + "!"));
        assertFalse(TarjetaCredenciales.tokenTieneFormatoValido(null));
    }
}
