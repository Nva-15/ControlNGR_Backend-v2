package com.example.ControlNGR.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Un evento necesita título, y una encuesta al menos dos opciones distintas. */
class EventoValidacionTest {

    @Test
    void tituloObligatorio() {
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarTitulo(null));
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarTitulo("   "));
        assertEquals("Charla de seguridad", EventoService.normalizarTitulo("  Charla de seguridad "));
    }

    @Test
    void tituloConLargoMaximo() {
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarTitulo("x".repeat(201)));
    }

    @Test
    void encuestaConAlMenosDosOpciones() {
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarOpciones(null));
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarOpciones(List.of("Sí")));
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarOpciones(List.of("Sí", "  ")));
    }

    @Test
    void opcionesSinVaciasNiRepetidas() {
        assertEquals(List.of("Lunes", "Martes"), EventoService.normalizarOpciones(Arrays.asList(" Lunes ", "", null, "Martes")));
        assertThrows(IllegalArgumentException.class, () -> EventoService.normalizarOpciones(List.of("Lunes", "lunes ")));
    }
}
