package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.repository.*;
import com.example.ControlNGR.security.TipoAcceso;
import com.example.ControlNGR.security.UsuarioActual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Crear, editar el tipo de acceso y eliminar roles desde el Panel maestro. */
class RolesConfigurablesTest {

    private TipoUsuarioRepository tipos;
    private ReglaAprobacionRepository reglas;
    private UsuarioRepository usuarios;
    private PuestoRepository puestos;
    private ReglaAlcanceRepository reglasAlcance;
    private AlcanceEmpleadoRepository excepciones;
    private TiposAccesoCarga carga;
    private AdminService servicio;

    @BeforeEach
    void preparar() {
        tipos = mock(TipoUsuarioRepository.class);
        reglas = mock(ReglaAprobacionRepository.class);
        usuarios = mock(UsuarioRepository.class);
        puestos = mock(PuestoRepository.class);
        reglasAlcance = mock(ReglaAlcanceRepository.class);
        excepciones = mock(AlcanceEmpleadoRepository.class);
        carga = mock(TiposAccesoCarga.class);
        servicio = new AdminService(mock(SegmentoRedRepository.class), mock(DiaFeriadoRepository.class),
                mock(DepartamentoRepository.class), tipos, reglas, mock(TipoSolicitudRepository.class),
                mock(MotivoLicenciaRepository.class), usuarios, mock(EmpleadoRepository.class),
                mock(SaldoService.class), mock(UsuarioService.class), mock(UsuarioActual.class),
                mock(HorarioSemanalService.class), mock(VacacionesService.class),
                puestos, reglasAlcance, excepciones, carga);
        when(tipos.save(any())).thenAnswer(i -> i.getArgument(0));
        java.util.List<TipoUsuario> existentes = java.util.List.of(rol(1, "admin", "Administrador", true),
                rol(5, "supervisor", "Supervisor", false));
        when(tipos.findAll()).thenReturn(existentes);
    }

    private TipoUsuario rol(int id, String codigo, String nombre, boolean sistema) {
        TipoUsuario t = new TipoUsuario();
        t.setId(id);
        t.setCodigo(codigo);
        t.setNombre(nombre);
        t.setEsSistema(sistema);
        when(tipos.findById(id)).thenReturn(Optional.of(t));
        return t;
    }

    private Map<String, Object> datos(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void codigoDesdeNombre() {
        assertEquals("coordinador_de_sopor", AdminService.codigoDesde("Coordinador de Soporte"));
        assertEquals("coordinacion_noc_bo", AdminService.codigoDesde("Coordinación NOC/BO"));
        assertEquals("jefe_a", AdminService.codigoDesde("  Jefe (A)  "));
    }

    @Test
    void creaRolYRecarga() {
        TipoUsuario t = servicio.crearTipoUsuario(datos("nombre", "Coordinador de Soporte",
                "nivelJerarquia", 70, "tipoAcceso", "SUPERVISION", "puedeSolicitar", true));
        ArgumentCaptor<TipoUsuario> c = ArgumentCaptor.forClass(TipoUsuario.class);
        verify(tipos).save(c.capture());
        assertEquals("coordinador_de_sopor", c.getValue().getCodigo());
        assertEquals("Coordinador de Soporte", c.getValue().getNombre());
        assertEquals(TipoAcceso.SUPERVISION, c.getValue().getTipoAcceso());
        assertEquals(70, c.getValue().getNivelJerarquia());
        assertFalse(Boolean.TRUE.equals(c.getValue().getEsSistema()));
        assertSame(c.getValue(), t);
        verify(carga, times(1)).recargar();
    }

    @Test
    void nombreDuplicadoFalla() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> servicio.crearTipoUsuario(datos("nombre", "supervisor")));
        assertEquals("Ya existe un rol con ese nombre o código", e.getMessage());
        e = assertThrows(IllegalArgumentException.class,
                () -> servicio.crearTipoUsuario(datos("nombre", "SUPERVISOR ")));
        assertEquals("Ya existe un rol con ese nombre o código", e.getMessage());
        verify(tipos, never()).save(any());
    }

    @Test
    void bajarAPersonalConGenteACargoFalla() {
        TipoUsuario sup = rol(5, "supervisor", "Supervisor", false);
        sup.setTipoAcceso(TipoAcceso.SUPERVISION);
        when(reglas.existsByAprobadorId(5)).thenReturn(true);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> servicio.actualizarTipoUsuario(5, datos("tipoAcceso", "PERSONAL")));
        assertEquals("Primero quite a quién gestiona Supervisor", e.getMessage());
        verify(tipos, never()).save(any());

        // Sin gente a cargo sí puede cambiar de tipo y recarga el registro
        when(reglas.existsByAprobadorId(5)).thenReturn(false);
        servicio.actualizarTipoUsuario(5, datos("tipoAcceso", "PERSONAL"));
        assertEquals(TipoAcceso.PERSONAL, sup.getTipoAcceso());
        verify(carga).recargar();
    }

    @Test
    void mismoTipoNoSeValida() {
        // El panel envía el rol completo al cambiar el nivel: sin cambio de tipo no se revisa
        TipoUsuario t = rol(7, "tecnico", "Técnico", false);
        when(reglas.existsByAprobadorId(7)).thenReturn(true);
        servicio.actualizarTipoUsuario(7, datos("tipoAcceso", "PERSONAL", "nivelJerarquia", 15));
        assertEquals(15, t.getNivelJerarquia());
    }

    @Test
    void eliminarConPersonasFalla() {
        rol(12, "coordinador", "Coordinador", false);
        when(usuarios.countByTipoUsuarioId(12)).thenReturn(2L);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> servicio.eliminarTipoUsuario(12));
        assertEquals("No se puede eliminar: 2 persona(s) tienen este rol", e.getMessage());
        verify(tipos, never()).delete(any());
    }

    @Test
    void eliminarConPuestosFalla() {
        rol(12, "coordinador", "Coordinador", false);
        when(puestos.countByTipoUsuarioId(12)).thenReturn(1L);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> servicio.eliminarTipoUsuario(12));
        assertEquals("No se puede eliminar: el rol tiene puestos. Elimínelos o muévalos primero", e.getMessage());
        verify(tipos, never()).delete(any());
    }

    @Test
    void eliminarBorraSusReglas() {
        TipoUsuario t = rol(12, "coordinador", "Coordinador", false);
        servicio.eliminarTipoUsuario(12);
        InOrder orden = inOrder(reglas, reglasAlcance, excepciones, tipos, carga);
        orden.verify(reglas).borrarPorRol(12);
        orden.verify(reglasAlcance).borrarPorRol(12);
        orden.verify(excepciones).borrarPorRol(12);
        orden.verify(tipos).delete(t);
        orden.verify(carga).recargar();
    }

    @Test
    void adminNoSeEdita() {
        rol(1, "admin", "Administrador", true);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> servicio.actualizarTipoUsuario(1, datos("tipoAcceso", "GERENCIA")));
        assertEquals("El rol del administrador no se puede modificar", e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> servicio.eliminarTipoUsuario(1));
        assertEquals("El rol del administrador no se puede modificar", e.getMessage());
        // Un rol nuevo con el nombre o código del admin choca como duplicado
        e = assertThrows(IllegalArgumentException.class, () -> servicio.crearTipoUsuario(datos("nombre", "admin")));
        assertEquals("Ya existe un rol con ese nombre o código", e.getMessage());
        verify(tipos, never()).delete(any());
        verify(carga, never()).recargar();
    }
}
