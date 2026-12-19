package com.example.ControlNGR.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.example.ControlNGR.dto.Pagina;
import com.example.ControlNGR.dto.EmpleadoRequestDTO;
import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.Puesto;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.repository.DepartamentoRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.service.AlcanceService;
import com.example.ControlNGR.service.EmpleadoService;
import com.example.ControlNGR.service.PuestoService;

/**
 * Gestion de empleados. Permisos:
 * admin y gerencia (director/gerente/jefe) sobre todos; supervisor sobre tecnico/hd/noc/bo;
 * gestor sobre asistentes; cada uno sobre su propio perfil (solo edicion).
 * Solo admin y gerencia pueden crear empleados y cambiar rol, usuario o contraseña.
 */
@RestController
@RequestMapping("/api/empleados")
public class EmpleadoController {

    private static final Logger logger = LoggerFactory.getLogger(EmpleadoController.class);

    private final EmpleadoService empleadoService;
    private final UsuarioActual usuarioActual;
    private final DepartamentoRepository departamentoRepository;
    private final TipoUsuarioRepository tipoUsuarioRepository;
    private final ObjectMapper objectMapper;
    private final PuestoService puestoService;
    private final AlcanceService alcanceService;

    /** Datos que solo ven el propio colaborador, quienes lo administran y el admin (Ley 29733). */
    private static final Set<String> DATOS_RESERVADOS = Set.of("tipoDocumento", "dni", "username", "usuarioActivo");

    public EmpleadoController(EmpleadoService empleadoService, UsuarioActual usuarioActual,
                              DepartamentoRepository departamentoRepository,
                              TipoUsuarioRepository tipoUsuarioRepository, ObjectMapper objectMapper,
                              PuestoService puestoService, AlcanceService alcanceService) {
        this.alcanceService = alcanceService;
        this.puestoService = puestoService;
        this.objectMapper = objectMapper;
        this.empleadoService = empleadoService;
        this.usuarioActual = usuarioActual;
        this.departamentoRepository = departamentoRepository;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
    }

    /**
     * Puestos que quien consulta puede asignar al registrar o editar a alguien: activos, de departamentos
     * activos y con un rol que puede asignar (el supervisor, solo puestos de personal operativo).
     */
    @GetMapping("/puestos")
    public ResponseEntity<?> puestos() {
        return ResponseEntity.ok(puestoService.asignables(usuarioActual.requerido().getRol()));
    }

    /** Departamentos activos (para formularios y filtros). */
    @GetMapping("/departamentos")
    public ResponseEntity<?> departamentos(@RequestParam(value = "incluirInactivos", required = false) Boolean incluirInactivos) {
        // Los desactivados solo se piden para filtrar y mostrar al personal que quedó en ellos
        boolean todos = Boolean.TRUE.equals(incluirInactivos);
        return ResponseEntity.ok(departamentoRepository.findAllByOrderByNombreAsc().stream()
                .filter(d -> todos || Boolean.TRUE.equals(d.getActivo()))
                .map(d -> {
                    // Incluye cómo se dibuja en el organigrama (lo ve todo el personal)
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", d.getId());
                    m.put("nombre", d.getNombre());
                    m.put("activo", Boolean.TRUE.equals(d.getActivo()));
                    m.put("organigramaFila", d.getOrganigramaFila());
                    m.put("organigramaOrden", d.getOrganigramaOrden());
                    m.put("organigramaColor", d.getOrganigramaColor());
                    m.put("organigramaIcono", d.getOrganigramaIcono());
                    return m;
                })
                .toList());
    }

    /** Roles asignables a empleados (sin el rol admin del sistema), con su configuracion de asistencia. */
    @GetMapping("/roles")
    public ResponseEntity<?> roles() {
        return ResponseEntity.ok(tipoUsuarioRepository.findAllByOrderByNivelJerarquiaDesc().stream()
                .filter(t -> !Boolean.TRUE.equals(t.getEsSistema()) && Boolean.TRUE.equals(t.getActivo()))
                .map(t -> Map.of("codigo", t.getCodigo(), "nombre", t.getNombre(), "nivel", t.getNivelJerarquia(),
                        "marcaAsistencia", Boolean.TRUE.equals(t.getMarcaAsistencia()), "conHorario", t.tieneHorario()))
                .toList());
    }

    /**
     * Vista de un empleado segun quien consulta: el DNI y el usuario (que es el DNI) solo los ven
     * el propio colaborador, quienes lo administran y el admin. El resto del personal ve los datos
     * del directorio (nombre, cargo, area, foto, cumpleaños).
     */
    private Object vista(Empleado empleado, Usuario lector) {
        return vista(empleado, lector, alcanceService.rolesQueGestiona(lector));
    }

    /** gestionados: roles que gestiona el lector, calculados una sola vez por pedido en las listas. */
    private Object vista(Empleado empleado, Usuario lector, Set<String> gestionados) {
        String rol = empleado.getRol();
        if (Roles.esAdmin(lector.getRol()) || (rol != null && gestionados.contains(rol.toLowerCase()))) {
            // Quien lo administra ve además su acceso: último ingreso y si debe cambiar la contraseña
            Map<String, Object> m = objectMapper.convertValue(empleado, new TypeReference<LinkedHashMap<String, Object>>() {});
            m.put("ultimoAcceso", empleado.getUltimoAcceso());
            m.put("debeCambiarPassword", empleado.getDebeCambiarPassword());
            return m;
        }
        if (esMismoPerfil(lector, empleado)) {
            return empleado;
        }
        Map<String, Object> m = objectMapper.convertValue(empleado, new TypeReference<LinkedHashMap<String, Object>>() {});
        DATOS_RESERVADOS.forEach(m::remove);
        return m;
    }

    private List<Object> vistas(List<Empleado> empleados) {
        Usuario lector = usuarioActual.requerido();
        Set<String> gestionados = alcanceService.rolesQueGestiona(lector);
        return empleados.stream().map(e -> vista(e, lector, gestionados)).toList();
    }

    /** Obtiene todos los empleados. */
    @GetMapping
    public ResponseEntity<List<Object>> getAllEmpleados() {
        return ResponseEntity.ok(vistas(empleadoService.findAll()));
    }

    /**
     * Empleados por paginas con filtros (el servidor filtra; la pantalla recibe solo lo que muestra).
     * estado: activos (por defecto, empleado y departamento activos), inactivos, depto_inactivo o todos. Con exportar=true se aceptan hasta 5000 por pagina.
     * Para el admin y la gestion incluye si tiene rostro registrado.
     */
    @GetMapping("/pagina")
    public ResponseEntity<?> pagina(@RequestParam(value = "q", required = false) String q,
                                    @RequestParam(value = "departamentoId", required = false) Integer departamentoId,
                                    @RequestParam(value = "rol", required = false) String rol,
                                    @RequestParam(value = "estado", required = false) String estado,
                                    @RequestParam(value = "pagina", required = false) Integer pagina,
                                    @RequestParam(value = "tamano", required = false) Integer tamano,
                                    @RequestParam(value = "exportar", required = false) Boolean exportar) {
        Usuario lector = usuarioActual.requerido();
        var page = empleadoService.buscarPagina(q, estado, departamentoId, rol, lector,
                Pagina.pedido(pagina, tamano, Boolean.TRUE.equals(exportar)));
        boolean verRostro = Roles.esAdmin(lector.getRol()) || Roles.esGestion(lector.getRol());
        Set<Integer> conRostro = verRostro ? empleadoService.conRostroEntre(page.getContent()) : Set.of();
        Set<String> gestionados = alcanceService.rolesQueGestiona(lector);
        List<Object> contenido = page.getContent().stream().map(e -> {
            Object v = vista(e, lector, gestionados);
            if (!verRostro) return v;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = v instanceof Map<?, ?> mapa ? new LinkedHashMap<>((Map<String, Object>) mapa)
                    : objectMapper.convertValue(v, new TypeReference<LinkedHashMap<String, Object>>() {});
            m.put("rostroRegistrado", conRostro.contains(e.getId()));
            return (Object) m;
        }).toList();
        return ResponseEntity.ok(Pagina.de(page, contenido));
    }

    /** Obtiene un empleado por ID. */
    @GetMapping("/{id}")
    public ResponseEntity<?> getEmpleadoById(@PathVariable("id") Integer id) {
        Optional<Empleado> empleado = empleadoService.findById(id);
        if (empleado.isPresent()) {
            return ResponseEntity.ok(vista(empleado.get(), usuarioActual.requerido()));
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Empleado no encontrado"));
    }

    /** Crea un nuevo empleado con su usuario (usuario y contraseña inicial: DNI). */
    @PostMapping
    public ResponseEntity<?> createEmpleado(@RequestBody EmpleadoRequestDTO datos) {
        Usuario editor = usuarioActual.requerido();
        if (!Roles.puedeCrearEmpleados(editor.getRol())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Solo el administrador, gerencia o un supervisor pueden registrar empleados"));
        }
        if (!puedeGestionarAcceso(editor)) {
            // El supervisor no define usuario ni contraseña: se usan el DNI y la contraseña inicial
            datos.setUsername(null);
            datos.setPassword(null);
        }
        try {
            // El rol lo define el puesto
            Puesto puesto = empleadoService.puestoAsignable(datos.getPuestoId(), null);
            if (!Roles.puedeAsignarRol(editor.getRol(), puesto.getRol())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "No puede registrar empleados en el puesto " + puesto.getNombre()
                                + " (rol " + puesto.getRolNombre() + ")"));
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(empleadoService.crearEmpleado(datos));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** Actualiza un empleado existente. */
    @PutMapping("/{id}")
    public ResponseEntity<?> updateEmpleado(@PathVariable("id") Integer id, @RequestBody EmpleadoRequestDTO datos) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> objetivoOpt = empleadoService.findById(id);
        if (objetivoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Empleado no encontrado"));
        }
        if (!puedeEditarEmpleado(editor, objetivoOpt.get())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tiene permisos para editar este empleado"));
        }
        Empleado objetivo = objetivoOpt.get();
        boolean propio = esMismoPerfil(editor, objetivo);
        try {
            // Cambio de puesto: su rol pasa a ser el del puesto, y quien edita debe poder asignarlo
            if (!propio && datos.getPuestoId() != null && !datos.getPuestoId().equals(objetivo.getPuestoId())) {
                Puesto puesto = empleadoService.puestoAsignable(datos.getPuestoId(), objetivo);
                if (!puesto.getRol().equalsIgnoreCase(objetivo.getRol()) && !Roles.puedeAsignarRol(editor.getRol(), puesto.getRol())) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("error", "No puede asignar el puesto " + puesto.getNombre()
                                    + " (rol " + puesto.getRolNombre() + ")"));
                }
            }
            // En su propio registro solo se cambian datos personales (no puesto, estado ni ingreso)
            // El puesto (y con él el rol) lo cambia quien administra a la persona y puede asignar el nuevo
            // (validado arriba): admin, gerencia o el supervisor entre puestos de personal operativo
            return ResponseEntity.ok(empleadoService.actualizarEmpleado(id, datos,
                    !propio && puedeGestionarAcceso(editor), !propio, propio));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private boolean esMismoPerfil(Usuario editor, Empleado objetivo) {
        return editor.getEmpleado() != null && editor.getEmpleado().getId().equals(objetivo.getId());
    }

    private boolean puedeGestionarAcceso(Usuario editor) {
        return Roles.esAdmin(editor.getRol()) || Roles.esGerencia(editor.getRol());
    }

    private boolean puedeEditarEmpleado(Usuario editor, Empleado objetivo) {
        return esMismoPerfil(editor, objetivo) || alcanceService.gestiona(editor, objetivo.getRol());
    }

    private boolean puedeEliminarEmpleado(Usuario editor, Empleado objetivo) {
        return !esMismoPerfil(editor, objetivo) && alcanceService.gestiona(editor, objetivo.getRol());
    }

    private boolean puedeModificarEstado(Usuario editor, Empleado objetivo) {
        return !esMismoPerfil(editor, objetivo) && alcanceService.gestiona(editor, objetivo.getRol());
    }

    /** Elimina un empleado. */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteEmpleado(@PathVariable("id") Integer id) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> empleadoOpt = empleadoService.findById(id);
        if (empleadoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Empleado no encontrado"));
        }
        if (esMismoPerfil(editor, empleadoOpt.get())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "No puede eliminarse a sí mismo"));
        }
        if (!puedeEliminarEmpleado(editor, empleadoOpt.get())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tiene permisos para eliminar este empleado"));
        }
        try {
            empleadoService.deleteById(id);
            return ResponseEntity.ok(Map.of("message", "Empleado eliminado permanentemente"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            logger.error("Error al eliminar el empleado {}", id, e);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",
                    "No se puede eliminar: el empleado tiene registros asociados. Desactívelo en su lugar."));
        }
    }

    /** Busca empleados por nombre. */
    @GetMapping("/buscar")
    public ResponseEntity<List<Object>> buscarEmpleados(@RequestParam("nombre") String nombre) {
        List<Empleado> empleados = empleadoService.findAll().stream()
                .filter(e -> e.getNombre().toLowerCase().contains(nombre.toLowerCase()))
                .toList();
        return ResponseEntity.ok(vistas(empleados));
    }

    /** Obtiene empleados por rol. */
    @GetMapping("/rol/{rol}")
    public ResponseEntity<List<Object>> getEmpleadosByRol(@PathVariable("rol") String rol) {
        return ResponseEntity.ok(vistas(empleadoService.findByRol(rol)));
    }

    /** Obtiene el perfil del usuario autenticado. */
    @GetMapping("/mi-perfil")
    public ResponseEntity<?> getMiPerfil() {
        Optional<Usuario> usuario = usuarioActual.obtener();
        if (usuario.isPresent() && usuario.get().getEmpleado() != null) {
            return ResponseEntity.ok(usuario.get().getEmpleado());
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "No autorizado"));
    }

    /** Actualiza el perfil de un empleado. */
    @PutMapping("/actualizar-perfil/{id}")
    public ResponseEntity<?> actualizarPerfil(@PathVariable("id") Integer id, @RequestBody Map<String, Object> datos) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> objetivo = empleadoService.findById(id);
        if (objetivo.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Empleado no encontrado", "success", false));
        }
        if (!puedeEditarEmpleado(editor, objetivo.get())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tiene permisos para editar este empleado", "success", false));
        }
        try {
            empleadoService.actualizarPerfil(id, datos);
            return ResponseEntity.ok(Map.of("message", "Perfil actualizado correctamente", "success", true));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "success", false));
        }
    }

    /** Restablece la contraseña (admin o gerencia). El empleado debera cambiarla al ingresar. */
    @PostMapping("/cambiar-password-admin/{id}")
    public ResponseEntity<?> cambiarPasswordAdmin(@PathVariable("id") Integer id, @RequestBody Map<String, String> request) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> objetivo = empleadoService.findById(id);
        if (!puedeGestionarAcceso(editor) || objetivo.isEmpty()
                || !puedeModificarEstado(editor, objetivo.get())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tiene permisos para restablecer esta contraseña", "success", false));
        }
        try {
            boolean cambiado = empleadoService.cambiarPasswordAdmin(id, request.get("passwordNueva"));
            if (cambiado) {
                return ResponseEntity.ok(Map.of("message", "Contraseña restablecida. Deberá cambiarla al ingresar.",
                        "success", true));
            }
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Empleado no encontrado", "success", false));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "success", false));
        }
    }

    /** Actualiza el email de un empleado. */
    @PutMapping("/actualizar-email/{id}")
    public ResponseEntity<?> actualizarEmail(@PathVariable("id") Integer id, @RequestBody Map<String, String> request) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> objetivo = empleadoService.findById(id);
        if (objetivo.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Empleado no encontrado", "success", false));
        }
        if (!puedeEditarEmpleado(editor, objetivo.get())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tiene permisos para editar este empleado", "success", false));
        }
        String email = request.get("email");
        if (email == null || !email.contains("@") || !email.contains(".")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Formato de email inválido", "success", false));
        }
        try {
            empleadoService.actualizarPerfil(id, Map.of("email", email));
            return ResponseEntity.ok(Map.of("message", "Email actualizado correctamente", "success", true));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage(), "success", false));
        }
    }

    /** Exporta todos los empleados. */
    @GetMapping("/exportar")
    public ResponseEntity<?> exportarEmpleados() {
        List<Map<String, Object>> datos = empleadoService.exportarEmpleados();
        return ResponseEntity.ok(Map.of(
                "titulo", "Reporte de Empleados",
                "fecha_generacion", java.time.LocalDateTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                "total_registros", datos.size(),
                "datos", datos));
    }

    /** Cambia el estado de un empleado y/o su usuario. */
    @PatchMapping("/{id}/estado")
    public ResponseEntity<?> cambiarEstadoUsuario(@PathVariable("id") Integer id, @RequestBody Map<String, Boolean> estado) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> empleadoOpt = empleadoService.findById(id);
        if (empleadoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Empleado no encontrado", "success", false));
        }
        Empleado objetivo = empleadoOpt.get();
        if (esMismoPerfil(editor, objetivo)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No puede cambiar su propio estado", "success", false));
        }
        if (!puedeModificarEstado(editor, objetivo)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tiene permisos para modificar el estado de este empleado", "success", false));
        }
        Empleado empleado = empleadoService.cambiarEstado(objetivo, estado.get("activo"), estado.get("usuarioActivo"));
        return ResponseEntity.ok(Map.of(
                "message", "Estado actualizado correctamente",
                "success", true,
                "usuarioActivo", empleado.getUsuarioActivo(),
                "activo", empleado.getActivo()));
    }

    /** Verifica los permisos del usuario sobre otro empleado. */
    @GetMapping("/permisos/{idObjetivo}")
    public ResponseEntity<?> verificarPermisos(@PathVariable("idObjetivo") Integer idObjetivo) {
        Usuario editor = usuarioActual.requerido();
        Optional<Empleado> objetivoOpt = empleadoService.findById(idObjetivo);
        if (objetivoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Empleado objetivo no encontrado"));
        }
        Empleado objetivo = objetivoOpt.get();
        return ResponseEntity.ok(Map.of(
                "puedeEditar", puedeEditarEmpleado(editor, objetivo),
                "puedeEliminar", puedeEliminarEmpleado(editor, objetivo),
                "puedeDesactivar", puedeModificarEstado(editor, objetivo),
                "puedeGestionarAcceso", puedeGestionarAcceso(editor),
                "esMismoPerfil", esMismoPerfil(editor, objetivo),
                "rolEditor", editor.getRol(),
                "rolObjetivo", String.valueOf(objetivo.getRol())));
    }
}
