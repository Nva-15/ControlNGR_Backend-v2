package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.TurnoSemanaDTO;
import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.repository.EmpleadoRepository;
import com.example.ControlNGR.repository.HorarioRepository;
import com.example.ControlNGR.security.AccesoDenegadoException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** El horario base de una persona solo lo cambia quien edita su horario. */
class HorarioBasePermisoTest {

    @Test
    void baseAjenaDa403() {
        EmpleadoRepository empleados = mock(EmpleadoRepository.class);
        HorarioRepository horarios = mock(HorarioRepository.class);
        HorarioSemanalService semanal = mock(HorarioSemanalService.class);
        Empleado jefe = new Empleado();
        jefe.setId(2);
        when(empleados.findById(2)).thenReturn(Optional.of(jefe));
        doThrow(new AccesoDenegadoException("No puede modificar el horario de Jose Carlos: no está a su cargo"))
                .when(semanal).validarPuedeEditar(jefe);
        HorarioService servicio = new HorarioService();
        ReflectionTestUtils.setField(servicio, "empleadoRepository", empleados);
        ReflectionTestUtils.setField(servicio, "horarioRepository", horarios);
        ReflectionTestUtils.setField(servicio, "horarioSemanalService", semanal);
        TurnoSemanaDTO turnos = new TurnoSemanaDTO(List.of(new TurnoSemanaDTO.Dia("lunes", "descanso",
                null, null, null, null, null, null)), false);
        assertThrows(AccesoDenegadoException.class, () -> servicio.guardarHorarioBase(2, turnos));
        assertThrows(AccesoDenegadoException.class, () -> servicio.eliminarHorariosPorEmpleado(2));
        verify(horarios, never()).save(any());
        verify(horarios, never()).deleteAll(any());
    }
}
