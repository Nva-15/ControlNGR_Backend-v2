package com.example.ControlNGR.controller;

import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.RespaldoService;
import com.example.ControlNGR.service.RestauracionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/** Respaldos de la base de datos. Solo admin (ruta /api/admin/**, ver WebSecurityConfig). */
@RestController
@RequestMapping("/api/admin/respaldos")
public class RespaldoController {

    private final RespaldoService respaldoService;
    private final RestauracionService restauracionService;
    private final UsuarioActual usuarioActual;
    private final PasswordEncoder passwordEncoder;

    public RespaldoController(RespaldoService respaldoService, RestauracionService restauracionService,
                              UsuarioActual usuarioActual, PasswordEncoder passwordEncoder) {
        this.respaldoService = respaldoService;
        this.restauracionService = restauracionService;
        this.usuarioActual = usuarioActual;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping
    public ResponseEntity<?> estado() {
        Map<String, Object> m = respaldoService.estado();
        m.put("restauraciones", restauracionService.historial());
        m.put("versionBd", restauracionService.versionActual());
        return ResponseEntity.ok(m);
    }

    /**
     * Sube un ZIP de respaldo (el archivo va tal cual en el cuerpo, sin formulario, para no tener
     * el límite de 10 MB de los adjuntos). Se valida y se agrega a la lista.
     */
    @PostMapping("/subir")
    public ResponseEntity<?> subir(@RequestParam("nombre") String nombre, HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > RestauracionService.MAXIMO_SUBIDA) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(Map.of("error",
                    "El archivo supera el máximo de " + (RestauracionService.MAXIMO_SUBIDA >> 30) + " GB."));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(restauracionService.subir(request.getInputStream(), nombre, usuarioActual.requerido().getUsername()));
    }

    /** Restaura un respaldo: pide escribir RESTAURAR y la contraseña del admin. */
    @PostMapping("/{id}/restaurar")
    public ResponseEntity<?> restaurar(@PathVariable("id") Long id, @RequestBody Map<String, Object> body) throws IOException {
        Usuario admin = usuarioActual.requerido();
        String confirmacion = String.valueOf(body.getOrDefault("confirmacion", "")).trim();
        if (!RestauracionService.CONFIRMACION.equals(confirmacion)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Escriba RESTAURAR para confirmar."));
        }
        Object clave = body.get("password");
        if (clave == null || !passwordEncoder.matches(String.valueOf(clave), admin.getPassword())) {
            return ResponseEntity.badRequest().body(Map.of("error", "La contraseña no es correcta."));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(restauracionService.iniciar(id, admin.getUsername()));
    }

    @PutMapping("/programacion")
    public ResponseEntity<?> programar(@RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(respaldoService.actualizarProgramacion(body, usuarioActual.requerido().getUsername()));
    }

    /** Respaldo inmediato; se genera en segundo plano. */
    @PostMapping
    public ResponseEntity<?> crear(@RequestBody(required = false) Map<String, Object> body) {
        boolean incluirArchivos = body == null || !Boolean.FALSE.equals(body.get("incluirArchivos"));
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(respaldoService.crearManual(incluirArchivos, usuarioActual.requerido().getUsername()));
    }

    @GetMapping("/{id}/descargar")
    public ResponseEntity<FileSystemResource> descargar(@PathVariable("id") Long id) {
        Path archivo = respaldoService.archivo(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(archivo.getFileName().toString()).build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(new FileSystemResource(archivo));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminar(@PathVariable("id") Long id) {
        respaldoService.eliminar(id);
        return ResponseEntity.ok(Map.of("mensaje", "Respaldo eliminado"));
    }
}
