package com.example.ControlNGR.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** La salida no se marca en el mismo minuto de la entrada (evita el doble toque por error). */
class SalidaMinimaTest {

    private static final LocalDateTime ENTRADA = LocalDateTime.of(2026, 12, 21, 8, 0, 0);

    @Test
    void salidaInmediataSeRechaza() {
        assertThrows(IllegalStateException.class, () -> AsistenciaService.validarSalida(ENTRADA, ENTRADA.plusSeconds(1)));
        assertThrows(IllegalStateException.class, () -> AsistenciaService.validarSalida(ENTRADA, ENTRADA.plusSeconds(59)));
    }

    @Test
    void desdeUnMinutoSePermite() {
        assertDoesNotThrow(() -> AsistenciaService.validarSalida(ENTRADA, ENTRADA.plusMinutes(1)));
        assertDoesNotThrow(() -> AsistenciaService.validarSalida(ENTRADA, ENTRADA.plusHours(9)));
    }

    @Test
    void turnoQueCruzaLaMedianocheSePermite() {
        LocalDateTime noche = LocalDateTime.of(2026, 12, 21, 22, 0);
        assertDoesNotThrow(() -> AsistenciaService.validarSalida(noche, noche.plusHours(8)));
    }
}
