package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.TurnoSemanaDTO;
import com.example.ControlNGR.dto.TurnoSemanaDTO.Dia;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Horas de un turno: duración razonable (puede cruzar la medianoche) y refrigerio dentro del turno. */
class TurnoHorasTest {

    private static LocalTime h(int hora, int min) {
        return LocalTime.of(hora, min);
    }

    private static void validar(String turno, LocalTime entrada, LocalTime salida, LocalTime almIni, LocalTime almFin) {
        new TurnoSemanaDTO(List.of(new Dia("lunes", "normal", turno, entrada, salida, almIni, almFin, List.of())), false).validar();
    }

    @Test
    void turnoNormalConRefrigerioDentroEsValido() {
        assertDoesNotThrow(() -> validar("manana", h(8, 0), h(17, 0), h(13, 0), h(14, 0)));
    }

    @Test
    void turnoQueCruzaLaMedianocheEsValido() {
        assertDoesNotThrow(() -> validar("tarde", h(21, 0), h(6, 0), null, null));
        assertDoesNotThrow(() -> validar("manana", h(22, 0), h(7, 0), h(2, 0), h(3, 0)));
    }

    @Test
    void turnoDeMasDeDieciseisHorasSeRechaza() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> validar("manana", h(8, 30), h(8, 0), null, null));
        assertTrue(e.getMessage().contains("16"), e.getMessage());
        assertDoesNotThrow(() -> validar("manana", h(6, 0), h(22, 0), null, null));
    }

    @Test
    void refrigerioFueraDelTurnoSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> validar("manana", h(8, 0), h(17, 0), h(18, 0), h(19, 0)));
        assertThrows(IllegalArgumentException.class, () -> validar("manana", h(8, 0), h(17, 0), h(7, 30), h(8, 30)));
        assertThrows(IllegalArgumentException.class, () -> validar("manana", h(8, 0), h(17, 0), h(16, 30), h(17, 30)));
    }

    @Test
    void refrigerioQueOcupaTodoElTurnoSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> validar("manana", h(8, 0), h(12, 0), h(8, 0), h(12, 0)));
    }
}
