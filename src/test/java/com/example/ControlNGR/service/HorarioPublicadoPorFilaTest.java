package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.HorarioSemanalDTO;
import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.*;
import com.example.ControlNGR.security.UsuarioActual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** La publicación del horario se guarda por fila (persona y día), no por semana. */
class HorarioPublicadoPorFilaTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 12, 21);

    private HorarioSemanalRepository semanaRepo;
    private HorarioSemanalDetalleRepository detalleRepo;
    private EmpleadoRepository empleadoRepo;
    private HorarioSemanalService servicio;
    private HorarioSemanal semana;
    private Usuario admin;

    @BeforeEach
    void preparar() {
        semanaRepo = mock(HorarioSemanalRepository.class);
        detalleRepo = mock(HorarioSemanalDetalleRepository.class);
        empleadoRepo = mock(EmpleadoRepository.class);
        HorarioRepository horarioRepo = mock(HorarioRepository.class);
        UsuarioActual usuarioActual = mock(UsuarioActual.class);
        servicio = new HorarioSemanalService();
        ReflectionTestUtils.setField(servicio, "horarioSemanalRepository", semanaRepo);
        ReflectionTestUtils.setField(servicio, "detalleRepository", detalleRepo);
        ReflectionTestUtils.setField(servicio, "horarioRepository", horarioRepo);
        ReflectionTestUtils.setField(servicio, "eventos", mock(org.springframework.context.ApplicationEventPublisher.class));
        ReflectionTestUtils.setField(servicio, "diaFeriadoRepository", mock(DiaFeriadoRepository.class));
        ReflectionTestUtils.setField(servicio, "empleadoRepository", empleadoRepo);
        ReflectionTestUtils.setField(servicio, "usuarioActual", usuarioActual);
        AlcanceService alcance = mock(AlcanceService.class);
        when(alcance.vistaHorario(any())).thenReturn(VistaHorario.sistema());
        ReflectionTestUtils.setField(servicio, "alcanceService", alcance);
        TipoUsuario tipo = new TipoUsuario();
        tipo.setCodigo("admin");
        admin = new Usuario();
        admin.setTipoUsuario(tipo);
        when(usuarioActual.obtener()).thenReturn(Optional.of(admin));
        when(usuarioActual.requerido()).thenReturn(admin);
        semana = new HorarioSemanal(LUNES, LUNES.plusDays(6), null);
        semana.setId(5);
        semana.setEstado("borrador");
        when(semanaRepo.findById(5)).thenReturn(Optional.of(semana));
        when(semanaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(horarioRepo.findByEmpleadoIdAndDiaSemana(anyInt(), anyString())).thenReturn(Optional.empty());
    }

    private static Empleado empleado(int id) {
        Empleado e = new Empleado();
        e.setId(id);
        e.setNombre("Persona " + id);
        e.setActivo(true);
        return e;
    }

    /** Seis días laborales con horas y el domingo de descanso. */
    private List<HorarioSemanalDetalle> semanaDe(Empleado e) {
        List<HorarioSemanalDetalle> dias = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            HorarioSemanalDetalle d = new HorarioSemanalDetalle(semana, e, LUNES.plusDays(i));
            if (i == 6) d.setTipoDia("descanso");
            else { d.setHoraEntrada(LocalTime.of(8, 0)); d.setHoraSalida(LocalTime.of(17, 0)); }
            dias.add(d);
        }
        return dias;
    }

    private Solicitud solicitudDeDosDias(Empleado e) {
        Solicitud s = new Solicitud();
        s.setEmpleado(e);
        s.setFechaInicio(LUNES);
        s.setFechaFin(LUNES.plusDays(1));
        return s;
    }

    @Test
    void todosLosDiasPublicadosMiraLaFila() {
        Empleado e = empleado(8);
        List<HorarioSemanalDetalle> dias = semanaDe(e);
        dias.get(0).publicar(admin, LUNES.atStartOfDay());
        dias.get(1).publicar(admin, LUNES.atStartOfDay());
        when(detalleRepo.findByEmpleadoIdAndFecha(eq(8), any())).thenAnswer(inv ->
                dias.stream().filter(d -> d.getFecha().equals(inv.getArgument(1))).findFirst());
        // Semana en borrador, pero las filas de la solicitud están publicadas
        assertTrue(servicio.todosLosDiasPublicados(solicitudDeDosDias(e)));

        // Semana "activa", pero una de las filas no está publicada
        semana.setEstado("activo");
        dias.get(1).despublicar();
        assertFalse(servicio.todosLosDiasPublicados(solicitudDeDosDias(e)));
    }

    @Test
    void cambiarEstadoActivoPublicaTodasLasFilas() {
        List<HorarioSemanalDetalle> dias = new ArrayList<>(semanaDe(empleado(8)));
        dias.addAll(semanaDe(empleado(3)));
        when(detalleRepo.findByHorarioSemanalId(5)).thenReturn(dias);
        servicio.cambiarEstado(5, "activo");
        assertTrue(dias.stream().allMatch(d -> Boolean.TRUE.equals(d.getPublicado())));
        assertTrue(dias.stream().allMatch(d -> d.getPublicadoPor() == admin && d.getPublicadoEn() != null));
        assertEquals("activo", semana.getEstado());
    }

    @Test
    void cambiarEstadoBorradorDespublicaTodas() {
        List<HorarioSemanalDetalle> dias = semanaDe(empleado(8));
        dias.forEach(d -> d.publicar(admin, LUNES.atStartOfDay()));
        semana.setEstado("activo");
        when(detalleRepo.findByHorarioSemanalId(5)).thenReturn(dias);
        servicio.cambiarEstado(5, "borrador");
        assertTrue(dias.stream().noneMatch(d -> Boolean.TRUE.equals(d.getPublicado())));
        assertTrue(dias.stream().allMatch(d -> d.getPublicadoPor() == null && d.getPublicadoEn() == null));
        assertEquals("borrador", semana.getEstado());
    }

    @Test
    void estadoDerivado() {
        when(detalleRepo.countByHorarioSemanalIdAndPublicadoTrue(5)).thenReturn(1L);
        servicio.actualizarEstadoDerivado(semana);
        assertEquals("activo", semana.getEstado());

        when(detalleRepo.countByHorarioSemanalIdAndPublicadoTrue(5)).thenReturn(0L);
        servicio.actualizarEstadoDerivado(semana);
        assertEquals("borrador", semana.getEstado());

        semana.setEstado("historico");
        when(detalleRepo.countByHorarioSemanalIdAndPublicadoTrue(5)).thenReturn(1L);
        servicio.actualizarEstadoDerivado(semana);
        assertEquals("historico", semana.getEstado());
    }

    @Test
    void miHorarioSoloFilasPublicadas() {
        Empleado e = empleado(8);
        List<HorarioSemanalDetalle> dias = semanaDe(e);
        for (int i = 0; i < 3; i++) dias.get(i).publicar(admin, LUNES.atStartOfDay());
        when(semanaRepo.findByFechaContenida(any())).thenReturn(Optional.of(semana));
        when(semanaRepo.findActivoByFechaContenida(any())).thenReturn(Optional.empty());
        when(empleadoRepo.findById(8)).thenReturn(Optional.of(e));
        when(detalleRepo.findByHorarioSemanalIdAndEmpleadoId(5, 8)).thenReturn(dias);
        HorarioSemanalDTO dto = servicio.obtenerMiHorarioVigente(8);
        assertNotNull(dto);
        assertEquals(3, dto.getHorariosSemana().values().stream().filter(Objects::nonNull).count());

        dias.forEach(HorarioSemanalDetalle::despublicar);
        assertNull(servicio.obtenerMiHorarioVigente(8));
    }
}
