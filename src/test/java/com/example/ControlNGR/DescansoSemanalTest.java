package com.example.ControlNGR;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.example.ControlNGR.dto.TurnoSemanaDTO;

/** Regla del descanso semanal: uno obligatorio; solo lo eximen vacaciones, descanso médico o licencia. */
class DescansoSemanalTest {

    private static List<String> semana(String... otros) {
        List<String> dias = new java.util.ArrayList<>(Collections.nCopies(7 - otros.length, "normal"));
        dias.addAll(List.of(otros));
        return dias;
    }

    @Test
    void sieteDiasDeTrabajoFaltaDescanso() {
        assertTrue(TurnoSemanaDTO.faltaDescanso(semana()));
    }

    @Test
    void conUnDescansoEstaCompleta() {
        assertFalse(TurnoSemanaDTO.faltaDescanso(semana("descanso")));
    }

    @Test
    void compensadoPermisoYFeriadoNoReemplazanElDescanso() {
        assertTrue(TurnoSemanaDTO.faltaDescanso(semana("compensado")));
        assertTrue(TurnoSemanaDTO.faltaDescanso(semana("permiso")));
        assertTrue(TurnoSemanaDTO.faltaDescanso(semana("descanso_feriado")));
        assertFalse(TurnoSemanaDTO.faltaDescanso(semana("compensado", "descanso")));
    }

    @Test
    void vacacionesDescansoMedicoYLicenciaEximen() {
        assertFalse(TurnoSemanaDTO.faltaDescanso(semana("vacaciones")));
        assertFalse(TurnoSemanaDTO.faltaDescanso(semana("descanso_medico")));
        assertFalse(TurnoSemanaDTO.faltaDescanso(semana("licencia")));
    }

    @Test
    void semanaIncompletaNoSeExige() {
        assertFalse(TurnoSemanaDTO.faltaDescanso(Collections.nCopies(4, "normal")));
    }
}
