package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.EmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAlcanceRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.security.UsuarioActual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Validaciones al configurar reglas de alcance y excepciones por persona (solo admin). */
class AlcanceAdminServiceTest {

    private ReglaAlcanceRepository reglas;
    private AlcanceEmpleadoRepository excepciones;
    private TipoUsuarioRepository tipos;
    private EmpleadoRepository empleados;
    private UsuarioActual usuarioActual;
    private AlcanceAdminService servicio;

    @BeforeEach
    void preparar() {
        reglas = mock(ReglaAlcanceRepository.class);
        excepciones = mock(AlcanceEmpleadoRepository.class);
        tipos = mock(TipoUsuarioRepository.class);
        empleados = mock(EmpleadoRepository.class);
        usuarioActual = mock(UsuarioActual.class);
        AlcanceService alcance = mock(AlcanceService.class);
        java.util.Map<String, Integer> nivel = java.util.Map.of("gerente", 90, "jefe", 80, "supervisor", 60, "noc", 10, "asistente", 10);
        when(alcance.permitidoPorLimite(any(), any())).thenAnswer(i -> !"admin".equals(i.getArgument(1))
                && nivel.getOrDefault(i.<String>getArgument(1), 0) < nivel.getOrDefault(i.<String>getArgument(0), 0));
        servicio = new AlcanceAdminService(reglas, excepciones, tipos, empleados, usuarioActual, alcance);
        rol(1, "admin", true);
        rol(3, "gerente", false);
        rol(4, "jefe", false);
        rol(5, "supervisor", false);
        rol(9, "noc", false);
        rol(11, "asistente", false);
        when(reglas.save(any())).thenAnswer(i -> i.getArgument(0));
        when(excepciones.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private void rol(int id, String codigo, boolean sistema) {
        TipoUsuario t = new TipoUsuario();
        t.setId(id);
        t.setCodigo(codigo);
        t.setNombre(codigo);
        t.setEsSistema(sistema);
        when(tipos.findById(id)).thenReturn(Optional.of(t));
    }

    private Empleado empleado(int id, int rolId) {
        Empleado e = new Empleado();
        e.setId(id);
        e.setNombre("Persona " + id);
        Usuario u = new Usuario();
        u.setTipoUsuario(tipos.findById(rolId).orElseThrow());
        e.setUsuario(u);
        when(empleados.findById(id)).thenReturn(Optional.of(e));
        return e;
    }

    private static void error(String mensaje, Runnable accion) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, accion::run);
        assertTrue(ex.getMessage().contains(mensaje), ex.getMessage());
    }

    @Test
    void creaReglaVeValida() {
        servicio.crearRegla(9, 11, "VE");
        ArgumentCaptor<ReglaAlcance> c = ArgumentCaptor.forClass(ReglaAlcance.class);
        verify(reglas).save(c.capture());
        assertEquals("noc", c.getValue().getResponsable().getCodigo());
        assertEquals("asistente", c.getValue().getRolACargo().getCodigo());
        assertEquals(PermisoAlcance.VE, c.getValue().getPermiso());
    }

    @Test
    void reglaGestionaYaNoSeCrea() {
        error("¿Quién está a cargo de quién?", () -> servicio.crearRegla(5, 11, "GESTIONA"));
    }

    @Test
    void rolDeSistemaRechazado() {
        error("El administrador no participa en el alcance", () -> servicio.crearRegla(5, 1, "VE"));
    }

    @Test
    void reglaDuplicadaRechazada() {
        when(reglas.existsByResponsableIdAndRolACargoIdAndPermiso(9, 11, PermisoAlcance.VE)).thenReturn(true);
        error("La regla ya existe", () -> servicio.crearRegla(9, 11, "VE"));
    }

    @Test
    void permisoInvalidoRechazado() {
        error("Permiso no válido", () -> servicio.crearRegla(5, 9, "TODO"));
    }

    @Test
    void creaExcepcionGuardaAutor() {
        empleado(3, 5);
        Usuario admin = new Usuario();
        admin.setId(77);
        when(usuarioActual.requerido()).thenReturn(admin);
        servicio.crearExcepcion(3, 9, "GESTIONA", "QUITA");
        ArgumentCaptor<AlcanceEmpleado> c = ArgumentCaptor.forClass(AlcanceEmpleado.class);
        verify(excepciones).save(c.capture());
        assertEquals(77, c.getValue().getCreadoPorUsuarioId());
        assertEquals(EfectoAlcance.QUITA, c.getValue().getEfecto());
    }

    @Test
    void excepcionAgregaFueraDelLimiteRechazada() {
        empleado(3, 5);
        error("no puede quedar a cargo", () -> servicio.crearExcepcion(3, 3, "GESTIONA", "AGREGA"));
        error("no puede quedar a cargo", () -> servicio.crearExcepcion(3, 5, "GESTIONA", "AGREGA"));
    }

    @Test
    void excepcionGestionaParaPersonalNoDeGestionRechazada() {
        empleado(8, 9);
        error("Solo los roles de gestión pueden tener personal a cargo", () -> servicio.crearExcepcion(8, 11, "GESTIONA", "AGREGA"));
    }

    @Test
    void excepcionDuplicadaYEmpleadoInexistente() {
        empleado(3, 5);
        when(excepciones.existsByEmpleadoIdAndTipoUsuarioIdAndPermiso(3, 9, PermisoAlcance.GESTIONA)).thenReturn(true);
        error("La excepción ya existe", () -> servicio.crearExcepcion(3, 9, "GESTIONA", "QUITA"));
        when(empleados.findById(99)).thenReturn(Optional.empty());
        error("Empleado no encontrado", () -> servicio.crearExcepcion(99, 9, "GESTIONA", "QUITA"));
    }

    @Test
    void marcarPropioRolGuarda() {
        Empleado e = empleado(30, 9);
        servicio.marcarPropioRol(30, true);
        assertTrue(Boolean.TRUE.equals(e.getGestionaPropioRol()));
        verify(empleados).save(e);
        servicio.marcarPropioRol(30, false);
        assertFalse(Boolean.TRUE.equals(e.getGestionaPropioRol()));
    }

    @Test
    void marcarPropioRolAdminFalla() {
        empleado(31, 1);
        error("Solo un empleado con rol puede armar el horario de su propio rol", () -> servicio.marcarPropioRol(31, true));
        Empleado sinUsuario = new Empleado();
        sinUsuario.setId(32);
        when(empleados.findById(32)).thenReturn(Optional.of(sinUsuario));
        error("Solo un empleado con rol puede armar el horario de su propio rol", () -> servicio.marcarPropioRol(32, true));
        verify(empleados, never()).save(any());
    }
}
