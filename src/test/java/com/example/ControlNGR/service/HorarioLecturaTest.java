package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.EmpleadoHorarioSemanalDTO;
import com.example.ControlNGR.dto.HorarioSemanalResponseDTO;
import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.*;
import com.example.ControlNGR.security.UsuarioActual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Cada uno ve en el horario su fila y las de los roles con que trabaja; el responsable, los borradores de su gente. */
class HorarioLecturaTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 12, 21);

    private AlcanceService alcance;
    private UsuarioActual usuarioActual;
    private HorarioSemanalService servicio;
    private HorarioSemanal semana;
    private final List<HorarioSemanalDetalle> filas = new ArrayList<>();
    private int ids = 1;

    @BeforeEach
    void preparar() {
        HorarioSemanalRepository semanaRepo = mock(HorarioSemanalRepository.class);
        HorarioSemanalDetalleRepository detalleRepo = mock(HorarioSemanalDetalleRepository.class);
        alcance = mock(AlcanceService.class);
        usuarioActual = mock(UsuarioActual.class);
        servicio = new HorarioSemanalService();
        ReflectionTestUtils.setField(servicio, "horarioSemanalRepository", semanaRepo);
        ReflectionTestUtils.setField(servicio, "detalleRepository", detalleRepo);
        ReflectionTestUtils.setField(servicio, "diaFeriadoRepository", mock(DiaFeriadoRepository.class));
        ReflectionTestUtils.setField(servicio, "usuarioActual", usuarioActual);
        ReflectionTestUtils.setField(servicio, "alcanceService", alcance);
        semana = new HorarioSemanal(LUNES, LUNES.plusDays(6), null);
        semana.setId(5);
        semana.setEstado("activo");
        when(semanaRepo.findById(5)).thenReturn(Optional.of(semana));
        when(detalleRepo.findByHorarioSemanalIdOrdenado(5)).thenReturn(filas);
        when(detalleRepo.countByHorarioSemanalIdAndPublicadoTrue(5)).thenAnswer(inv ->
                filas.stream().filter(d -> Boolean.TRUE.equals(d.getPublicado())).count());
    }

    private Empleado persona(String rol, String nombre, boolean publicada) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(rol);
        Usuario u = new Usuario();
        u.setTipoUsuario(t);
        Empleado e = new Empleado();
        e.setId(ids++);
        e.setNombre(nombre);
        e.setActivo(true);
        e.setUsuario(u);
        u.setEmpleado(e);
        for (int i = 0; i < 7; i++) {
            HorarioSemanalDetalle d = new HorarioSemanalDetalle(semana, e, LUNES.plusDays(i));
            if (publicada) d.publicar(null, LUNES.atStartOfDay());
            filas.add(d);
        }
        return e;
    }

    private void como(VistaHorario vista) {
        Usuario u = new Usuario();
        when(usuarioActual.obtener()).thenReturn(Optional.of(u));
        when(alcance.vistaHorario(u)).thenReturn(vista);
    }

    private static List<String> nombres(HorarioSemanalResponseDTO dto) {
        return dto.getEmpleados().stream().map(EmpleadoHorarioSemanalDTO::getEmpleadoNombre).sorted().toList();
    }

    private static EmpleadoHorarioSemanalDTO de(HorarioSemanalResponseDTO dto, String nombre) {
        return dto.getEmpleados().stream().filter(e -> e.getEmpleadoNombre().equals(nombre)).findFirst().orElseThrow();
    }

    @Test
    void tecnicoVeSuFilaYLasQueVe() {
        Empleado eli = persona("tecnico", "Eli", true);
        persona("noc", "Nora", true);
        persona("noc", "Nico", false);
        persona("bo", "Bruno", true);
        persona("asistente", "Ana", true);
        como(new VistaHorario(false, false, eli.getId(), "tecnico", false, Set.of(),
                Set.of("tecnico", "hd", "noc", "bo")));
        HorarioSemanalResponseDTO dto = servicio.obtenerPorId(5);
        assertEquals(List.of("Bruno", "Eli", "Nora"), nombres(dto));
        assertFalse(de(dto, "Eli").isEditable());
        assertTrue(de(dto, "Eli").isPublicado());
        assertEquals(0, dto.getPorPublicar());
        assertFalse(dto.isPuedeCambiarEstado());
    }

    @Test
    void personalNoVeLosDiasSinPublicarDeSuArea() {
        Empleado eli = persona("tecnico", "Eli", true);
        Empleado nora = persona("noc", "Nora", true);
        filas.stream().filter(d -> d.getEmpleado() == nora).skip(3).forEach(HorarioSemanalDetalle::despublicar);
        como(new VistaHorario(false, false, eli.getId(), "tecnico", false, Set.of(), Set.of("noc")));
        HorarioSemanalResponseDTO dto = servicio.obtenerPorId(5);
        assertEquals(3, de(dto, "Nora").getDias().size());
        assertTrue(de(dto, "Nora").getDias().values().stream().allMatch(d -> Boolean.TRUE.equals(d.getPublicado())));
    }

    @Test
    void supervisorVeBorradoresDeSuLinea() {
        Empleado joel = persona("supervisor", "Joel", false);
        persona("tecnico", "Eli", false);
        persona("supervisor", "Rosa", false);
        como(new VistaHorario(false, false, joel.getId(), "supervisor", false, Set.of("tecnico", "hd", "noc", "bo"), Set.of()));
        HorarioSemanalResponseDTO dto = servicio.obtenerPorId(5);
        assertEquals(List.of("Eli"), nombres(dto));
        assertTrue(de(dto, "Eli").isEditable());
        assertFalse(de(dto, "Eli").isPublicado());
        assertEquals(7, de(dto, "Eli").getDias().size());
    }

    @Test
    void gerenteVeTodo() {
        persona("director", "Rafael", false);
        persona("tecnico", "Eli", false);
        como(new VistaHorario(false, true, 99, "gerente", false, Set.of("tecnico"), Set.of()));
        HorarioSemanalResponseDTO dto = servicio.obtenerPorId(5);
        assertEquals(List.of("Eli", "Rafael"), nombres(dto));
        assertFalse(de(dto, "Rafael").isEditable());
        assertTrue(dto.isPuedeCambiarEstado());
        assertTrue(dto.isPuedeEliminar(), "sin filas publicadas");
    }

    @Test
    void porPublicarCuentaSoloEditables() {
        Empleado joel = persona("supervisor", "Joel", false);
        persona("tecnico", "Eli", false);
        persona("tecnico", "Beto", true);
        persona("asistente", "Ana", false);
        como(new VistaHorario(false, false, joel.getId(), "supervisor", false, Set.of("tecnico"), Set.of()));
        HorarioSemanalResponseDTO dto = servicio.obtenerPorId(5);
        assertEquals(1, dto.getPorPublicar());
        assertFalse(dto.isPuedeEliminar());
    }

    @Test
    void sinUsuarioVeTodo() {
        persona("director", "Rafael", false);
        persona("tecnico", "Eli", true);
        when(usuarioActual.obtener()).thenReturn(Optional.empty());
        assertEquals(List.of("Eli", "Rafael"), nombres(servicio.obtenerPorId(5)));
    }
}
