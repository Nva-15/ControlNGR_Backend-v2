package com.example.ControlNGR.controller;

import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.AlcanceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Alcance del usuario autenticado: el frontend lo consulta en lugar de copiar la regla. */
@RestController
@RequestMapping("/api/alcance")
public class AlcanceController {

    private final AlcanceService alcanceService;
    private final UsuarioActual usuarioActual;

    public AlcanceController(AlcanceService alcanceService, UsuarioActual usuarioActual) {
        this.alcanceService = alcanceService;
        this.usuarioActual = usuarioActual;
    }

    /** Roles que el usuario gestiona (edita y administra), en orden alfabético; vacío para el personal. */
    @GetMapping("/mio")
    public ResponseEntity<?> mio() {
        return ResponseEntity.ok(Map.of("gestiona",
                alcanceService.rolesQueGestiona(usuarioActual.requerido()).stream().sorted().toList()));
    }
}
