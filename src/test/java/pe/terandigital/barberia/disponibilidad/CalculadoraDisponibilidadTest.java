package pe.terandigital.barberia.disponibilidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import pe.terandigital.barberia.util.TiempoNegocio;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad.Bloqueo;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad.Datos;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad.Intervalo;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad.Tramo;

import pe.terandigital.barberia.model.Negocio;
import pe.terandigital.barberia.util.CalculadoraDisponibilidad;
/**
 * Pruebas unitarias puras (sin Spring) de la calculadora de disponibilidad (RN-02).
 */
class CalculadoraDisponibilidadTest {

    private static final long BARBERO = 1L;
    private static final long OTRO_BARBERO = 2L;

    /** Sábado 19 de diciembre de 2026 (misma fecha demo del proyecto). */
    private static final LocalDate SABADO = LocalDate.of(2026, 12, 19);
    private static final LocalDate JUEVES = LocalDate.of(2026, 12, 24);

    private static Tramo tramo(int dia, String inicio, String fin) {
        return new Tramo(dia, LocalTime.parse(inicio), LocalTime.parse(fin));
    }

    private static LocalDateTime dt(LocalDate fecha, String hora) {
        return LocalDateTime.of(fecha, LocalTime.parse(hora));
    }

    private static Datos datos(
            LocalDate fecha,
            LocalDateTime ahora,
            int granularidad,
            int antelacion,
            int horizonte,
            int duracion,
            List<Tramo> negocio,
            List<Tramo> barbero,
            List<Bloqueo> bloqueos,
            List<Intervalo> ocupados) {
        return new Datos(
                fecha, ahora, granularidad, antelacion, horizonte, duracion, BARBERO,
                negocio, barbero, bloqueos, ocupados);
    }

    private static List<String> comoTexto(List<LocalDateTime> inicios) {
        return inicios.stream().map(t -> t.toLocalTime().toString()).toList();
    }

    private static List<String> rango(String desde, String hasta, int pasoMin) {
        List<String> horas = new ArrayList<>();
        LocalTime actual = LocalTime.parse(desde);
        LocalTime fin = LocalTime.parse(hasta);
        while (!actual.isAfter(fin)) {
            horas.add(actual.toString());
            actual = actual.plusMinutes(pasoMin);
        }
        return horas;
    }

    // ------------------------------------------------------------------ 1

    @Test
    void sabadoNegocio10a21Barbero10a18Ahora0900Gran30Servicio30() {
        // Sábado 10:00–21:00 negocio, barbero 10:00–18:00, ahora 09:00, gran 30, servicio 30.
        Datos datos = datos(
                SABADO, dt(SABADO, "09:00"), 30, 60, 30, 30,
                List.of(tramo(6, "10:00", "21:00")),
                List.of(tramo(6, "10:00", "18:00")),
                List.of(), List.of());

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        List<String> esperado = rango("10:00", "17:30", 30);
        assertEquals(16, esperado.size());
        assertEquals(esperado, comoTexto(resultado));
        assertEquals(dt(SABADO, "10:00"), resultado.get(0));
        assertEquals(dt(SABADO, "17:30"), resultado.get(resultado.size() - 1));
        assertFalse(comoTexto(resultado).contains("18:00"),
                "18:00 no entra: 18:00–18:30 terminaría después del cierre del barbero");
        // Orden estrictamente creciente.
        for (int i = 1; i < resultado.size(); i++) {
            assertTrue(resultado.get(i - 1).isBefore(resultado.get(i)));
        }
    }

    // ------------------------------------------------------------------ 2

    @Test
    void granularidades15Y30Y60SeAlineanAMultiplosDesdeMedianoche() {
        List<Tramo> negocio = List.of(tramo(6, "10:00", "12:00"));
        LocalDateTime ahora = dt(SABADO, "08:00");

        List<LocalDateTime> gran15 = CalculadoraDisponibilidad.calcular(
                datos(SABADO, ahora, 15, 0, 30, 15, negocio, negocio, List.of(), List.of()));
        assertEquals(rango("10:00", "11:45", 15), comoTexto(gran15));

        List<LocalDateTime> gran30 = CalculadoraDisponibilidad.calcular(
                datos(SABADO, ahora, 30, 0, 30, 30, negocio, negocio, List.of(), List.of()));
        assertEquals(List.of("10:00", "10:30", "11:00", "11:30"), comoTexto(gran30));

        List<LocalDateTime> gran60 = CalculadoraDisponibilidad.calcular(
                datos(SABADO, ahora, 60, 0, 30, 60, negocio, negocio, List.of(), List.of()));
        assertEquals(List.of("10:00", "11:00"), comoTexto(gran60));
    }

    @Test
    void alineacionDesdeLas0000AunqueElTramoNoEmpieceEnMultiplo() {
        // Tramo 10:10–11:50 con gran 30: el primer múltiplo dentro es 10:30 (no 10:10).
        List<Tramo> negocio = List.of(tramo(6, "10:10", "11:50"));
        LocalDateTime ahora = dt(SABADO, "08:00");

        List<LocalDateTime> gran30 = CalculadoraDisponibilidad.calcular(
                datos(SABADO, ahora, 30, 0, 30, 30, negocio, negocio, List.of(), List.of()));
        assertEquals(List.of("10:30", "11:00"), comoTexto(gran30));
        assertEquals(dt(SABADO, "10:30"), gran30.get(0));

        // Gran 15 en un tramo 10:10–11:20: 10:15, 10:30, 10:45 y 11:00 (11:15 + 15 = 11:30 > 11:20).
        List<Tramo> otro = List.of(tramo(6, "10:10", "11:20"));
        List<LocalDateTime> gran15 = CalculadoraDisponibilidad.calcular(
                datos(SABADO, ahora, 15, 0, 30, 15, otro, otro, List.of(), List.of()));
        assertEquals(List.of("10:15", "10:30", "10:45", "11:00"), comoTexto(gran15));

        // Gran 60 en un tramo 10:30–13:30: solo horas exactas 11:00 y 12:00.
        List<Tramo> hora = List.of(tramo(6, "10:30", "13:30"));
        List<LocalDateTime> gran60 = CalculadoraDisponibilidad.calcular(
                datos(SABADO, ahora, 60, 0, 30, 60, hora, hora, List.of(), List.of()));
        assertEquals(List.of("11:00", "12:00"), comoTexto(gran60));
    }

    // ------------------------------------------------------------------ 3

    @Test
    void duracion50ConGran30YCierre21TieneUltimoInicio2000() {
        List<Tramo> tramos = List.of(tramo(6, "10:00", "21:00"));
        Datos datos = datos(
                SABADO, dt(SABADO, "09:00"), 30, 0, 30, 50,
                tramos, tramos, List.of(), List.of());

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        assertEquals(21, resultado.size()); // 10:00 .. 20:00 cada 30 minutos
        assertEquals(dt(SABADO, "10:00"), resultado.get(0));
        assertEquals(dt(SABADO, "20:00"), resultado.get(resultado.size() - 1));
        assertFalse(comoTexto(resultado).contains("20:30"),
                "20:30 + 50 min = 21:20, se pasa del cierre de las 21:00");
        assertTrue(resultado.stream().allMatch(inicio ->
                !inicio.plusMinutes(50).isAfter(dt(SABADO, "21:00"))));
    }

    // ------------------------------------------------------------------ 4

    @Test
    void sinHorarioDelBarberoParaEseDiaDevuelveVacio() {
        // El barbero solo trabaja lunes (dia 1); el sábado (dia 6) no tiene tramos.
        Datos datos = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                List.of(tramo(6, "10:00", "21:00")),
                List.of(tramo(1, "10:00", "18:00")),
                List.of(), List.of());

        assertTrue(CalculadoraDisponibilidad.calcular(datos).isEmpty());
    }

    @Test
    void negocioCerradoPeroBarberoConHorarioDevuelveVacio() {
        // Negocio sin tramos para sábado (solo lunes); barbero sí tiene sábado.
        Datos negocioCerrado = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                List.of(tramo(1, "10:00", "21:00")),
                List.of(tramo(6, "10:00", "18:00")),
                List.of(), List.of());
        assertTrue(CalculadoraDisponibilidad.calcular(negocioCerrado).isEmpty());

        // Sin ningún horario de negocio ni de barbero.
        Datos sinNada = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                List.of(), List.of(), List.of(), List.of());
        assertTrue(CalculadoraDisponibilidad.calcular(sinNada).isEmpty());
    }

    @Test
    void interseccionConTramosPartidosPorAlmuerzo() {
        // Negocio 10–14 y 16–21; barbero 11–13 y 17–20 → disponibles [11–13] y [17–20].
        Datos datos = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                List.of(tramo(6, "10:00", "14:00"), tramo(6, "16:00", "21:00")),
                List.of(tramo(6, "11:00", "13:00"), tramo(6, "17:00", "20:00")),
                List.of(), List.of());

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        assertEquals(
                List.of("11:00", "11:30", "12:00", "12:30",
                        "17:00", "17:30", "18:00", "18:30", "19:00", "19:30"),
                comoTexto(resultado));
        assertFalse(comoTexto(resultado).contains("13:00"));
        assertFalse(comoTexto(resultado).contains("16:30"));
        assertFalse(comoTexto(resultado).contains("20:00"));
    }

    // ------------------------------------------------------------------ 5

    @Test
    void bloqueoDeTodoElNegocioEliminaLosCandidatosQueTocaOCruza() {
        // Bloqueo de todo el negocio (barberoId null) 14:00–15:00, gran 30, duración 30.
        List<Tramo> tramos = List.of(tramo(6, "13:00", "16:00"));
        Datos datos = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                tramos, tramos,
                List.of(Bloqueo.deNegocio(dt(SABADO, "14:00"), dt(SABADO, "15:00"))),
                List.of());

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        // 13:00–13:30 y 13:30–14:00 tocan el borde del bloqueo: se permiten.
        // 15:00–15:30 empieza justo al terminar el bloqueo: se permite.
        assertEquals(List.of("13:00", "13:30", "15:00", "15:30"), comoTexto(resultado));

        // Un bloqueo que cubre todo el día deja la lista vacía.
        Datos todoElDia = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                tramos, tramos,
                List.of(Bloqueo.deNegocio(dt(SABADO, "00:00"), dt(SABADO, "23:59"))),
                List.of());
        assertTrue(CalculadoraDisponibilidad.calcular(todoElDia).isEmpty());
    }

    @Test
    void bloqueoDeUnBarberoAfectaSoloAEseBarbero() {
        List<Tramo> tramos = List.of(tramo(6, "13:00", "16:00"));
        List<Bloqueo> bloqueos = List.of(
                Bloqueo.deBarbero(BARBERO, dt(SABADO, "14:00"), dt(SABADO, "15:00")));

        Datos delPropioBarbero = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                tramos, tramos, bloqueos, List.of());
        assertEquals(List.of("13:00", "13:30", "15:00", "15:30"),
                comoTexto(CalculadoraDisponibilidad.calcular(delPropioBarbero)));

        // El bloqueo es de OTRO barbero: no debe afectar en nada.
        List<Bloqueo> deOtroBarbero = List.of(
                Bloqueo.deBarbero(OTRO_BARBERO, dt(SABADO, "13:00"), dt(SABADO, "16:00")));
        Datos sinAfectacion = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                tramos, tramos, deOtroBarbero, List.of());
        assertEquals(List.of("13:00", "13:30", "14:00", "14:30", "15:00", "15:30"),
                comoTexto(CalculadoraDisponibilidad.calcular(sinAfectacion)));
    }

    @Test
    void bloqueoParcial14a15ConGran30YEliminaLosQueSeCruzan() {
        // Duración 50: 13:30–14:20 se cruza con el bloqueo 14:00–15:00 aunque empiece antes.
        List<Tramo> tramos = List.of(tramo(6, "13:00", "16:30"));
        Datos datos = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 50,
                tramos, tramos,
                List.of(Bloqueo.deNegocio(dt(SABADO, "14:00"), dt(SABADO, "15:00"))),
                List.of());

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        // 13:00–13:50 entra; 13:30–14:20 se cruza; 14:00 y 14:30 se cruzan;
        // 15:00–15:50 entra; 15:30–16:20 entra; 16:00–16:50 se pasa del cierre.
        assertEquals(List.of("13:00", "15:00", "15:30"), comoTexto(resultado));
    }

    // ------------------------------------------------------------------ 6

    @Test
    void intervalosOcupadosDescartanSolapadosYPermitenTocarBorde() {
        List<Tramo> tramos = List.of(tramo(6, "10:00", "14:00"));
        // Ocupado 11:00–11:30: 10:30–11:00 toca inicio (permitido), 11:00–11:30 choca,
        // 11:30–12:00 toca fin (permitido).
        Datos datos = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 30,
                tramos, tramos, List.of(),
                List.of(new Intervalo(dt(SABADO, "11:00"), dt(SABADO, "11:30"))));

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        assertEquals(List.of("10:00", "10:30", "11:30", "12:00", "12:30", "13:00", "13:30"),
                comoTexto(resultado));
        assertFalse(comoTexto(resultado).contains("11:00"));
    }

    @Test
    void duracion50QueRozaUnOcupadoSeDescarta() {
        // Duración 50, ocupado 12:00–13:00, gran 30, tramo 10:00–15:00.
        // 11:00–11:50 toca el inicio del ocupado (permitido);
        // 11:30–12:20 se cruza (descartado); 12:00 y 12:30 chocan; 13:00–13:50 toca el fin (permitido).
        List<Tramo> tramos = List.of(tramo(6, "10:00", "15:00"));
        Datos datos = datos(
                SABADO, dt(SABADO, "08:00"), 30, 0, 30, 50,
                tramos, tramos, List.of(),
                List.of(new Intervalo(dt(SABADO, "12:00"), dt(SABADO, "13:00"))));

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        assertEquals(List.of("10:00", "10:30", "11:00", "13:00", "13:30", "14:00"),
                comoTexto(resultado));
        assertFalse(comoTexto(resultado).contains("11:30"));
        assertFalse(comoTexto(resultado).contains("12:00"));
        assertFalse(comoTexto(resultado).contains("12:30"));
    }

    // ------------------------------------------------------------------ 7

    @Test
    void antelacionMinimaDescartaCandidatosAntesDeAhoraMasAntelacion() {
        // Ahora 10:10, antelación 60 → mínimo 11:10; gran 30 → el primero posible es 11:30.
        List<Tramo> tramos = List.of(tramo(6, "10:00", "14:00"));
        Datos datos = datos(
                SABADO, dt(SABADO, "10:10"), 30, 60, 30, 30,
                tramos, tramos, List.of(), List.of());

        List<LocalDateTime> resultado = CalculadoraDisponibilidad.calcular(datos);

        assertEquals(List.of("11:30", "12:00", "12:30", "13:00", "13:30"), comoTexto(resultado));

        // Si el mínimo coincide exactamente con un candidato alineado, se permite (no es "< minimo").
        Datos exacto = datos(
                SABADO, dt(SABADO, "10:00"), 30, 60, 30, 30,
                tramos, tramos, List.of(), List.of());
        assertEquals(List.of("11:00", "11:30", "12:00", "12:30", "13:00", "13:30"),
                comoTexto(CalculadoraDisponibilidad.calcular(exacto)));
    }

    @Test
    void horizonteIncluyeElDiaLimiteYExcluyeElSiguiente() {
        // Todos los días 10:00–21:00 para que el único límite sea el horizonte.
        List<Tramo> semana = new ArrayList<>();
        for (int dia = 1; dia <= 7; dia++) {
            semana.add(tramo(dia, "10:00", "21:00"));
        }
        LocalDateTime ahora = dt(SABADO, "08:00");

        // Horizonte 7: sábado 19 → día límite viernes 26 (incluido); sábado 27 (hoy + 8) vacío.
        Datos limite = datos(
                LocalDate.of(2026, 12, 26), ahora, 30, 0, 7, 30, semana, semana, List.of(), List.of());
        assertFalse(CalculadoraDisponibilidad.calcular(limite).isEmpty());
        assertEquals(dt(LocalDate.of(2026, 12, 26), "10:00"),
                CalculadoraDisponibilidad.calcular(limite).get(0));

        Datos pasadoElLimite = datos(
                LocalDate.of(2026, 12, 27), ahora, 30, 0, 7, 30, semana, semana, List.of(), List.of());
        assertTrue(CalculadoraDisponibilidad.calcular(pasadoElLimite).isEmpty());

        // Horizonte 1: mañana (día límite) sí, pasado mañana no.
        Datos manana = datos(
                LocalDate.of(2026, 12, 20), ahora, 30, 0, 1, 30, semana, semana, List.of(), List.of());
        assertFalse(CalculadoraDisponibilidad.calcular(manana).isEmpty());
        Datos pasadoManana = datos(
                LocalDate.of(2026, 12, 21), ahora, 30, 0, 1, 30, semana, semana, List.of(), List.of());
        assertTrue(CalculadoraDisponibilidad.calcular(pasadoManana).isEmpty());
    }

    @Test
    void fechaPasadaDevuelveVacio() {
        List<Tramo> semana = new ArrayList<>();
        for (int dia = 1; dia <= 7; dia++) {
            semana.add(tramo(dia, "10:00", "21:00"));
        }
        Datos ayer = datos(
                LocalDate.of(2026, 12, 18), dt(SABADO, "08:00"), 30, 0, 30, 30,
                semana, semana, List.of(), List.of());

        assertTrue(CalculadoraDisponibilidad.calcular(ayer).isEmpty());

        // El día de hoy sí se calcula (aplicando la antelación mínima).
        Datos hoy = datos(
                SABADO, dt(SABADO, "08:00"), 30, 60, 30, 30,
                semana, semana, List.of(), List.of());
        assertEquals(dt(SABADO, "10:00"), CalculadoraDisponibilidad.calcular(hoy).get(0));
    }

    // ------------------------------------------------------------------ 8

    @Test
    void bloqueosConvertidosDeUtcAHoraLocalDelNegocio() {
        // 2026-12-24T15:00Z en America/Lima (UTC-5) son las 10:00 locales del jueves 24.
        var zona = TiempoNegocio.zona("America/Lima");
        Instant inicioUtc = Instant.parse("2026-12-24T15:00:00Z");
        Instant finUtc = Instant.parse("2026-12-24T16:00:00Z");
        LocalDateTime inicioLocal = TiempoNegocio.aLocal(inicioUtc, zona);
        LocalDateTime finLocal = TiempoNegocio.aLocal(finUtc, zona);
        assertEquals(LocalDateTime.of(2026, 12, 24, 10, 0), inicioLocal);
        assertEquals(LocalDateTime.of(2026, 12, 24, 11, 0), finLocal);
        // Y el camino inverso: 10:00 local del jueves = 15:00Z.
        assertEquals(inicioUtc, TiempoNegocio.aUtc(LocalDateTime.of(2026, 12, 24, 10, 0), zona));

        // La calculadora recibe el bloqueo ya en hora local y descuenta 10:00 y 10:30.
        List<Tramo> tramos = List.of(tramo(4, "09:00", "13:00"));
        Datos datos = new Datos(
                JUEVES, LocalDateTime.of(2026, 12, 24, 8, 0), 30, 0, 30, 30, BARBERO,
                tramos, tramos,
                List.of(new Bloqueo(inicioLocal, finLocal, null)),
                List.of());

        assertEquals(List.of("09:00", "09:30", "11:00", "11:30", "12:00", "12:30"),
                comoTexto(CalculadoraDisponibilidad.calcular(datos)));
    }
}
