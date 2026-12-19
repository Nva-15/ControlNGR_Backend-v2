package com.example.ControlNGR.controller;

import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.AlcanceService;
import com.example.ControlNGR.service.ReporteAsistenciaService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** GET /api/alcance/mio: el frontend pregunta su alcance en vez de copiar la regla. */
class AlcanceControllerTest {

    private static Usuario usuario(String rol) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(rol);
        Usuario u = new Usuario();
        u.setTipoUsuario(t);
        return u;
    }

    private static Object gestiona(ResponseEntity<?> r) {
        return ((Map<?, ?>) r.getBody()).get("gestiona");
    }

    @Test
    void supervisorRecibeSuAlcanceOrdenado() {
        UsuarioActual actual = mock(UsuarioActual.class);
        AlcanceService alcance = mock(AlcanceService.class);
        Usuario u = usuario("supervisor");
        when(actual.requerido()).thenReturn(u);
        when(alcance.rolesQueGestiona(u)).thenReturn(Set.of("tecnico", "noc"));
        ResponseEntity<?> r = new AlcanceController(alcance, actual).mio();
        assertEquals(200, r.getStatusCode().value());
        assertEquals(List.of("noc", "tecnico"), gestiona(r));
    }

    @Test
    void adminSinEmpleadoNoFalla() {
        UsuarioActual actual = mock(UsuarioActual.class);
        AlcanceService alcance = mock(AlcanceService.class);
        Usuario u = usuario("admin");
        when(actual.requerido()).thenReturn(u);
        when(alcance.rolesQueGestiona(u)).thenReturn(Set.of("director"));
        assertEquals(200, new AlcanceController(alcance, actual).mio().getStatusCode().value());
    }

    @Test
    void condicionAlcanceVacioNoDevuelveNada() {
        assertEquals(" AND 1=0", ReporteAsistenciaService.condicionAlcance(Set.of(), new MapSqlParameterSource()));
    }
}
