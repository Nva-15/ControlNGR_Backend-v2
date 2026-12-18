package com.example.ControlNGR.controller;

import com.example.ControlNGR.service.PuestoService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Catálogo de puestos (solo el administrador: /api/admin/**). */
@RestController
@RequestMapping("/api/admin/puestos")
public class PuestoController {

    private final PuestoService puestoService;

    public PuestoController(PuestoService puestoService) {
        this.puestoService = puestoService;
    }

    @GetMapping
    public ResponseEntity<?> listar() {
        return ResponseEntity.ok(puestoService.listar());
    }

    @PostMapping
    public ResponseEntity<?> crear(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(puestoService.guardar(null, body));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> actualizar(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(puestoService.guardar(id, body));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminar(@PathVariable("id") Integer id) {
        puestoService.eliminar(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Puesto eliminado"));
    }
}
