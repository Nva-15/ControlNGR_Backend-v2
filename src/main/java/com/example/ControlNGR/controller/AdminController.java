package com.example.ControlNGR.controller;

import com.example.ControlNGR.dto.FeriadoLaboradoDTO;
import com.example.ControlNGR.dto.MovimientoSaldoDTO;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Panel maestro. Solo accesible con rol admin (ver WebSecurityConfig).
 * Para registrar empleados el admin usa POST /api/empleados.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final AlcanceAdminService alcanceAdminService;
    private final ParametroService parametroService;
    private final SaldoService saldoService;
    private final FeriadoLaboradoService feriadoLaboradoService;
    private final VacacionesService vacacionesService;
    private final UsuarioActual usuarioActual;
    private final RedService redService;
    private final FuncionTurnoService funcionTurnoService;
    private final TurnoCatalogoService turnoCatalogoService;
    private final ResumenAsistenciaService resumenAsistenciaService;
    private final AlertaAsistenciaService alertaAsistenciaService;

    public AdminController(AdminService adminService, ParametroService parametroService, SaldoService saldoService,
                           FeriadoLaboradoService feriadoLaboradoService, VacacionesService vacacionesService,
                           UsuarioActual usuarioActual, RedService redService, FuncionTurnoService funcionTurnoService, TurnoCatalogoService turnoCatalogoService,
                           ResumenAsistenciaService resumenAsistenciaService, AlertaAsistenciaService alertaAsistenciaService,
                           AlcanceAdminService alcanceAdminService) {
        this.alcanceAdminService = alcanceAdminService;
        this.adminService = adminService;
        this.parametroService = parametroService;
        this.saldoService = saldoService;
        this.feriadoLaboradoService = feriadoLaboradoService;
        this.vacacionesService = vacacionesService;
        this.usuarioActual = usuarioActual;
        this.redService = redService;
        this.funcionTurnoService = funcionTurnoService;
        this.turnoCatalogoService = turnoCatalogoService;
        this.resumenAsistenciaService = resumenAsistenciaService;
        this.alertaAsistenciaService = alertaAsistenciaService;
    }

    // ---------- Parametros ----------
    @GetMapping("/parametros")
    public ResponseEntity<?> parametros() {
        return ResponseEntity.ok(parametroService.listar());
    }

    @PutMapping("/parametros/{clave}")
    public ResponseEntity<?> actualizarParametro(@PathVariable("clave") String clave, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(parametroService.actualizar(clave, body.get("valor")));
    }

    // ---------- Asistencia y horarios por rol ----------
    @GetMapping("/asistencia/roles")
    public ResponseEntity<?> rolesAsistencia() {
        return ResponseEntity.ok(adminService.rolesAsistencia());
    }

    /** {marcaAsistencia, conHorario}: quien marca y quien trabaja con horario (Horarios y reporte de asistencia). */
    @PutMapping("/asistencia/roles/{id}")
    public ResponseEntity<?> configurarRolAsistencia(@PathVariable("id") Integer id, @RequestBody Map<String, Boolean> body) {
        return ResponseEntity.ok(adminService.configurarRolAsistencia(id, body.get("marcaAsistencia"), body.get("conHorario")));
    }

    /** IP con la que el servidor ve al equipo del administrador (para configurar segmentos). */
    @GetMapping("/mi-ip")
    public ResponseEntity<?> miIp(jakarta.servlet.http.HttpServletRequest request) {
        String ip = redService.ipCliente(request);
        return ResponseEntity.ok(Map.of("ip", String.valueOf(ip), "dentroDeRed", redService.ipPermitida(ip)));
    }

    // ---------- Segmentos de red ----------
    @GetMapping("/segmentos-red")
    public ResponseEntity<?> segmentos() {
        return ResponseEntity.ok(adminService.segmentos());
    }

    @PostMapping("/segmentos-red")
    public ResponseEntity<?> crearSegmento(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.guardarSegmento(null, body));
    }

    @PutMapping("/segmentos-red/{id}")
    public ResponseEntity<?> actualizarSegmento(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.guardarSegmento(id, body));
    }

    @DeleteMapping("/segmentos-red/{id}")
    public ResponseEntity<?> eliminarSegmento(@PathVariable("id") Integer id) {
        adminService.eliminarSegmento(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Segmento eliminado"));
    }

    // ---------- Feriados ----------
    @GetMapping("/feriados")
    public ResponseEntity<?> feriados(@RequestParam(value = "anio", required = false) Integer anio) {
        return ResponseEntity.ok(adminService.feriados(anio));
    }

    @PostMapping("/feriados")
    public ResponseEntity<?> crearFeriado(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.guardarFeriado(null, body));
    }

    /** {origen, destino, simular, ids?}: copia los feriados de un año a otro (Semana Santa se recalcula). */
    @PostMapping("/feriados/copiar")
    public ResponseEntity<?> copiarFeriados(@RequestBody Map<String, Object> body) {
        Integer origen = body.get("origen") == null ? null : Integer.valueOf(body.get("origen").toString());
        Integer destino = body.get("destino") == null ? null : Integer.valueOf(body.get("destino").toString());
        boolean simular = Boolean.parseBoolean(String.valueOf(body.get("simular")));
        List<Integer> ids = body.get("ids") instanceof List<?> l
                ? l.stream().map(x -> Integer.valueOf(x.toString())).toList() : null;
        return ResponseEntity.ok(adminService.copiarFeriados(origen, destino, simular, ids));
    }

    @PutMapping("/feriados/{id}")
    public ResponseEntity<?> actualizarFeriado(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.guardarFeriado(id, body));
    }

    @DeleteMapping("/feriados/{id}")
    public ResponseEntity<?> eliminarFeriado(@PathVariable("id") Integer id) {
        return ResponseEntity.ok(Map.of("success", true, "message", adminService.eliminarFeriado(id)));
    }

    // ---------- Departamentos ----------
    @GetMapping("/departamentos")
    public ResponseEntity<?> departamentos() {
        return ResponseEntity.ok(adminService.departamentos());
    }

    @PostMapping("/departamentos")
    public ResponseEntity<?> crearDepartamento(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.guardarDepartamento(null, body));
    }

    @PutMapping("/departamentos/{id}")
    public ResponseEntity<?> actualizarDepartamento(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.guardarDepartamento(id, body));
    }

    // ---------- Roles y reglas de aprobacion ----------
    @GetMapping("/tipos-usuario")
    public ResponseEntity<?> tiposUsuario() {
        return ResponseEntity.ok(adminService.tiposUsuario());
    }

    @PostMapping("/tipos-usuario")
    public ResponseEntity<?> crearTipoUsuario(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.crearTipoUsuario(body));
    }

    @DeleteMapping("/tipos-usuario/{id}")
    public ResponseEntity<?> eliminarTipoUsuario(@PathVariable("id") Integer id) {
        adminService.eliminarTipoUsuario(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Rol eliminado"));
    }

    @PutMapping("/tipos-usuario/{id}")
    public ResponseEntity<?> actualizarTipoUsuario(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.actualizarTipoUsuario(id, body));
    }

    @GetMapping("/reglas-aprobacion")
    public ResponseEntity<?> reglas() {
        return ResponseEntity.ok(adminService.reglasAprobacion());
    }

    @PostMapping("/reglas-aprobacion")
    public ResponseEntity<?> crearRegla(@RequestBody Map<String, Integer> body) {
        adminService.crearRegla(body.get("solicitanteId"), body.get("aprobadorId"));
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.reglasAprobacion());
    }

    @DeleteMapping("/reglas-aprobacion/{id}")
    public ResponseEntity<?> eliminarRegla(@PathVariable("id") Integer id) {
        adminService.eliminarRegla(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Regla eliminada"));
    }

    // ---------- Alcance de responsabilidad: quién gestiona / ve a quién ----------
    @GetMapping("/reglas-alcance")
    public ResponseEntity<?> reglasAlcance(@RequestParam(value = "permiso", defaultValue = "GESTIONA") String permiso) {
        return ResponseEntity.ok(alcanceAdminService.reglas(permiso));
    }

    @PostMapping("/reglas-alcance")
    public ResponseEntity<?> crearReglaAlcance(@RequestBody Map<String, Object> body) {
        String permiso = String.valueOf(body.getOrDefault("permiso", "GESTIONA"));
        alcanceAdminService.crearRegla(entero(body.get("responsableId")), entero(body.get("aCargoId")), permiso);
        return ResponseEntity.status(HttpStatus.CREATED).body(alcanceAdminService.reglas(permiso));
    }

    @DeleteMapping("/reglas-alcance/{id}")
    public ResponseEntity<?> eliminarReglaAlcance(@PathVariable("id") Integer id) {
        alcanceAdminService.eliminarRegla(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Regla eliminada"));
    }

    @GetMapping("/alcance-empleados")
    public ResponseEntity<?> alcanceEmpleados() {
        return ResponseEntity.ok(alcanceAdminService.excepciones());
    }

    @PostMapping("/alcance-empleados")
    public ResponseEntity<?> crearAlcanceEmpleado(@RequestBody Map<String, Object> body) {
        alcanceAdminService.crearExcepcion(entero(body.get("empleadoId")), entero(body.get("tipoUsuarioId")),
                String.valueOf(body.getOrDefault("permiso", "GESTIONA")), String.valueOf(body.get("efecto")));
        return ResponseEntity.status(HttpStatus.CREATED).body(alcanceAdminService.excepciones());
    }

    @DeleteMapping("/alcance-empleados/{id}")
    public ResponseEntity<?> eliminarAlcanceEmpleado(@PathVariable("id") Integer id) {
        alcanceAdminService.eliminarExcepcion(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Excepción eliminada"));
    }

    // ---------- Arman el horario de su propio rol ----------
    @GetMapping("/propio-rol")
    public ResponseEntity<?> propioRol() {
        return ResponseEntity.ok(alcanceAdminService.propioRol());
    }

    @PutMapping("/propio-rol/{empleadoId}")
    public ResponseEntity<?> marcarPropioRol(@PathVariable("empleadoId") Integer empleadoId,
                                             @RequestBody Map<String, Object> body) {
        alcanceAdminService.marcarPropioRol(empleadoId, Boolean.TRUE.equals(body.get("valor")));
        return ResponseEntity.ok(alcanceAdminService.propioRol());
    }

    private static Integer entero(Object valor) {
        if (valor instanceof Number n) return n.intValue();
        if (valor instanceof String s && !s.isBlank()) {
            try { return Integer.valueOf(s.trim()); } catch (NumberFormatException ignored) { return null; }
        }
        return null;
    }

    // ---------- Tipos de solicitud y motivos de licencia ----------
    @GetMapping("/tipos-solicitud")
    public ResponseEntity<?> tiposSolicitud() {
        return ResponseEntity.ok(adminService.tiposSolicitud());
    }

    @PutMapping("/tipos-solicitud/{id}")
    public ResponseEntity<?> actualizarTipoSolicitud(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.actualizarTipoSolicitud(id, body));
    }

    @GetMapping("/motivos-licencia")
    public ResponseEntity<?> motivosLicencia() {
        return ResponseEntity.ok(adminService.motivosLicencia());
    }

    @PostMapping("/motivos-licencia")
    public ResponseEntity<?> crearMotivo(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.guardarMotivoLicencia(null, body));
    }

    @PutMapping("/motivos-licencia/{id}")
    public ResponseEntity<?> actualizarMotivo(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.guardarMotivoLicencia(id, body));
    }

    /**
     * Vuelve a calcular el resumen de asistencia (dashboard y récords) desde una fecha, en segundo plano.
     * Útil si se corrigieron horarios o marcaciones antiguas; lo reciente se actualiza solo.
     */
    @PostMapping("/reportes/recalcular")
    public ResponseEntity<?> recalcularResumen(@RequestBody(required = false) Map<String, Object> body) {
        Object desde = body == null ? null : body.get("desde");
        LocalDate inicio = desde == null || desde.toString().isBlank() ? null : LocalDate.parse(desde.toString());
        Thread hilo = new Thread(() -> {
            if (inicio == null) resumenAsistenciaService.recalcularHistorial(); else resumenAsistenciaService.recalcularDesde(inicio);
        }, "resumen-asistencia-manual");
        hilo.setDaemon(true);
        hilo.start();
        return ResponseEntity.accepted().body(Map.of("mensaje", "Recalculando el resumen de asistencia"
                + (inicio == null ? " de todo el historial" : " desde " + inicio) + ". Puede tardar unos minutos."));
    }

    @GetMapping("/alertas-asistencia")
    public ResponseEntity<?> alertasAsistencia() {
        return ResponseEntity.ok(alertaAsistenciaService.configuracion());
    }

    /** Body: [{ tipo, activa, umbral, periodo: MES | SEMANA }, ...] */
    @PutMapping("/alertas-asistencia")
    public ResponseEntity<?> guardarAlertasAsistencia(@RequestBody List<AlertaAsistenciaService.Config> cambios) {
        return ResponseEntity.ok(alertaAsistenciaService.guardar(cambios));
    }

    @GetMapping("/funciones-turno")
    public ResponseEntity<?> funcionesTurno() {
        return ResponseEntity.ok(funcionTurnoService.listar());
    }

    @PostMapping("/funciones-turno")
    public ResponseEntity<?> crearFuncionTurno(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(funcionTurnoService.guardar(null, body));
    }

    @PutMapping("/funciones-turno/{id}")
    public ResponseEntity<?> actualizarFuncionTurno(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(funcionTurnoService.guardar(id, body));
    }

    // ---------- Catálogo de turnos ----------
    @GetMapping("/turnos-catalogo")
    public ResponseEntity<?> turnosCatalogo() {
        return ResponseEntity.ok(turnoCatalogoService.listar());
    }

    @PostMapping("/turnos-catalogo")
    public ResponseEntity<?> crearTurnoCatalogo(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(turnoCatalogoService.guardar(null, body));
    }

    @PutMapping("/turnos-catalogo/{id}")
    public ResponseEntity<?> actualizarTurnoCatalogo(@PathVariable("id") Integer id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(turnoCatalogoService.guardar(id, body));
    }

    @DeleteMapping("/turnos-catalogo/{id}")
    public ResponseEntity<?> eliminarTurnoCatalogo(@PathVariable("id") Integer id) {
        turnoCatalogoService.eliminar(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Turno eliminado del catálogo"));
    }

    // ---------- Usuarios ----------
    @GetMapping("/usuarios")
    public ResponseEntity<?> usuarios() {
        return ResponseEntity.ok(adminService.usuarios());
    }

    @PutMapping("/usuarios/{id}/rol")
    public ResponseEntity<?> cambiarRol(@PathVariable("id") Integer id, @RequestBody Map<String, String> body) {
        adminService.cambiarRol(id, body.get("rol"));
        return ResponseEntity.ok(Map.of("success", true, "message", "Rol actualizado"));
    }

    @PatchMapping("/usuarios/{id}/estado")
    public ResponseEntity<?> cambiarEstado(@PathVariable("id") Integer id, @RequestBody Map<String, Boolean> body) {
        adminService.cambiarEstadoUsuario(id, Boolean.TRUE.equals(body.get("activo")));
        return ResponseEntity.ok(Map.of("success", true, "message", "Estado actualizado"));
    }

    @PostMapping("/usuarios/{id}/restablecer-password")
    public ResponseEntity<?> restablecerPassword(@PathVariable("id") Integer id, @RequestBody Map<String, String> body) {
        adminService.restablecerPassword(id, body.get("passwordNueva"));
        return ResponseEntity.ok(Map.of("success", true,
                "message", "Contraseña restablecida. El usuario deberá cambiarla al ingresar."));
    }

    // ---------- Saldos ----------
    @GetMapping("/saldos")
    public ResponseEntity<?> saldos() {
        return ResponseEntity.ok(adminService.saldosTodos());
    }

    @GetMapping("/saldos/pagina")
    public ResponseEntity<?> saldosPagina(@RequestParam(value = "q", required = false) String q,
                                          @RequestParam(value = "estado", required = false) String estado,
                                          @RequestParam(value = "departamentoId", required = false) Integer departamentoId,
                                          @RequestParam(value = "rol", required = false) String rol,
                                          @RequestParam(value = "pagina", required = false) Integer pagina,
                                          @RequestParam(value = "tamano", required = false) Integer tamano) {
        return ResponseEntity.ok(adminService.saldosPagina(q, estado, departamentoId, rol, pagina, tamano));
    }

    @GetMapping("/saldos/{empleadoId}/movimientos")
    public ResponseEntity<List<MovimientoSaldoDTO>> movimientos(@PathVariable("empleadoId") Integer empleadoId,
                                                                @RequestParam(value = "tipo", required = false) String tipo) {
        return ResponseEntity.ok(saldoService.movimientos(empleadoId, SaldoController.parseTipo(tipo))
                .stream().map(MovimientoSaldoDTO::de).toList());
    }

    /** Body: { empleadoId, vacaciones?, compensacion?, observacion? } */
    @PostMapping("/saldos/carga-inicial")
    public ResponseEntity<?> cargaInicial(@RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.cargaInicial(
                toInt(body.get("empleadoId")), toDecimal(body.get("vacaciones")),
                toDecimal(body.get("compensacion")), (String) body.get("observacion")));
    }

    /** Body: { empleadoId, tipoSaldo: VACACIONES|COMPENSACION, dias: (+/-), observacion } */
    @PostMapping("/saldos/ajuste")
    public ResponseEntity<?> ajuste(@RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(adminService.ajustarSaldo(
                toInt(body.get("empleadoId")), SaldoController.parseTipo((String) body.get("tipoSaldo")),
                toDecimal(body.get("dias")), (String) body.get("observacion")));
    }

    // ---------- Feriados laborados y vacaciones ----------
    @GetMapping("/feriados-laborados")
    public ResponseEntity<?> feriadosLaborados(@RequestParam(value = "empleadoId", required = false) Integer empleadoId) {
        return ResponseEntity.ok(feriadoLaboradoService.listar(empleadoId).stream().map(FeriadoLaboradoDTO::de).toList());
    }

    @PostMapping("/feriados-laborados/{id}/revertir")
    public ResponseEntity<?> revertirFeriadoLaborado(@PathVariable("id") Integer id, @RequestBody(required = false) Map<String, String> body) {
        String motivo = body != null ? body.get("motivo") : null;
        return ResponseEntity.ok(FeriadoLaboradoDTO.de(feriadoLaboradoService.revertir(id, motivo, usuarioActual.requerido())));
    }

    /** Ejecuta ahora el abono de aniversarios (normalmente corre solo cada dia a las 00:15). */
    @PostMapping("/vacaciones/procesar")
    public ResponseEntity<?> procesarVacaciones() {
        int abonados = vacacionesService.procesarAniversarios(LocalDate.now());
        return ResponseEntity.ok(Map.of("success", true, "periodosAbonados", abonados));
    }

    private static Integer toInt(Object v) {
        if (v == null) throw new IllegalArgumentException("empleadoId es requerido");
        return v instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(v));
    }

    private static BigDecimal toDecimal(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Valor numerico no valido: " + v);
        }
    }
}
