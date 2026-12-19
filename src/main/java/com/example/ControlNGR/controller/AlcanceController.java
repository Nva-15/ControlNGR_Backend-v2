package com.example.ControlNGR.controller;

import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.AlcanceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.ControlNGR.repository.TipoUsuarioRepository;
import java.util.LinkedHashMap;
import java.util.Map;

/** Alcance del usuario autenticado: el frontend lo consulta en lugar de copiar la regla. */
@RestController
@RequestMapping("/api/alcance")
public class AlcanceController {

    private final AlcanceService alcanceService;
    private final UsuarioActual usuarioActual;
    private final TipoUsuarioRepository tipoUsuarioRepository;

    public AlcanceController(AlcanceService alcanceService, UsuarioActual usuarioActual,
                             TipoUsuarioRepository tipoUsuarioRepository) {
        this.alcanceService = alcanceService;
        this.usuarioActual = usuarioActual;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
    }

    /** Catálogo de roles (sin el administrador) para nombres, insignias y menús del frontend. */
    @GetMapping("/roles")
    public ResponseEntity<?> roles() {
        return ResponseEntity.ok(tipoUsuarioRepository.findAllByOrderByNivelJerarquiaDesc().stream()
                .filter(t -> !Boolean.TRUE.equals(t.getEsSistema()))
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("codigo", t.getCodigo());
                    m.put("nombre", t.getNombre());
                    m.put("nivel", t.getNivelJerarquia());
                    m.put("tipoAcceso", t.getTipoAcceso() != null ? t.getTipoAcceso().name() : "PERSONAL");
                    m.put("activo", t.getActivo());
                    return m;
                }).toList());
    }

    /** Roles que el usuario gestiona (orden alfabético; vacío para el personal) y si administra accesos. */
    @GetMapping("/mio")
    public ResponseEntity<?> mio() {
        var u = usuarioActual.requerido();
        return ResponseEntity.ok(Map.of(
                "gestiona", alcanceService.rolesQueGestiona(u).stream().sorted().toList(),
                "accesos", Roles.esAdmin(u.getRol()) || Roles.esJefatura(u.getRol())));
    }
}
