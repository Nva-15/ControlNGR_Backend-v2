package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAprobacionRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Alcance desde "¿Quién está a cargo de quién?" (reglas_aprobacion): se aprueba la línea directa y se
 * gestiona la cadena completa, con excepciones por persona y el límite por nivel jerárquico.
 */
class AlcanceServiceTest {

    private ReglaAprobacionRepository aprobacion;
    private AlcanceEmpleadoRepository excepciones;
    private TipoUsuarioRepository tipos;
    private AlcanceService alcance;
    private final Map<String, Integer> niveles = new HashMap<>(Map.of(
            "admin", 0, "director", 100, "gerente", 90, "jefe", 80, "gestor", 80, "supervisor", 60,
            "tecnico", 10, "hd", 10, "noc", 10, "bo", 10));
    private final Map<String, List<String>> aCargo = new HashMap<>();

    @BeforeEach
    void preparar() {
        niveles.put("asistente", 10);
        aprobacion = mock(ReglaAprobacionRepository.class);
        excepciones = mock(AlcanceEmpleadoRepository.class);
        tipos = mock(TipoUsuarioRepository.class);
        aCargo.put("director", List.of("gerente"));
        aCargo.put("gerente", List.of("jefe", "gestor"));
        aCargo.put("jefe", List.of("supervisor"));
        aCargo.put("supervisor", List.of("tecnico", "hd", "noc", "bo"));
        aCargo.put("gestor", List.of("asistente"));
        when(aprobacion.rolesQueAprueba(anyString())).thenAnswer(i -> aCargo.getOrDefault(i.<String>getArgument(0), List.of()));
        when(excepciones.findByEmpleadoIdAndPermiso(any(), any())).thenReturn(List.of());
        when(tipos.findAll()).thenAnswer(i -> niveles.entrySet().stream().map(e -> {
            TipoUsuario t = new TipoUsuario();
            t.setCodigo(e.getKey());
            t.setNivelJerarquia(e.getValue());
            return t;
        }).toList());
        alcance = new AlcanceService(aprobacion, excepciones, tipos, mock(com.example.ControlNGR.repository.ReglaAlcanceRepository.class));
    }

    private void excepcion(int empleadoId, EfectoAlcance efecto, String... roles) {
        List<AlcanceEmpleado> lista = new ArrayList<>();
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
        assertEquals(Set.copyOf(Roles.personal()), alcance.rolesQueGestiona("admin", null));
        assertTrue(alcance.gestiona("admin", null, "admin"));
    }

    @Test
    void jefeGestionaSuCadena() {
        assertEquals(Set.of("supervisor", "tecnico", "hd", "noc", "bo"), alcance.rolesQueGestiona("jefe", null));
    }

    @Test
    void gestorSoloAsistente() {
        assertEquals(Set.of("asistente"), alcance.rolesQueGestiona("gestor", null));
    }

    @Test
    void jefeNoGestionaAlmacen() {
        assertFalse(alcance.gestiona("jefe", null, "asistente"));
        assertFalse(alcance.gestiona("jefe", null, "gestor"));
    }

    @Test
    void gerenteGestionaTodaLaLinea() {
        assertEquals(Set.of("jefe", "gestor", "supervisor", "tecnico", "hd", "noc", "bo", "asistente"),
                alcance.rolesQueGestiona("gerente", null));
    }

    @Test
    void cadenaConCicloTermina() {
        aCargo.put("jefe", List.of("supervisor", "gerente"));
        aCargo.put("gerente", List.of("jefe", "gestor"));
        Set<String> r = alcance.rolesQueGestiona("jefe", null);
        assertFalse(r.contains("jefe"));
        assertFalse(r.contains("gerente"));
        assertTrue(r.contains("tecnico"));
    }

    @Test
    void limiteUsaNivelDeLaBD() {
        niveles.put("supervisor", 90);
        assertFalse(alcance.gestiona("jefe", null, "supervisor"));
    }

    @Test
    void mismoNivelNoSeGestiona() {
        excepcion(2, EfectoAlcance.AGREGA, "gestor", "jefe", "admin");
        assertFalse(alcance.gestiona("jefe", 2, "gestor"));
        assertFalse(alcance.gestiona("jefe", 2, "jefe"));
        assertFalse(alcance.gestiona("jefe", 2, "admin"));
    }

    @Test
    void excepcionSeAplicaDespuesDeLaCadena() {
        excepcion(2, EfectoAlcance.QUITA, "noc");
        Set<String> r = alcance.rolesQueGestiona("jefe", 2);
        assertFalse(r.contains("noc"));
        assertTrue(r.contains("tecnico"));
    }

    @Test
    void excepcionAgregaDentroDelLimite() {
        excepcion(3, EfectoAlcance.AGREGA, "asistente");
        assertTrue(alcance.gestiona(usuario("supervisor", 3), "asistente"));
    }

    @Test
    void objetivoNuloNoSeGestiona() {
        assertFalse(alcance.gestiona("supervisor", 3, null));
    }

    @Test
    void reportesJefeEsSuCadena() {
        assertEquals(Set.of("supervisor", "tecnico", "hd", "noc", "bo"), alcance.alcanceReportes(usuario("jefe", 2)));
    }

    @Test
    void reportesGerenteEsNull() {
        assertNull(alcance.alcanceReportes(usuario("gerente", 1)));
        assertNull(alcance.alcanceReportes(usuario("director", 33)));
    }

    @Test
    void reportesSinLineaEsVacio() {
        aCargo.remove("supervisor");
        assertEquals(Set.of(), alcance.alcanceReportes(usuario("supervisor", 3)));
    }

    @Test
    void reportesPersonalSinGestionDeniega() {
        assertThrows(AccesoDenegadoException.class, () -> alcance.alcanceReportes(usuario("noc", 8)));
    }
}
