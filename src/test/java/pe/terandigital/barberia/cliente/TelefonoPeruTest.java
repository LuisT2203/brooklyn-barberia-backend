package pe.terandigital.barberia.cliente;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.exception.SolicitudInvalidaException;

import pe.terandigital.barberia.validation.TelefonoPeru;
/** Normalización de celulares peruanos (RN-01): acepta 9XXXXXXXX, +519XXXXXXXX, 519XXXXXXXX. */
class TelefonoPeruTest {

    @Test
    void aceptaFormatosValidosYGuardaE164() {
        assertEquals("+51912345678", TelefonoPeru.normalizar("912345678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("912 345 678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("912-345-678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("+51912345678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("+51 912 345 678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("51912345678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("51 912-345-678"));
        assertEquals("+51912345678", TelefonoPeru.normalizar("  (51) 912.345.678  "));
    }

    @Test
    void rechazaFijosLongitudesYBasura() {
        for (String invalido : new String[] {
                null, "", "   ", "123456789", "812345678", "91234567", "9123456789",
                "01912345678", "+5191234567", "+519123456789", "+1 912 345 678", "912 345 67a",
                "no-es-telefono"}) {
            assertThrows(SolicitudInvalidaException.class, () -> TelefonoPeru.normalizar(invalido),
                    "debe rechazar: " + invalido);
        }
    }

    @Test
    void soloNueveDigitosExtraeElNumeroParaWaMe() {
        assertEquals("912345678", TelefonoPeru.soloNueveDigitos("+51912345678"));
        assertEquals("", TelefonoPeru.soloNueveDigitos(null));
    }
}
