package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.DetalleHorarioDiaDTO;
import com.example.ControlNGR.dto.HorarioSemanalRequestDTO;
import com.example.ControlNGR.dto.HorarioSemanalResponseDTO;
import com.example.ControlNGR.dto.TurnoSemanaDTO;
import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.*;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.UsuarioActual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Cada responsable edita y publica solo las filas de su gente. */
class HorarioPublicarAreaTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 12, 21);

    private HorarioSemanalRepository semanaRepo;
    private HorarioSemanalDetalleRepository detalleRepo;
    private EmpleadoRepository empleadoRepo;
    private ReglaAprobacionRepository aprobacionRepo;
    private AvisoEmpleadoService avisos;
    private ApplicationEventPublisher eventos;
    private AlcanceService alcance;
    private UsuarioActual usuarioActual;
    private HorarioSemanalService servicio;
    private HorarioSemanal semana;
    private final List<HorarioSemanalDetalle> filas = new ArrayList<>();
    private int ids = 1;

    @BeforeEach
    void preparar() {
        semanaRepo = mock(HorarioSemanalRepository.class);
        detalleRepo = mock(HorarioSemanalDetalleRepository.class);
        empleadoRepo = mock(EmpleadoRepository.class);
        aprobacionRepo = mock(ReglaAprobacionRepository.class);
        avisos = mock(AvisoEmpleadoService.class);
        eventos = mock(ApplicationEventPublisher.class);
        alcance = mock(AlcanceService.class);
        usuarioActual = mock(UsuarioActual.class);
        HorarioRepository horarioRepo = mock(HorarioRepository.class);
        servicio = new HorarioSemanalService();
        ReflectionTestUtils.setField(servicio, "horarioSemanalRepository", semanaRepo);
        ReflectionTestUtils.setField(servicio, "detalleRepository", detalleRepo);
        ReflectionTestUtils.setField(servicio, "horarioRepository", horarioRepo);
        ReflectionTestUtils.setField(servicio, "eventos", eventos);
        ReflectionTestUtils.setField(servicio, "diaFeriadoRepository", mock(DiaFeriadoRepository.class));
        ReflectionTestUtils.setField(servicio, "empleadoRepository", empleadoRepo);
        ReflectionTestUtils.setField(servicio, "usuarioActual", usuarioActual);
        ReflectionTestUtils.setField(servicio, "alcanceService", alcance);
        ReflectionTestUtils.setField(servicio, "reglaAprobacionRepository", aprobacionRepo);
        ReflectionTestUtils.setField(servicio, "avisoEmpleadoService", avisos);
        ReflectionTestUtils.setField(servicio, "funcionTurnoService", mock(FuncionTurnoService.class));
        ReflectionTestUtils.setField(servicio, "aprobacionAutomaticaRepository", mock(AprobacionAutomaticaRepository.class));
        semana = new HorarioSemanal(LUNES, LUNES.plusDays(6), null);
        semana.setId(5);
        semana.setNombre("Semana 21/12");
        semana.setEstado("borrador");
        when(semanaRepo.findById(5)).thenReturn(Optional.of(semana));
        when(semanaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(horarioRepo.findByEmpleadoIdAndDiaSemana(anyInt(), anyString())).thenReturn(Optional.empty());
        when(detalleRepo.findByHorarioSemanalId(5)).thenReturn(filas);
        when(detalleRepo.findByHorarioSemanalIdAndEmpleadoId(eq(5), anyInt())).thenAnswer(inv ->
                filas.stream().filter(d -> d.getEmpleado().getId().equals(inv.getArgument(1))).toList());
        when(detalleRepo.findById(anyInt())).thenAnswer(inv ->
                filas.stream().filter(d -> Objects.equals(d.getId(), inv.getArgument(0))).findFirst());
        when(detalleRepo.findAllById(any())).thenAnswer(inv -> {
            List<Integer> buscados = new ArrayList<>();
            inv.<Iterable<Integer>>getArgument(0).forEach(buscados::add);
            return filas.stream().filter(d -> buscados.contains(d.getId())).toList();
        });
        when(detalleRepo.countByHorarioSemanalIdAndPublicadoTrue(5)).thenAnswer(inv ->
                filas.stream().filter(d -> Boolean.TRUE.equals(d.getPublicado())).count());
    }

    private Empleado empleado(String rol, String nombre) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(rol);
        t.setNombre(rol.substring(0, 1).toUpperCase() + rol.substring(1));
        Usuario u = new Usuario();
        u.setTipoUsuario(t);
        Empleado e = new Empleado();
        e.setId(ids++);
        e.setNombre(nombre);
        e.setActivo(true);
        e.setUsuario(u);
        u.setEmpleado(e);
        when(empleadoRepo.findById(e.getId())).thenReturn(Optional.of(e));
        return e;
    }

    /** El usuario actual es este empleado, con lo que gestiona y la casilla "propio rol". */
    private Usuario comoUsuario(Empleado e, Set<String> gestiona) {
        Usuario u = e.getUsuario();
        when(usuarioActual.obtener()).thenReturn(Optional.of(u));
        when(usuarioActual.requerido()).thenReturn(u);
        when(alcance.vistaHorario(u)).thenReturn(new VistaHorario(false, false, e.getId(), e.getRol(),
                Boolean.TRUE.equals(e.getGestionaPropioRol()), gestiona, Set.of()));
        return u;
    }

    /** Semana de la persona: seis días con horas y el domingo de descanso (o sin descanso). */
    private List<HorarioSemanalDetalle> semanaDe(Empleado e, boolean conDescanso, LocalDate inicio) {
        List<HorarioSemanalDetalle> dias = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            HorarioSemanalDetalle d = new HorarioSemanalDetalle(semana, e, inicio.plusDays(i));
            d.setId(1000 + filas.size() + dias.size());
            if (i == 6 && conDescanso) d.setTipoDia("descanso");
            else { d.setHoraEntrada(LocalTime.of(8, 0)); d.setHoraSalida(LocalTime.of(17, 0)); }
            dias.add(d);
        }
        filas.addAll(dias);
        return dias;
    }

    private static boolean publicada(List<HorarioSemanalDetalle> dias) {
        return dias.stream().allMatch(d -> Boolean.TRUE.equals(d.getPublicado()));
    }

    private static boolean sinPublicar(List<HorarioSemanalDetalle> dias) {
        return dias.stream().noneMatch(d -> Boolean.TRUE.equals(d.getPublicado()));
    }

    @Test
    void supervisorPublicaSoloSusFilas() {
        Empleado supervisor = empleado("supervisor", "Joel");
        List<HorarioSemanalDetalle> tecnico = semanaDe(empleado("tecnico", "Eli"), true, LUNES);
        List<HorarioSemanalDetalle> propio = semanaDe(supervisor, true, LUNES);
        Usuario u = comoUsuario(supervisor, Set.of("tecnico", "hd", "noc", "bo"));
        servicio.publicarArea(5);
        assertTrue(publicada(tecnico));
        assertTrue(tecnico.stream().allMatch(d -> d.getPublicadoPor() == u));
        assertTrue(sinPublicar(propio));
        assertEquals("activo", semana.getEstado());
    }

    @Test
    void publicarValidaSoloSuArea() {
        Empleado supervisor = empleado("supervisor", "Joel");
        semanaDe(empleado("tecnico", "Eli"), true, LUNES);
        semanaDe(empleado("asistente", "Ana"), false, LUNES); // fuera de su alcance y sin descanso
        comoUsuario(supervisor, Set.of("tecnico"));
        assertDoesNotThrow(() -> servicio.publicarArea(5));

        semanaDe(empleado("tecnico", "Beto"), false, LUNES); // de su área y sin descanso
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> servicio.publicarArea(5));
        assertTrue(e.getMessage().contains("falta el día de descanso de Beto"), e.getMessage());
    }

    @Test
    void publicarSinFilasPropias() {
        Empleado supervisor = empleado("supervisor", "Joel");
        semanaDe(empleado("asistente", "Ana"), true, LUNES);
        comoUsuario(supervisor, Set.of("tecnico"));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> servicio.publicarArea(5));
        assertEquals("No hay horarios de su área por publicar en esta semana", e.getMessage());
    }

    @Test
    void publicarDisparaEventoPublicada() {
        Empleado supervisor = empleado("supervisor", "Joel");
        semanaDe(empleado("tecnico", "Eli"), true, LUNES);
        comoUsuario(supervisor, Set.of("tecnico"));
        servicio.publicarArea(5);
        verify(eventos).publishEvent(argThat((Object ev) -> ev instanceof HorarioSemanalEvento h
                && h.tipo() == HorarioSemanalEvento.Tipo.PUBLICADA && h.semanaId() == 5));
    }

    @Test
    void despublicarSoloDesdeHoy() {
        LocalDate hoy = LocalDate.now(ZoneId.of("America/Lima"));
        Empleado supervisor = empleado("supervisor", "Joel");
        List<HorarioSemanalDetalle> dias = semanaDe(empleado("tecnico", "Eli"), true, hoy.minusDays(2));
        dias.forEach(d -> d.publicar(null, hoy.atStartOfDay()));
        comoUsuario(supervisor, Set.of("tecnico"));
        servicio.despublicarArea(5);
        assertTrue(publicada(dias.subList(0, 2)), "los días pasados siguen publicados");
        assertTrue(sinPublicar(dias.subList(2, 7)));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> servicio.despublicarArea(5));
        assertEquals("No hay horarios de su área publicados desde hoy en esta semana", e.getMessage());
    }

    @Test
    void editarFilaAjenaDa403() {
        Empleado supervisor = empleado("supervisor", "Joel");
        List<HorarioSemanalDetalle> jefe = semanaDe(empleado("jefe", "Jose Carlos"), true, LUNES);
        comoUsuario(supervisor, Set.of("tecnico"));
        DetalleHorarioDiaDTO datos = new DetalleHorarioDiaDTO();
        datos.setHoraEntrada("09:00");
        AccesoDenegadoException e = assertThrows(AccesoDenegadoException.class,
                () -> servicio.actualizarDetalle(jefe.get(0).getId(), datos));
        assertEquals("No puede modificar el horario de Jose Carlos: no está a su cargo", e.getMessage());
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.actualizarMultiplesDetalles(List.of(jefe.get(0).getId()), datos));
        TurnoSemanaDTO turnos = new TurnoSemanaDTO(List.of(new TurnoSemanaDTO.Dia(LUNES.toString(), "descanso",
                null, null, null, null, null, null)), false);
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.actualizarSemanaEmpleado(5, jefe.get(0).getEmpleado().getId(), turnos));
    }

    @Test
    void editarRegistraQuienYCuando() {
        Empleado supervisor = empleado("supervisor", "Joel");
        List<HorarioSemanalDetalle> tecnico = semanaDe(empleado("tecnico", "Eli"), true, LUNES);
        Usuario u = comoUsuario(supervisor, Set.of("tecnico"));
        DetalleHorarioDiaDTO datos = new DetalleHorarioDiaDTO();
        datos.setHoraEntrada("09:00");
        servicio.actualizarDetalle(tecnico.get(0).getId(), datos);
        assertSame(u, tecnico.get(0).getModificadoPor());
        assertNotNull(tecnico.get(0).getModificadoEn());
    }

    @Test
    void propioRolEditaYAvisa() {
        Empleado jefe = empleado("jefe", "Jose Carlos");
        Empleado supervisor = empleado("supervisor", "Joel");
        Empleado otro = empleado("supervisor", "Rosa");
        List<HorarioSemanalDetalle> filasOtro = semanaDe(otro, true, LUNES);
        when(aprobacionRepo.rolesAprobadores("supervisor")).thenReturn(List.of("jefe"));
        when(empleadoRepo.findActivosPorRoles(List.of("jefe"))).thenReturn(List.of(jefe));

        // Sin la casilla: no puede
        comoUsuario(supervisor, Set.of("tecnico"));
        assertThrows(IllegalStateException.class, () -> servicio.publicarArea(5));

        supervisor.setGestionaPropioRol(true);
        comoUsuario(supervisor, Set.of("tecnico"));
        servicio.publicarArea(5);
        assertTrue(publicada(filasOtro));
        verify(avisos).avisar(eq(jefe), isNull(), eq("Horario publicado"),
                eq("Joel publicó el horario de Supervisor para la semana Semana 21/12."));
    }

    @Test
    void eliminarConFilasPublicadasFalla() {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo("gerente");
        Usuario gerente = new Usuario();
        gerente.setTipoUsuario(t);
        when(usuarioActual.obtener()).thenReturn(Optional.of(gerente));
        List<HorarioSemanalDetalle> dias = semanaDe(empleado("tecnico", "Eli"), true, LUNES);
        dias.get(0).publicar(null, LUNES.atStartOfDay());
        semana.setEstado("activo");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> servicio.eliminarSemana(5));
        assertEquals("No se puede eliminar: hay horarios publicados en esta semana. Despublíquelos primero.", e.getMessage());

        dias.get(0).despublicar();
        servicio.eliminarSemana(5);
        verify(semanaRepo).delete(semana);
    }

    @Test
    void eliminarSoloGerencia() {
        comoUsuario(empleado("supervisor", "Joel"), Set.of("tecnico"));
        assertThrows(AccesoDenegadoException.class, () -> servicio.eliminarSemana(5));
        verify(semanaRepo, never()).delete(any());
    }

    @Test
    void cambiarEstadoSoloGerencia() {
        comoUsuario(empleado("jefe", "Jose Carlos"), Set.of("supervisor", "tecnico"));
        AccesoDenegadoException e = assertThrows(AccesoDenegadoException.class, () -> servicio.cambiarEstado(5, "activo"));
        assertEquals("Solo la gerencia cambia el estado de toda la semana: use Publicar mi área", e.getMessage());
    }

    @Test
    void generarSemanaExistenteDevuelveLaMisma() {
        comoUsuario(empleado("supervisor", "Joel"), Set.of("tecnico"));
        when(semanaRepo.findByFechaInicioAndFechaFin(LUNES, LUNES.plusDays(6))).thenReturn(Optional.of(semana));
        HorarioSemanalRequestDTO req = new HorarioSemanalRequestDTO();
        req.setFechaInicio(LUNES);
        req.setFechaFin(LUNES.plusDays(6));
        HorarioSemanalResponseDTO dto = servicio.generarSemana(req);
        assertTrue(dto.isExistente());
        assertEquals(5, dto.getId());
        assertTrue(dto.getAvisos().contains("La semana ya existía: se abrió la existente."));
        verify(semanaRepo, never()).save(any());
    }

    @Test
    void validarPuedeEditarRechazaAjeno() {
        comoUsuario(empleado("supervisor", "Joel"), Set.of("tecnico"));
        assertThrows(AccesoDenegadoException.class, () -> servicio.validarPuedeEditar(empleado("jefe", "Jose Carlos")));
        assertDoesNotThrow(() -> servicio.validarPuedeEditar(empleado("tecnico", "Eli")));
    }
}
