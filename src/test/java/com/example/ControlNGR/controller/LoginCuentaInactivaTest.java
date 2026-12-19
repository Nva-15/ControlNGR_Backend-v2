package com.example.ControlNGR.controller;

import com.example.ControlNGR.dto.AuthRequest;
import com.example.ControlNGR.controller.AuthController;
import com.example.ControlNGR.security.CuentaInactivaException;
import com.example.ControlNGR.security.LimiteIntentosLogin;
import com.example.ControlNGR.service.UsuarioService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Con la contraseña correcta pero la cuenta inactiva: mismo mensaje general, y no cuenta para el bloqueo. */
class LoginCuentaInactivaTest {

    private final UsuarioService usuarios = mock(UsuarioService.class);
    private final LimiteIntentosLogin limite = mock(LimiteIntentosLogin.class);
    private final AuthController controller = new AuthController(usuarios, null, null, null, null, limite);

    @Test
    void cuentaInactivaNoSumaIntentoFallido() {
        when(usuarios.autenticar("ana", "clave")).thenThrow(new CuentaInactivaException());
        ResponseEntity<?> r = controller.login(new AuthRequest("ana", "clave"));
        assertEquals(401, r.getStatusCode().value());
        assertEquals("Credenciales inválidas o usuario inactivo", ((Map<?, ?>) r.getBody()).get("error"));
        verify(limite, never()).registrarFallo(any());
    }

    @Test
    void claveIncorrectaSiSumaIntentoFallido() {
        when(usuarios.autenticar("ana", "mala")).thenReturn(Optional.empty());
        ResponseEntity<?> r = controller.login(new AuthRequest("ana", "mala"));
        assertEquals(401, r.getStatusCode().value());
        verify(limite).registrarFallo("ana");
    }
}
