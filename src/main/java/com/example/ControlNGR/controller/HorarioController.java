package com.example.ControlNGR.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.example.ControlNGR.dto.HorarioRequestDTO;
import com.example.ControlNGR.dto.HorarioResponseDTO;
import com.example.ControlNGR.dto.HorarioSemanalDTO;
import com.example.ControlNGR.dto.TurnoSemanaDTO;
import com.example.ControlNGR.service.FuncionTurnoService;
import com.example.ControlNGR.service.TurnoCatalogoService;
import com.example.ControlNGR.service.HorarioService;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/horarios")
public class HorarioController {

    @Autowired
    private HorarioService horarioService;

    @Autowired
    private FuncionTurnoService funcionTurnoService;

    @Autowired
    private TurnoCatalogoService turnoCatalogoService;

    @GetMapping
    public ResponseEntity<List<HorarioResponseDTO>> obtenerTodos() {
        return ResponseEntity.ok(horarioService.obtenerTodos());
    }

    // Vista consolidada de todos los empleados con sus horarios semanales
    @GetMapping("/consolidado")
    public ResponseEntity<List<HorarioSemanalDTO>> obtenerVistaConsolidada(
            @RequestParam(value = "rol", required = false) String rol) {
        return ResponseEntity.ok(horarioService.obtenerVistaConsolidada(rol));
    }

    /** Duración de la jornada por turno y refrigerio por defecto (para calcular la salida al armar horarios). */
    @GetMapping("/configuracion-turnos")
    public ResponseEntity<Map<String, Object>> configuracionTurnos() {
        return ResponseEntity.ok(horarioService.configuracionTurnos());
    }

    /** Catálogo de funciones de turno (LT, SP, PRE...), con las inactivas para mostrar las ya asignadas. */
    @GetMapping("/funciones-turno")
    public ResponseEntity<?> funcionesTurno() {
        return ResponseEntity.ok(funcionTurnoService.listar());
    }

    /** Catálogo de turnos que ofrece el editor de horarios (se administra en el panel admin). */
    @GetMapping("/turnos-catalogo")
    public ResponseEntity<?> turnosCatalogo() {
        return ResponseEntity.ok(turnoCatalogoService.listar());
    }

    /** "Otro turno" del editor: lo agrega al catálogo (o devuelve el igual que ya exista). Gestión y admin. */
    @PostMapping("/turnos-catalogo")
    public ResponseEntity<?> agregarTurnoCatalogo(@RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(turnoCatalogoService.agregarDesdeEditor(body));
    }

    /** Horario base. Body: { dias: [{ clave: "lunes", tipoDia: "normal" | "descanso", turno, horaEntrada, horaSalida, horaAlmuerzoInicio, horaAlmuerzoFin, funciones: ["SP"] }, ...] } */
    @PutMapping("/empleado/{empleadoId}/base")
    public ResponseEntity<?> guardarHorarioBase(@PathVariable("empleadoId") Integer empleadoId,
                                                @RequestBody TurnoSemanaDTO turno) {
        try {
            return ResponseEntity.ok(horarioService.guardarHorarioBase(empleadoId, turno));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> obtenerPorId(@PathVariable("id") Integer id) {
        try {
            return ResponseEntity.ok(horarioService.obtenerPorId(id));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/empleado/{empleadoId}")
    public ResponseEntity<?> obtenerPorEmpleado(@PathVariable("empleadoId") Integer empleadoId) {
        try {
            return ResponseEntity.ok(horarioService.obtenerPorEmpleado(empleadoId));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    // Obtener vista consolidada semanal de un empleado individual
    @GetMapping("/empleado/{empleadoId}/semanal")
    public ResponseEntity<?> obtenerHorarioSemanalEmpleado(@PathVariable("empleadoId") Integer empleadoId) {
        try {
            return ResponseEntity.ok(horarioService.obtenerHorarioSemanalEmpleado(empleadoId));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<?> crearHorario(@RequestBody HorarioRequestDTO request) {
        try {
            HorarioResponseDTO response = horarioService.crearHorario(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al crear horario: " + e.getMessage()));
        }
    }

    // Crear o actualizar horario de un dia especifico para un empleado
    @PutMapping("/empleado/{empleadoId}/dia/{diaSemana}")
    public ResponseEntity<?> crearOActualizarHorarioDia(
            @PathVariable("empleadoId") Integer empleadoId,
            @PathVariable("diaSemana") String diaSemana,
            @RequestBody HorarioRequestDTO request) {
        try {
            HorarioResponseDTO response = horarioService.crearOActualizarHorarioDia(empleadoId, diaSemana, request);
            return ResponseEntity.ok(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al guardar horario: " + e.getMessage()));
        }
    }

    // Aplicar el mismo horario a multiples dias de un empleado
    @PutMapping("/empleado/{empleadoId}/dias-multiples")
    public ResponseEntity<?> aplicarHorarioMultiplesDias(
            @PathVariable("empleadoId") Integer empleadoId,
            @RequestBody HorarioRequestDTO request) {
        try {
            if (request.getDias() == null || request.getDias().isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Debe especificar al menos un dia"));
            }

            List<HorarioResponseDTO> response = horarioService.aplicarHorarioMultiplesDias(
                    empleadoId, request.getDias(), request);

            return ResponseEntity.ok(Map.of(
                    "message", "Horario aplicado a " + request.getDias().size() + " dia(s) correctamente",
                    "horarios", response
            ));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al aplicar horario: " + e.getMessage()));
        }
    }

    @PostMapping("/semana/{empleadoId}")
    public ResponseEntity<?> crearHorariosSemana(
            @PathVariable("empleadoId") Integer empleadoId,
            @RequestBody HorarioRequestDTO plantilla) {
        try {
            List<HorarioResponseDTO> response = horarioService.crearHorariosSemana(empleadoId, plantilla);
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                    "message", "Horarios de semana creados correctamente",
                    "horarios", response
            ));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al crear horarios: " + e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> actualizarHorario(
            @PathVariable("id") Integer id,
            @RequestBody HorarioRequestDTO request) {
        try {
            HorarioResponseDTO response = horarioService.actualizarHorario(id, request);
            return ResponseEntity.ok(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al actualizar horario: " + e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminarHorario(@PathVariable("id") Integer id) {
        try {
            horarioService.eliminarHorario(id);
            return ResponseEntity.ok(Map.of("message", "Horario eliminado correctamente"));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al eliminar horario: " + e.getMessage()));
        }
    }

    @DeleteMapping("/empleado/{empleadoId}")
    public ResponseEntity<?> eliminarHorariosPorEmpleado(@PathVariable("empleadoId") Integer empleadoId) {
        try {
            horarioService.eliminarHorariosPorEmpleado(empleadoId);
            return ResponseEntity.ok(Map.of("message", "Horarios del empleado eliminados correctamente"));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al eliminar horarios: " + e.getMessage()));
        }
    }
}
