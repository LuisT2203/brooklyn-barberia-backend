package pe.terandigital.barberia.service.turnstile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.config.TurnstileProperties;

/** Unitarias del verificador real sin red: rechazo de tokens inválidos y formulario urlencoded. */
class VerificadorTurnstileCloudflareTest {

    private final VerificadorTurnstileCloudflare cliente = new VerificadorTurnstileCloudflare(
            new TurnstileProperties(true, "secreto & raro", "https://verify.test/siteverify"));

    @Test
    void rechazaTokensInvalidosSinLlamarALaRed() {
        assertFalse(cliente.verificar(null, "203.0.113.7"));
        assertFalse(cliente.verificar("", "203.0.113.7"));
        assertFalse(cliente.verificar("   ", null));
        assertFalse(cliente.verificar("a".repeat(2049), null));
        assertFalse(cliente.verificar("token con espacio", null));
        assertFalse(cliente.verificar("token\nraro", null));
    }

    @Test
    void construyeFormularioUrlEncodedConRemoteIpOpcional() {
        assertEquals("secret=secreto+%26+raro&response=token-ok&remoteip=203.0.113.7",
                cliente.construirFormulario("token-ok", "203.0.113.7"));
        assertEquals("secret=secreto+%26+raro&response=token-ok",
                cliente.construirFormulario("token-ok", " "));
        assertEquals("secret=secreto+%26+raro&response=a%2Bb%3D",
                cliente.construirFormulario("a+b=", null));
    }
}
