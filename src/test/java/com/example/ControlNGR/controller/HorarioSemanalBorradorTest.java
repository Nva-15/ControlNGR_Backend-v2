package com.example.ControlNGR.controller;

import com.example.ControlNGR.dto.HorarioSemanalResponseDTO;
import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.HorarioSemanalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Las semanas en borrador solo las ve gestión (y el admin); el resto del personal ve solo las publicadas. */
class HorarioSemanalBorradorTest {

    private HorarioSemanalService servicio;
    private UsuarioActual usuarioActual;
    private HorarioSemanalController controller;
    private com.example.ControlNGR.service.AlcanceService alcance;

    @BeforeEach
    void preparar() {
        servicio = mock(HorarioSemanalService.class);
        usuarioActual = mock(UsuarioActual.class);
        controller = new HorarioSemanalController();
        ReflectionTestUtils.setField(controller, "horarioSemanalService", servicio);
        ReflectionTestUtils.setField(controller, "usuarioActual", usuarioActual);
        alcance = mock(com.example.ControlNGR.service.AlcanceService.class);
        ReflectionTestUtils.setField(controller, "alcanceService", alcance);
        when(servicio.obtenerTodas()).thenReturn(List.of(semana(1, "activo"), semana(2, "borrador")));
        when(servicio.obtenerPorFecha(any())).thenReturn(semana(2, "borrador"));
        when(servicio.obtenerPorId(2)).thenReturn(semana(2, "borrador"));
        when(servicio.obtenerVigente()).thenReturn(semana(2, "borrador"));
    }

    private static HorarioSemanalResponseDTO semana(int id, String estado) {
        HorarioSemanalResponseDTO s = new HorarioSemanalResponseDTO();
        s.setId(id);
        s.setEstado(estado);
        return s;
    }

    private void conRol(String rol) {
        conRol(rol, false);
    }

    /** Usuario con su vista del horario: el supervisor gestiona a los operativos; propioRol arma los de su rol. */
    private void conRol(String rol, boolean propioRol) {
        TipoUsuario tipo = new TipoUsuario();
        tipo.setCodigo(rol);
        Usuario u = new Usuario();
        u.setTipoUsuario(tipo);
        when(usuarioActual.obtener()).thenReturn(Optional.of(u));
        when(usuarioActual.requerido()).thenReturn(u);
        java.util.Set<String> gestiona = "supervisor".equals(rol) ? java.util.Set.of("tecnico") : java.util.Set.of();
        when(alcance.vistaHorario(u)).thenReturn(new com.example.ControlNGR.service.VistaHorario(
                "admin".equals(rol), false, 1, rol, propioRol, gestiona, java.util.Set.of()));
    }

    @SuppressWarnings("unchecked")
    private static List<HorarioSemanalResponseDTO> lista(ResponseEntity<?> r) {
        return (List<HorarioSemanalResponseDTO>) r.getBody();
    }

    @Test
    void elTecnicoNoVeBorradores() {
        conRol("tecnico");
        assertEquals(List.of(1), lista(controller.listarTodas()).stream().map(HorarioSemanalResponseDTO::getId).toList());
        assertEquals(404, controller.obtenerPorFecha(LocalDate.of(2027, 1, 20)).getStatusCode().value());
        assertEquals(404, controller.obtenerPorId(2).getStatusCode().value());
        assertEquals(404, controller.obtenerVigente().getStatusCode().value());
    }

    @Test
    void quienArmaElHorarioDeSuRolVeBorradores() {
        conRol("tecnico", true);
        assertEquals(2, lista(controller.listarTodas()).size());
        assertEquals(200, controller.obtenerPorId(2).getStatusCode().value());
    }

    @Test
    void elSupervisorYElAdminVenBorradores() {
        for (String rol : List.of("supervisor", "admin")) {
            conRol(rol);
            assertEquals(2, lista(controller.listarTodas()).size(), rol);
            assertEquals(200, controller.obtenerPorFecha(LocalDate.of(2027, 1, 20)).getStatusCode().value(), rol);
            assertEquals(200, controller.obtenerPorId(2).getStatusCode().value(), rol);
            assertEquals(200, controller.obtenerVigente().getStatusCode().value(), rol);
        }
    }
}
