package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAlcanceRepository;
import com.example.ControlNGR.repository.ReglaAprobacionRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Quién edita, quién ve en borrador y quién ve publicado el horario de cada persona. */
class VistaHorarioTest {

    private AlcanceEmpleadoRepository excepciones;
    private AlcanceService alcance;
    private final Map<String, List<String>> aCargo = new HashMap<>();
    private final Map<String, List<String>> ve = new HashMap<>();
    private int siguienteId = 100;

    @BeforeEach
    void preparar() {
        ReglaAprobacionRepository aprobacion = mock(ReglaAprobacionRepository.class);
        ReglaAlcanceRepository reglas = mock(ReglaAlcanceRepository.class);
        TipoUsuarioRepository tipos = mock(TipoUsuarioRepository.class);
        excepciones = mock(AlcanceEmpleadoRepository.class);
        Map<String, Integer> niveles = Map.ofEntries(Map.entry("admin", 0), Map.entry("director", 100), Map.entry("gerente", 90),
                Map.entry("jefe", 80), Map.entry("gestor", 80), Map.entry("supervisor", 60), Map.entry("tecnico", 10),
                Map.entry("hd", 10), Map.entry("noc", 10), Map.entry("bo", 10), Map.entry("asistente", 10));
        aCargo.put("director", List.of("gerente"));
        aCargo.put("gerente", List.of("jefe", "gestor"));
        aCargo.put("jefe", List.of("supervisor"));
        aCargo.put("supervisor", List.of("tecnico", "hd", "noc", "bo"));
        aCargo.put("gestor", List.of("asistente"));
        for (String r : List.of("tecnico", "hd", "noc", "bo")) ve.put(r, List.of("tecnico", "hd", "noc", "bo"));
        ve.put("asistente", List.of("asistente"));
        when(aprobacion.rolesQueAprueba(anyString())).thenAnswer(i -> aCargo.getOrDefault(i.<String>getArgument(0), List.of()));
        when(reglas.rolesACargo(anyString(), eq(PermisoAlcance.VE))).thenAnswer(i -> ve.getOrDefault(i.<String>getArgument(0), List.of()));
        when(excepciones.findByEmpleadoIdAndPermiso(any(), any())).thenReturn(List.of());
        when(tipos.findAll()).thenAnswer(i -> niveles.entrySet().stream().map(e -> {
            TipoUsuario t = new TipoUsuario();
            t.setCodigo(e.getKey());
            t.setNivelJerarquia(e.getValue());
            return t;
        }).toList());
        alcance = new AlcanceService(aprobacion, excepciones, tipos, reglas);
    }

    private Empleado empleado(String rol) {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(rol);
        Usuario u = new Usuario();
        u.setTipoUsuario(t);
        Empleado e = new Empleado();
        e.setId(siguienteId++);
        e.setNombre(rol + " " + e.getId());
        e.setUsuario(u);
        u.setEmpleado(e);
        return e;
    }

    private static Usuario usuarioDe(Empleado e) {
        return e.getUsuario();
    }

    private void excepcionVe(int empleadoId, String agrega, String quita) {
        List<AlcanceEmpleado> lista = new ArrayList<>();
        for (String[] x : new String[][]{{agrega, "AGREGA"}, {quita, "QUITA"}}) {
            TipoUsuario t = new TipoUsuario();
            t.setCodigo(x[0]);
            AlcanceEmpleado a = new AlcanceEmpleado();
            a.setTipoUsuario(t);
            a.setPermiso(PermisoAlcance.VE);
            a.setEfecto(EfectoAlcance.valueOf(x[1]));
            lista.add(a);
        }
        when(excepciones.findByEmpleadoIdAndPermiso(empleadoId, PermisoAlcance.VE)).thenReturn(lista);
    }

    @Test
    void tecnicoVeSuAreaNoAlmacen() {
        Empleado tecnico = empleado("tecnico");
        VistaHorario v = alcance.vistaHorario(usuarioDe(tecnico));
        assertTrue(v.vePublicado(empleado("bo")));
        assertTrue(v.vePublicado(empleado("noc")));
        assertFalse(v.vePublicado(empleado("asistente")));
        assertFalse(v.veBorrador(empleado("noc")));
        assertFalse(v.edita(tecnico));
        assertTrue(v.vePublicado(tecnico), "cada uno ve siempre su propio horario");
        assertFalse(v.editaAlguno());
    }

    @Test
    void excepcionVeAgregaYQuita() {
        Empleado tecnico = empleado("tecnico");
        excepcionVe(tecnico.getId(), "asistente", "hd");
        assertEquals(Set.of("tecnico", "noc", "bo", "asistente"), alcance.rolesQueVe("tecnico", tecnico.getId()));
    }

    @Test
    void supervisorEditaTecnicoNoSupervisor() {
        Empleado supervisor = empleado("supervisor");
        VistaHorario v = alcance.vistaHorario(usuarioDe(supervisor));
        assertTrue(v.edita(empleado("tecnico")));
        assertTrue(v.veBorrador(empleado("bo")));
        assertFalse(v.edita(empleado("supervisor")));
        assertFalse(v.edita(supervisor));
        assertFalse(v.veBorrador(empleado("supervisor")));
        assertTrue(v.editaAlguno());
    }

    @Test
    void propioRolEditaSuRolYASiMismo() {
        Empleado supervisor = empleado("supervisor");
        supervisor.setGestionaPropioRol(true);
        VistaHorario v = alcance.vistaHorario(usuarioDe(supervisor));
        assertTrue(v.edita(empleado("supervisor")));
        assertTrue(v.edita(supervisor));
        assertFalse(v.edita(empleado("jefe")));
    }

    @Test
    void gerenteVeTodoEnBorradorPeroNoEditaDirector() {
        VistaHorario v = alcance.vistaHorario(usuarioDe(empleado("gerente")));
        Empleado director = empleado("director");
        assertTrue(v.veBorrador(director));
        assertFalse(v.edita(director));
        assertTrue(v.edita(empleado("tecnico")));
    }

    @Test
    void adminEditaTodo() {
        TipoUsuario t = new TipoUsuario();
        t.setCodigo("admin");
        Usuario admin = new Usuario();
        admin.setTipoUsuario(t);
        VistaHorario v = alcance.vistaHorario(admin);
        assertTrue(v.edita(empleado("director")));
        assertTrue(v.editaAlguno());
    }

    @Test
    void sistemaVeTodo() {
        assertTrue(VistaHorario.sistema().veBorrador(empleado("director")));
        assertTrue(VistaHorario.sistema().edita(empleado("tecnico")));
    }
}
