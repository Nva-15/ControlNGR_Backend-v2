package com.example.ControlNGR.controller;

import com.example.ControlNGR.service.MantenimientoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Estado del mantenimiento (público): responde aunque la base de datos se esté restaurando. */
@RestController
public class MantenimientoController {

    private final MantenimientoService mantenimiento;

    public MantenimientoController(MantenimientoService mantenimiento) {
        this.mantenimiento = mantenimiento;
    }

    @GetMapping("/api/mantenimiento")
    public ResponseEntity<?> estado() {
        return ResponseEntity.ok(mantenimiento.estadoPublico());
    }
}
