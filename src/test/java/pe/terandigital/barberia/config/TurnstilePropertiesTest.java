package pe.terandigital.barberia.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Defaults, normalización y fail-fast de las propiedades de Cloudflare Turnstile. */
class TurnstilePropertiesTest {

    @Test
    void deshabilitadoUsaDefaultsSinExigirSecreto() {
        TurnstileProperties p = new TurnstileProperties(false, null, null);
        assertFalse(p.activo());
        assertEquals("", p.secretKey());
        assertEquals(TurnstileProperties.DEFAULT_VERIFY_URL, p.verifyUrl());
    }

    @Test
    void habilitadoSinSecretoFallaRapido() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new TurnstileProperties(true, "   ", null));
        assertTrue(ex.getMessage().contains("TURNSTILE_SECRET_KEY"));
    }

    @Test
    void habilitadoNormalizaSecretoYVerifyUrl() {
        TurnstileProperties p = new TurnstileProperties(true, " secreto ", " https://verify.test/siteverify ");
        assertTrue(p.activo());
        assertEquals("secreto", p.secretKey());
        assertEquals("https://verify.test/siteverify", p.verifyUrl());
        assertEquals(TurnstileProperties.DEFAULT_VERIFY_URL,
                new TurnstileProperties(true, "secreto", " ").verifyUrl());
    }
}
