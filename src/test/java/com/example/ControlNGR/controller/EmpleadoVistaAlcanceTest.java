package com.example.ControlNGR.controller;

import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.AlcanceService;
import com.example.ControlNGR.service.EmpleadoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Las listas de empleados calculan el alcance una sola vez por pedido, no una vez por fila. */
class EmpleadoVistaAlcanceTest {

    private static Empleado empleado(int id, String rol) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(rol);
        Usuario u = new Usuario();
        u.setTipoUsuario(t);
        Empleado e = new Empleado();
        e.setId(id);
        e.setNombre("E" + id);
        e.setDni("4000000" + id);
        e.setUsuario(u);
        return e;
    }

    @Test
    void listaConsultaElAlcanceUnaVez() {
        EmpleadoService servicio = mock(EmpleadoService.class);
        UsuarioActual actual = mock(UsuarioActual.class);
        AlcanceService alcance = mock(AlcanceService.class);
        Usuario lector = empleado(3, "supervisor").getUsuario();
        when(actual.requerido()).thenReturn(lector);
        when(alcance.rolesQueGestiona(any(Usuario.class))).thenReturn(Set.of("tecnico"));
        when(servicio.findAll()).thenReturn(List.of(empleado(8, "tecnico"), empleado(9, "noc"), empleado(10, "tecnico")));
        EmpleadoController c = new EmpleadoController(servicio, actual, null, null, new ObjectMapper().findAndRegisterModules(), null, alcance);

        List<Object> vistas = c.getAllEmpleados().getBody();

        verify(alcance, times(1)).rolesQueGestiona(any(Usuario.class));
        verify(alcance, never()).gestiona(any(Usuario.class), any());
        assertEquals("40000008", ((Map<?, ?>) vistas.get(0)).get("dni"), "gestiona técnicos: ve el DNI");
        assertFalse(((Map<?, ?>) vistas.get(1)).containsKey("dni"), "no gestiona NOC: sin DNI");
    }
}
