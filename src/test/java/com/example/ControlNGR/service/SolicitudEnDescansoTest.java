package com.example.ControlNGR.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Una compensación o un permiso no pueden caer en el día de descanso: la semana quedaría sin descanso. */
class SolicitudEnDescansoTest {

    private static final LocalDate DOMINGO = LocalDate.of(2026, 12, 27);

    @Test
    void compensacionEnDiaDeDescansoSeRechaza() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> SolicitudService.validarNoCaeEnDescanso("compensado", List.of(DOMINGO)));
        assertTrue(e.getMessage().contains("27/12"), e.getMessage());
    }

    @Test
    void permisoEnDiaDeDescansoSeRechaza() {
        assertThrows(IllegalArgumentException.class,
                () -> SolicitudService.validarNoCaeEnDescanso("permiso", List.of(DOMINGO)));
    }

    @Test
    void vacacionesQueIncluyenElDescansoSePermiten() {
        assertDoesNotThrow(() -> SolicitudService.validarNoCaeEnDescanso("vacaciones", List.of(DOMINGO)));
        assertDoesNotThrow(() -> SolicitudService.validarNoCaeEnDescanso("descanso_medico", List.of(DOMINGO)));
        assertDoesNotThrow(() -> SolicitudService.validarNoCaeEnDescanso("licencia", List.of(DOMINGO)));
    }

    @Test
    void compensacionEnDiaLaboralSePermite() {
        assertDoesNotThrow(() -> SolicitudService.validarNoCaeEnDescanso("compensado", List.of()));
    }
}
