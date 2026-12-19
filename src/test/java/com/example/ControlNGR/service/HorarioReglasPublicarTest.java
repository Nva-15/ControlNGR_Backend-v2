package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.Horario;
import com.example.ControlNGR.entity.HorarioSemanal;
import com.example.ControlNGR.entity.HorarioSemanalDetalle;
import com.example.ControlNGR.repository.HorarioRepository;
import com.example.ControlNGR.repository.HorarioSemanalDetalleRepository;
import com.example.ControlNGR.repository.HorarioSemanalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Publicar exige horas en todo día laboral, y una solicitud que no exime del descanso (compensación, permiso)
 * no puede caer en el día de descanso de la persona.
 */
class HorarioReglasPublicarTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 12, 21);

    private HorarioSemanalRepository semanaRepo;
    private HorarioSemanalDetalleRepository detalleRepo;
    private HorarioRepository horarioRepo;
    private HorarioSemanalService servicio;
    private HorarioSemanal semana;

    @BeforeEach
    void preparar() {
        semanaRepo = mock(HorarioSemanalRepository.class);
        detalleRepo = mock(HorarioSemanalDetalleRepository.class);
        horarioRepo = mock(HorarioRepository.class);
        servicio = new HorarioSemanalService();
        ReflectionTestUtils.setField(servicio, "horarioSemanalRepository", semanaRepo);
        ReflectionTestUtils.setField(servicio, "detalleRepository", detalleRepo);
        ReflectionTestUtils.setField(servicio, "horarioRepository", horarioRepo);
        ReflectionTestUtils.setField(servicio, "eventos", mock(org.springframework.context.ApplicationEventPublisher.class));
        ReflectionTestUtils.setField(servicio, "diaFeriadoRepository", mock(com.example.ControlNGR.repository.DiaFeriadoRepository.class));
        ReflectionTestUtils.setField(servicio, "empleadoRepository", mock(com.example.ControlNGR.repository.EmpleadoRepository.class));
        // Publica toda la semana el administrador
        com.example.ControlNGR.security.UsuarioActual usuarioActual = mock(com.example.ControlNGR.security.UsuarioActual.class);
        com.example.ControlNGR.entity.TipoUsuario tipo = new com.example.ControlNGR.entity.TipoUsuario();
        tipo.setCodigo("admin");
        com.example.ControlNGR.entity.Usuario admin = new com.example.ControlNGR.entity.Usuario();
        admin.setTipoUsuario(tipo);
        when(usuarioActual.obtener()).thenReturn(Optional.of(admin));
        when(usuarioActual.requerido()).thenReturn(admin);
        ReflectionTestUtils.setField(servicio, "usuarioActual", usuarioActual);
        AlcanceService alcance = mock(AlcanceService.class);
        when(alcance.vistaHorario(any())).thenReturn(VistaHorario.sistema());
        ReflectionTestUtils.setField(servicio, "alcanceService", alcance);
        semana = new HorarioSemanal(LUNES, LUNES.plusDays(6), null);
        semana.setId(5);
        semana.setEstado("borrador");
        when(semanaRepo.findById(5)).thenReturn(Optional.of(semana));
        when(semanaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(horarioRepo.findByEmpleadoIdAndDiaSemana(anyInt(), anyString())).thenReturn(Optional.empty());
        when(detalleRepo.findByEmpleadoIdAndFecha(anyInt(), any())).thenReturn(Optional.empty());
    }

    private static Empleado empleado(int id, String nombre) {
        Empleado e = new Empleado();
        e.setId(id);
        e.setNombre(nombre);
        e.setActivo(true);
        return e;
    }

    /** Semana completa: seis días laborales (con o sin horas) y el domingo de descanso. */
    private List<HorarioSemanalDetalle> semanaDe(Empleado e, boolean conHoras) {
        List<HorarioSemanalDetalle> dias = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            HorarioSemanalDetalle d = new HorarioSemanalDetalle(semana, e, LUNES.plusDays(i));
            if (i == 6) {
                d.setTipoDia("descanso");
            } else if (conHoras) {
                d.setHoraEntrada(LocalTime.of(8, 0));
                d.setHoraSalida(LocalTime.of(17, 0));
            }
            dias.add(d);
        }
        return dias;
    }

    @Test
    void noSePublicaConDiasLaboralesSinHoras() {
        List<HorarioSemanalDetalle> dias = new ArrayList<>(semanaDe(empleado(1, "Ana"), true));
        dias.addAll(semanaDe(empleado(2, "Beto"), false));
        when(detalleRepo.findByHorarioSemanalId(5)).thenReturn(dias);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> servicio.cambiarEstado(5, "activo"));
        assertTrue(e.getMessage().contains("Beto"), e.getMessage());
        assertFalse(e.getMessage().contains("Ana"), e.getMessage());
        assertEquals("borrador", semana.getEstado());
    }

    @Test
    void conHorasEnTodosLosDiasLaboralesSePublica() {
        when(detalleRepo.findByHorarioSemanalId(5)).thenReturn(semanaDe(empleado(1, "Ana"), true));
        servicio.cambiarEstado(5, "activo");
        assertEquals("activo", semana.getEstado());
    }

    @Test
    void detectaElDiaDeDescansoEnLaSemana() {
        Empleado ana = empleado(1, "Ana");
        HorarioSemanalDetalle domingo = semanaDe(ana, true).get(6);
        when(detalleRepo.findByEmpleadoIdAndFecha(1, LUNES.plusDays(6))).thenReturn(Optional.of(domingo));

        assertEquals(List.of(LUNES.plusDays(6)), servicio.diasDeDescanso(1, LUNES.plusDays(5), LUNES.plusDays(6)));
    }

    @Test
    void sinSemanaCreadaUsaElDescansoDelHorarioBase() {
        Horario base = new Horario();
        base.setDiaSemana("domingo");
        base.setTipoDia("descanso");
        when(horarioRepo.findByEmpleadoIdAndDiaSemana(1, "domingo")).thenReturn(Optional.of(base));

        assertEquals(List.of(LUNES.plusDays(6)), servicio.diasDeDescanso(1, LUNES, LUNES.plusDays(6)));
    }

    @Test
    void diaLaboralNoEsDescanso() {
        Empleado ana = empleado(1, "Ana");
        HorarioSemanalDetalle lunes = semanaDe(ana, true).get(0);
        when(detalleRepo.findByEmpleadoIdAndFecha(1, LUNES)).thenReturn(Optional.of(lunes));

        assertTrue(servicio.diasDeDescanso(1, LUNES, LUNES).isEmpty());
    }

    @Test
    void editarUnDiaSueltoTambienValidaLasHoras() {
        HorarioSemanalDetalle lunes = semanaDe(empleado(1, "Ana"), true).get(0);
        lunes.setId(77);
        when(detalleRepo.findById(77)).thenReturn(Optional.of(lunes));
        when(detalleRepo.findByHorarioSemanalIdAndEmpleadoId(anyInt(), anyInt())).thenReturn(semanaDe(empleado(1, "Ana"), true));
        com.example.ControlNGR.dto.DetalleHorarioDiaDTO datos = new com.example.ControlNGR.dto.DetalleHorarioDiaDTO();
        datos.setHoraEntrada("08:30");
        datos.setHoraSalida("08:00");

        assertThrows(IllegalArgumentException.class, () -> servicio.actualizarDetalle(77, datos));
    }

    private static com.example.ControlNGR.dto.HorarioSemanalRequestDTO rango(LocalDate inicio, LocalDate fin) {
        com.example.ControlNGR.dto.HorarioSemanalRequestDTO r = new com.example.ControlNGR.dto.HorarioSemanalRequestDTO();
        r.setFechaInicio(inicio);
        r.setFechaFin(fin);
        return r;
    }

    @Test
    void laSemanaDebeEmpezarEnLunes() {
        LocalDate miercoles = LUNES.plusDays(2);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> servicio.generarSemana(rango(miercoles, miercoles.plusDays(6))));
        assertTrue(e.getMessage().contains("lunes"), e.getMessage());
    }

    @Test
    void laSemanaDebeTerminarElDomingo() {
        assertThrows(IllegalArgumentException.class, () -> servicio.generarSemana(rango(LUNES, LUNES.plusDays(4))));
        assertThrows(IllegalArgumentException.class, () -> servicio.generarSemana(rango(LUNES, LUNES.plusDays(7))));
    }
}
