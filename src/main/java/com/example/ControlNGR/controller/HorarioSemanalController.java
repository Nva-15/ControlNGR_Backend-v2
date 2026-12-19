package com.example.ControlNGR.controller;

import com.example.ControlNGR.dto.DetalleHorarioDiaDTO;
import com.example.ControlNGR.dto.HorarioSemanalRequestDTO;
import com.example.ControlNGR.dto.HorarioSemanalResponseDTO;
import com.example.ControlNGR.dto.TurnoSemanaDTO;
import com.example.ControlNGR.service.HorarioSemanalService;
import com.example.ControlNGR.service.HorarioService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/horarios-semanales")
public class HorarioSemanalController {

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.ControlNGR.security.UsuarioActual usuarioActual;

    private static final Logger logger = LoggerFactory.getLogger(HorarioSemanalController.class);

    @Autowired
    private HorarioSemanalService horarioSemanalService;

    @Autowired
    private HorarioService horarioService;

    // ==================== BORRADORES ====================

    @Autowired
    private com.example.ControlNGR.service.AlcanceService alcanceService;

    /**
     * Las semanas sin nada publicado solo las ve quien arma el horario de alguien (su gente o su propio rol),
     * la gerencia y el admin; el resto del personal, solo las que tienen turnos publicados.
     */
    private boolean veBorradores() {
        return usuarioActual.obtener().map(u -> {
            com.example.ControlNGR.service.VistaHorario v = alcanceService.vistaHorario(u);
            return v.editaAlguno() || v.admin() || v.gerencia();
        }).orElse(false);
    }

    private static boolean esBorrador(HorarioSemanalResponseDTO semana) {
        return "borrador".equalsIgnoreCase(semana.getEstado());
    }

    private ResponseEntity<?> visible(HorarioSemanalResponseDTO semana) {
        if (esBorrador(semana) && !veBorradores()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "El horario de esa semana aún no se publica"));
        }
        return ResponseEntity.ok(semana);
    }

    // ==================== CREAR ====================

    /**
     * Generar una nueva semana de horarios
     * POST /api/horarios-semanales/generar
     * Body: { fechaInicio, fechaFin, creadoPorId, copiarDeId? }
     */
    @PostMapping("/generar")
    public ResponseEntity<?> generarSemana(@RequestBody HorarioSemanalRequestDTO request) {
        logger.info("Recibida solicitud para generar semana: fechaInicio={}, fechaFin={}, creadoPorId={}, copiarDeId={}",
                request.getFechaInicio(), request.getFechaFin(), request.getCreadoPorId(), request.getCopiarDeId());

        try {
            // Validaciones previas
            if (request.getFechaInicio() == null) {
                logger.warn("Fecha de inicio es null");
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de inicio es requerida"));
            }
            if (request.getFechaFin() == null) {
                logger.warn("Fecha de fin es null");
                return ResponseEntity.badRequest().body(Map.of("error", "La fecha de fin es requerida"));
            }
            // El creador es el usuario autenticado (null si es el administrador del sistema)
            com.example.ControlNGR.entity.Empleado creador = usuarioActual.requerido().getEmpleado();
            request.setCreadoPorId(creador != null ? creador.getId() : null);

            HorarioSemanalResponseDTO response = horarioSemanalService.generarSemana(request);
            logger.info("Semana generada exitosamente con ID: {}", response.getId());
            // Si ya existía, se devuelve la misma semana (200) para que cada responsable arme su parte
            return ResponseEntity.status(response.isExistente() ? HttpStatus.OK : HttpStatus.CREATED).body(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            logger.error("Error al generar semana: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Error inesperado al generar semana: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error interno del servidor: " + e.getMessage()));
        }
    }

    /**
     * Copiar una semana existente a nuevas fechas
     * POST /api/horarios-semanales/{id}/copiar?nuevaFechaInicio=2025-02-03
     */
    @PostMapping("/{id}/copiar")
    public ResponseEntity<?> copiarSemana(
            @PathVariable("id") Integer id,
            @RequestParam("nuevaFechaInicio") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate nuevaFechaInicio) {
        try {
            HorarioSemanalResponseDTO response = horarioSemanalService.copiarSemana(id, nuevaFechaInicio);
            return ResponseEntity.status(response.isExistente() ? HttpStatus.OK : HttpStatus.CREATED).body(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ==================== CONSULTAR ====================

    /**
     * Listar todas las semanas
     * GET /api/horarios-semanales
     */
    @GetMapping
    public ResponseEntity<?> listarTodas() {
        try {
            logger.info("Listando todas las semanas de horarios");
            List<HorarioSemanalResponseDTO> semanas = horarioSemanalService.obtenerTodas();
            if (!veBorradores()) {
                semanas = semanas.stream().filter(s -> !esBorrador(s)).toList();
            }
            logger.info("Se encontraron {} semanas", semanas.size());
            return ResponseEntity.ok(semanas);
        } catch (Exception e) {
            logger.error("Error al listar semanas: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al listar semanas: " + e.getMessage()));
        }
    }

    /**
     * Obtener semana por ID
     * GET /api/horarios-semanales/{id}
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> obtenerPorId(@PathVariable("id") Integer id) {
        try {
            HorarioSemanalResponseDTO response = horarioSemanalService.obtenerPorId(id);
            return visible(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Obtener semana vigente (la que contiene la fecha actual)
     * GET /api/horarios-semanales/vigente
     */
    @GetMapping("/vigente")
    public ResponseEntity<?> obtenerVigente() {
        try {
            HorarioSemanalResponseDTO response = horarioSemanalService.obtenerVigente();
            return visible(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Obtener semana que contiene una fecha específica
     * GET /api/horarios-semanales/por-fecha?fecha=2025-01-28
     */
    @GetMapping("/por-fecha")
    public ResponseEntity<?> obtenerPorFecha(
            @RequestParam("fecha") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        try {
            HorarioSemanalResponseDTO response = horarioSemanalService.obtenerPorFecha(fecha);
            return visible(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Obtener mi horario de la semana activa (para el dashboard del empleado)
     * GET /api/horarios-semanales/mi-horario/{empleadoId}
     */
    @GetMapping("/mi-horario/{empleadoId}")
    public ResponseEntity<?> obtenerMiHorarioVigente(@PathVariable("empleadoId") Integer empleadoId) {
        try {
            var response = horarioSemanalService.obtenerMiHorarioVigente(empleadoId);
            if (response == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "No hay horario semanal activo para la fecha actual"));
            }
            return ResponseEntity.ok(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    // ==================== ACTUALIZAR ====================

    /**
     * Actualizar un día específico del horario
     * PUT /api/horarios-semanales/detalle/{detalleId}
     * Body: { horaEntrada, horaSalida, tipoDia, turno, ... }
     */
    @PutMapping("/detalle/{detalleId}")
    public ResponseEntity<?> actualizarDetalle(
            @PathVariable("detalleId") Integer detalleId,
            @RequestBody DetalleHorarioDiaDTO request) {
        try {
            HorarioSemanalResponseDTO response = horarioSemanalService.actualizarDetalle(detalleId, request);
            return ResponseEntity.ok(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Semana completa de un colaborador en un paso
     * PUT /api/horarios-semanales/{id}/empleado/{empleadoId}
     * Body: { dias: [{ clave: "2026-10-26", tipoDia: "normal" | "descanso", turno, horaEntrada, horaSalida,
     *         horaAlmuerzoInicio, horaAlmuerzoFin, funciones: ["SP", "PRE"] }, ...], guardarComoBase }
     */
    @PutMapping("/{id}/empleado/{empleadoId}")
    public ResponseEntity<?> guardarSemanaEmpleado(
            @PathVariable("id") Integer id,
            @PathVariable("empleadoId") Integer empleadoId,
            @RequestBody TurnoSemanaDTO turno) {
        try {
            return ResponseEntity.ok(horarioService.guardarSemanaEmpleado(id, empleadoId, turno));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Actualizar múltiples días con el mismo horario
     * PUT /api/horarios-semanales/detalle/multiple
     * Body: { detalleIds: [1,2,3], horaEntrada, horaSalida, tipoDia, turno, ... }
     */
    @PutMapping("/detalle/multiple")
    public ResponseEntity<?> actualizarMultiplesDetalles(@RequestBody Map<String, Object> request) {
        try {
            @SuppressWarnings("unchecked")
            List<Integer> detalleIds = (List<Integer>) request.get("detalleIds");

            if (detalleIds == null || detalleIds.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Debe seleccionar al menos un día"));
            }

            DetalleHorarioDiaDTO datos = new DetalleHorarioDiaDTO();
            datos.setHoraEntrada((String) request.get("horaEntrada"));
            datos.setHoraSalida((String) request.get("horaSalida"));
            datos.setHoraAlmuerzoInicio((String) request.get("horaAlmuerzoInicio"));
            datos.setHoraAlmuerzoFin((String) request.get("horaAlmuerzoFin"));
            datos.setTipoDia((String) request.get("tipoDia"));
            datos.setTurno((String) request.get("turno"));
            if (request.get("funciones") instanceof List<?> funciones) {
                datos.setFunciones(funciones.stream().map(String::valueOf).toList());
            }

            HorarioSemanalResponseDTO response = horarioSemanalService.actualizarMultiplesDetalles(detalleIds, datos);
            return ResponseEntity.ok(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            logger.error("Error al actualizar múltiples detalles: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Cambiar el estado de una semana
     * PUT /api/horarios-semanales/{id}/estado
     * Body: { estado: "activo" | "borrador" | "historico" }
     */
    @PutMapping("/{id}/estado")
    public ResponseEntity<?> cambiarEstado(
            @PathVariable("id") Integer id,
            @RequestBody Map<String, String> body) {
        try {
            String nuevoEstado = body.get("estado");
            if (nuevoEstado == null || nuevoEstado.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "El estado es requerido"));
            }
            HorarioSemanalResponseDTO response = horarioSemanalService.cambiarEstado(id, nuevoEstado);
            return ResponseEntity.ok(response);
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Publicar las filas de la gente a cargo del usuario (las demás siguen como están)
     * POST /api/horarios-semanales/{id}/publicar
     */
    @PostMapping("/{id}/publicar")
    public ResponseEntity<?> publicarArea(@PathVariable("id") Integer id) {
        try {
            return ResponseEntity.ok(horarioSemanalService.publicarArea(id));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Despublicar, desde hoy, las filas de la gente a cargo del usuario
     * POST /api/horarios-semanales/{id}/despublicar
     */
    @PostMapping("/{id}/despublicar")
    public ResponseEntity<?> despublicarArea(@PathVariable("id") Integer id) {
        try {
            return ResponseEntity.ok(horarioSemanalService.despublicarArea(id));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ==================== ELIMINAR ====================

    /**
     * Eliminar una semana (solo si está en estado borrador)
     * DELETE /api/horarios-semanales/{id}
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> eliminarSemana(@PathVariable("id") Integer id) {
        try {
            horarioSemanalService.eliminarSemana(id);
            return ResponseEntity.ok(Map.of("message", "Semana eliminada correctamente"));
        } catch (com.example.ControlNGR.security.AccesoDenegadoException e) {
            throw e;
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
