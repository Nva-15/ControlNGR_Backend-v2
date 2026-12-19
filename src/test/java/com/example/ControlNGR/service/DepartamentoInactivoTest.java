package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.Departamento;
import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.repository.UsuarioRepository;
import com.example.ControlNGR.security.AccesoDenegadoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Un departamento desactivado bloquea el ingreso (y la sesión abierta) de su personal; el admin no se bloquea. */
class DepartamentoInactivoTest {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private UsuarioRepository usuarios;
    private UsuarioService servicio;
    private Departamento depto;
    private Usuario usuario;

    @BeforeEach
    void preparar() {
        usuarios = mock(UsuarioRepository.class);
        servicio = new UsuarioService(usuarios, mock(TipoUsuarioRepository.class), encoder);
        depto = new Departamento();
        depto.setActivo(true);
        TipoUsuario rol = new TipoUsuario();
        rol.setActivo(true);
        Empleado empleado = new Empleado();
        empleado.setActivo(true);
        empleado.setDepartamento(depto);
        usuario = new Usuario();
        usuario.setActivo(true);
        usuario.setTipoUsuario(rol);
        usuario.setEmpleado(empleado);
        usuario.setPassword(encoder.encode("clave-correcta"));
        when(usuarios.findByUsername("ana")).thenReturn(Optional.of(usuario));
        when(usuarios.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void departamentoActivoIngresaNormal() {
        assertTrue(servicio.autenticar("ana", "clave-correcta").isPresent());
        assertTrue(servicio.puedeIngresar(usuario));
    }

    @Test
    void departamentoInactivoBloqueaConMensajeClaro() {
        depto.setActivo(false);
        AccesoDenegadoException e = assertThrows(AccesoDenegadoException.class,
                () -> servicio.autenticar("ana", "clave-correcta"));
        assertEquals(UsuarioService.DEPARTAMENTO_INACTIVO, e.getMessage());
        // La sesión abierta también se corta: el filtro del token usa puedeIngresar en cada petición
        assertFalse(servicio.puedeIngresar(usuario));
        assertFalse(usuario.getEmpleado().estaHabilitado());
    }

    @Test
    void conClaveIncorrectaNoRevelaElMotivo() {
        depto.setActivo(false);
        assertTrue(servicio.autenticar("ana", "otra-clave").isEmpty());
    }

    @Test
    void empleadoInactivoSigueConElMensajeGeneral() {
        // El controlador responde el mensaje general; la excepción solo indica que la clave era correcta
        depto.setActivo(false);
        usuario.getEmpleado().setActivo(false);
        assertThrows(com.example.ControlNGR.security.CuentaInactivaException.class,
                () -> servicio.autenticar("ana", "clave-correcta"));
    }

    @Test
    void sinDepartamentoNoSeBloquea() {
        usuario.getEmpleado().setDepartamento(null);
        assertTrue(usuario.getEmpleado().departamentoActivo());
        assertTrue(servicio.puedeIngresar(usuario));
    }

    @Test
    void estadoDeListasPorDefectoEsActivos() {
        assertEquals("activos", EmpleadoService.estadoLista(null));
        assertEquals("activos", EmpleadoService.estadoLista("cualquiera"));
        assertEquals("depto_inactivo", EmpleadoService.estadoLista(" DEPTO_INACTIVO "));
        assertEquals("inactivos", EmpleadoService.estadoLista("inactivos"));
        assertEquals("todos", EmpleadoService.estadoLista("todos"));
    }
}
