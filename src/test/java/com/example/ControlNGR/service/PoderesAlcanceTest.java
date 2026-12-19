package com.example.ControlNGR.service;

import com.example.ControlNGR.controller.AlcanceController;
import com.example.ControlNGR.controller.EmpleadoController;
import com.example.ControlNGR.dto.EmpleadoRequestDTO;
import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.Puesto;
import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.repository.PuestoRepository;
import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Registrar empleados, asignar puestos y administrar accesos se derivan del alcance de cada responsable. */
class PoderesAlcanceTest {

    private static TipoUsuario rol(String codigo) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(codigo);
        t.setNombre(codigo);
        return t;
    }

    private static Usuario usuario(String codigo) {
        Usuario u = new Usuario();
        u.setTipoUsuario(rol(codigo));
        Empleado e = new Empleado();
        e.setId(50);
        u.setEmpleado(e);
        return u;
    }

    private static Puesto puesto(int id, String rolCodigo) {
        Puesto p = new Puesto();
        p.setId(id);
        p.setNombre("Puesto " + rolCodigo);
        p.setActivo(true);
        p.setTipoUsuario(rol(rolCodigo));
        return p;
    }

    /** AlcanceService simulado: el jefe gestiona Soporte, el gestor Almacén. */
    private static AlcanceService alcance() {
        AlcanceService a = mock(AlcanceService.class);
        Map<String, Set<String>> linea = Map.of(
                "jefe", Set.of("supervisor", "tecnico", "hd", "noc", "bo"),
                "gestor", Set.of("asistente"));
        when(a.rolesQueGestiona(any(Usuario.class))).thenAnswer(i -> linea.getOrDefault(i.<Usuario>getArgument(0).getRol(), Set.of()));
        when(a.gestiona(any(Usuario.class), any())).thenAnswer(i ->
                linea.getOrDefault(i.<Usuario>getArgument(0).getRol(), Set.of()).contains(i.<String>getArgument(1)));
        return a;
    }

    private static PuestoService puestos(AlcanceService alcance) {
        PuestoRepository repo = mock(PuestoRepository.class);
        when(repo.listar()).thenReturn(List.of(puesto(1, "tecnico"), puesto(2, "asistente")));
        return new PuestoService(repo, null, null, null, null, null, null, alcance);
    }

    @Test
    void jefeNoAsignaPuestoDeAsistente() {
        List<Puesto> r = puestos(alcance()).asignables(usuario("jefe"));
        assertEquals(List.of("tecnico"), r.stream().map(Puesto::getRol).toList());
    }

    @Test
    void gestorSiAsignaPuestoDeAsistente() {
        List<Puesto> r = puestos(alcance()).asignables(usuario("gestor"));
        assertEquals(List.of("asistente"), r.stream().map(Puesto::getRol).toList());
    }

    private static EmpleadoController controlador(String rolEditor, Puesto puesto, AlcanceService alcance) {
        EmpleadoService servicio = mock(EmpleadoService.class);
        UsuarioActual actual = mock(UsuarioActual.class);
        when(actual.requerido()).thenReturn(usuario(rolEditor));
        when(servicio.puestoAsignable(eq(puesto.getId()), any())).thenReturn(puesto);
        when(servicio.crearEmpleado(any())).thenReturn(new Empleado());
        return new EmpleadoController(servicio, actual, null, null, new ObjectMapper(), null, alcance);
    }

    private static EmpleadoRequestDTO datos(int puestoId) {
        EmpleadoRequestDTO d = new EmpleadoRequestDTO();
        d.setPuestoId(puestoId);
        return d;
    }

    @Test
    void gestorPuedeRegistrarAsistentes() {
        assertEquals(201, controlador("gestor", puesto(2, "asistente"), alcance()).createEmpleado(datos(2)).getStatusCode().value());
    }

    @Test
    void jefeNoRegistraEnPuestoDeAlmacen() {
        assertEquals(403, controlador("jefe", puesto(2, "asistente"), alcance()).createEmpleado(datos(2)).getStatusCode().value());
        assertEquals(201, controlador("jefe", puesto(1, "tecnico"), alcance()).createEmpleado(datos(1)).getStatusCode().value());
    }

    @Test
    void tecnicoNoRegistraEmpleados() {
        assertEquals(403, controlador("tecnico", puesto(1, "tecnico"), alcance()).createEmpleado(datos(1)).getStatusCode().value());
    }

    @Test
    void jefaturasAdministranAccesos() {
        assertTrue(Roles.esJefatura("gestor"));
        assertTrue(Roles.esJefatura("jefe"));
        assertFalse(Roles.esJefatura("supervisor"));
        UsuarioActual actual = mock(UsuarioActual.class);
        when(actual.requerido()).thenReturn(usuario("gestor"));
        Map<?, ?> body = (Map<?, ?>) new AlcanceController(alcance(), actual, mock(com.example.ControlNGR.repository.TipoUsuarioRepository.class)).mio().getBody();
        assertEquals(Boolean.TRUE, body.get("accesos"));
    }
}
