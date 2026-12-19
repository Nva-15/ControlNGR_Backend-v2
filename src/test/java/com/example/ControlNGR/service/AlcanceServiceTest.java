package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAlcanceRepository;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Alcance efectivo: reglas por rol + excepciones por persona, con el límite fijo de seguridad. */
class AlcanceServiceTest {

    private ReglaAlcanceRepository reglas;
    private AlcanceEmpleadoRepository excepciones;
    private AlcanceService alcance;

    @BeforeEach
    void preparar() {
        reglas = mock(ReglaAlcanceRepository.class);
        excepciones = mock(AlcanceEmpleadoRepository.class);
        when(reglas.rolesACargo(anyString(), any())).thenReturn(List.of());
        when(excepciones.findByEmpleadoIdAndPermiso(any(), any())).thenReturn(List.of());
        when(reglas.rolesACargo("supervisor", PermisoAlcance.GESTIONA)).thenReturn(List.of("tecnico", "hd", "noc", "bo"));
        alcance = new AlcanceService(reglas, excepciones);
    }

    private void excepcion(int empleadoId, EfectoAlcance efecto, String... roles) {
        List<AlcanceEmpleado> lista = new java.util.ArrayList<>(excepciones.findByEmpleadoIdAndPermiso(empleadoId, PermisoAlcance.GESTIONA));
        for (String r : roles) {
            TipoUsuario t = new TipoUsuario();
            t.setCodigo(r);
            AlcanceEmpleado a = new AlcanceEmpleado();
            a.setTipoUsuario(t);
            a.setPermiso(PermisoAlcance.GESTIONA);
            a.setEfecto(efecto);
            lista.add(a);
        }
        when(excepciones.findByEmpleadoIdAndPermiso(empleadoId, PermisoAlcance.GESTIONA)).thenReturn(lista);
    }

    private static Usuario usuario(String rol, Integer empleadoId) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(rol);
        Usuario u = new Usuario();
        u.setTipoUsuario(t);
        if (empleadoId != null) {
            Empleado e = new Empleado();
            e.setId(empleadoId);
            u.setEmpleado(e);
        }
        return u;
    }

    @Test
    void adminGestionaATodos() {
        assertEquals(Set.copyOf(Roles.PERSONAL), alcance.rolesQueGestiona("admin", null));
        assertTrue(alcance.gestiona("admin", null, "admin"));
        assertTrue(alcance.gestiona(usuario("admin", null), "director"));
    }

    @Test
    void supervisorSegunReglas() {
        assertEquals(Set.of("tecnico", "hd", "noc", "bo"), alcance.rolesQueGestiona("supervisor", 3));
    }

    @Test
    void excepcionQuitaYAgrega() {
        excepcion(3, EfectoAlcance.QUITA, "noc");
        excepcion(3, EfectoAlcance.AGREGA, "asistente");
        assertEquals(Set.of("tecnico", "hd", "bo", "asistente"), alcance.rolesQueGestiona("supervisor", 3));
        assertFalse(alcance.gestiona("supervisor", 3, "noc"));
        assertTrue(alcance.gestiona(usuario("supervisor", 3), "asistente"));
    }

    @Test
    void limiteFijoIgnoraRolPropioYSuperiores() {
        excepcion(3, EfectoAlcance.AGREGA, "supervisor", "jefe", "gerente", "admin");
        assertEquals(Set.of("tecnico", "hd", "noc", "bo"), alcance.rolesQueGestiona("supervisor", 3));
    }

    @Test
    void gerenciaNoGestionaRangoIgualOSuperior() {
        when(reglas.rolesACargo("jefe", PermisoAlcance.GESTIONA)).thenReturn(List.of("gerente", "jefe", "supervisor"));
        assertFalse(alcance.gestiona("jefe", null, "gerente"));
        assertFalse(alcance.gestiona("jefe", null, "jefe"));
        assertTrue(alcance.gestiona("jefe", null, "supervisor"));
    }

    @Test
    void excepcionesSeEvaluanConRolActual() {
        excepcion(3, EfectoAlcance.AGREGA, "supervisor");
        assertTrue(alcance.gestiona("jefe", 3, "supervisor"));
        assertFalse(alcance.gestiona("supervisor", 3, "supervisor"));
    }

    @Test
    void objetivoNuloNoSeGestiona() {
        assertFalse(alcance.gestiona("supervisor", 3, null));
    }

    @Test
    void alcanceReportesGerenciaEsNull() {
        assertNull(alcance.alcanceReportes(usuario("jefe", 1)));
    }

    @Test
    void alcanceReportesSupervisorIncluyeCadena() {
        when(reglas.rolesACargo("tecnico", PermisoAlcance.GESTIONA)).thenReturn(List.of("hd"));
        when(reglas.rolesACargo("supervisor", PermisoAlcance.GESTIONA)).thenReturn(List.of("tecnico"));
        assertEquals(Set.of("tecnico", "hd"), alcance.alcanceReportes(usuario("supervisor", 3)));
    }

    @Test
    void alcanceReportesSinReglasEsVacio() {
        when(reglas.rolesACargo("supervisor", PermisoAlcance.GESTIONA)).thenReturn(List.of());
        assertEquals(Set.of(), alcance.alcanceReportes(usuario("supervisor", 3)));
    }

    @Test
    void alcanceReportesPersonalSinGestionDeniega() {
        assertThrows(AccesoDenegadoException.class, () -> alcance.alcanceReportes(usuario("noc", 8)));
    }
}
