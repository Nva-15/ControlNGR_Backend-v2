package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.EmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAlcanceRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Configuración del alcance desde el Panel maestro (solo admin): reglas por rol y excepciones por persona. */
@Service
public class AlcanceAdminService {

    private final ReglaAlcanceRepository reglaRepository;
    private final AlcanceEmpleadoRepository excepcionRepository;
    private final TipoUsuarioRepository tipoUsuarioRepository;
    private final EmpleadoRepository empleadoRepository;
    private final UsuarioActual usuarioActual;
    private final AlcanceService alcanceService;

    public AlcanceAdminService(ReglaAlcanceRepository reglaRepository, AlcanceEmpleadoRepository excepcionRepository,
                               TipoUsuarioRepository tipoUsuarioRepository, EmpleadoRepository empleadoRepository,
                               UsuarioActual usuarioActual, AlcanceService alcanceService) {
        this.alcanceService = alcanceService;
        this.reglaRepository = reglaRepository;
        this.excepcionRepository = excepcionRepository;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
        this.empleadoRepository = empleadoRepository;
        this.usuarioActual = usuarioActual;
    }

    // ---------- Reglas por rol ----------

    @Transactional(readOnly = true)
    public List<Map<String, Object>> reglas(String permiso) {
        PermisoAlcance p = permiso(permiso);
        return reglaRepository.findByPermiso(p).stream()
                .sorted(Comparator.comparing((ReglaAlcance r) -> -nivel(r.getResponsable()))
                        .thenComparing(r -> -nivel(r.getRolACargo())))
                .map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.getId());
                    m.put("responsableId", r.getResponsable().getId());
                    m.put("responsable", r.getResponsable().getCodigo());
                    m.put("aCargoId", r.getRolACargo().getId());
                    m.put("aCargo", r.getRolACargo().getCodigo());
                    m.put("permiso", r.getPermiso().name());
                    return m;
                }).toList();
    }

    @Transactional
    public ReglaAlcance crearRegla(Integer responsableId, Integer aCargoId, String permiso) {
        PermisoAlcance p = permiso(permiso);
        TipoUsuario responsable = rol(responsableId);
        TipoUsuario aCargo = rol(aCargoId);
        if (p == PermisoAlcance.GESTIONA) {
            throw new IllegalArgumentException("A quién gestiona cada rol se define en ¿Quién está a cargo de quién?");
        }
        if (reglaRepository.existsByResponsableIdAndRolACargoIdAndPermiso(responsableId, aCargoId, p)) {
            throw new IllegalArgumentException("La regla ya existe");
        }
        ReglaAlcance r = new ReglaAlcance();
        r.setResponsable(responsable);
        r.setRolACargo(aCargo);
        r.setPermiso(p);
        return reglaRepository.save(r);
    }

    @Transactional
    public void eliminarRegla(Integer id) {
        reglaRepository.deleteById(id);
    }

    // ---------- Excepciones por persona ----------

    @Transactional(readOnly = true)
    public List<Map<String, Object>> excepciones() {
        return excepcionRepository.findAllByOrderByEmpleadoIdAsc().stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("empleadoId", a.getEmpleado().getId());
            m.put("empleado", a.getEmpleado().getNombre());
            m.put("rolEmpleado", a.getEmpleado().getRol());
            m.put("tipoUsuarioId", a.getTipoUsuario().getId());
            m.put("rol", a.getTipoUsuario().getCodigo());
            m.put("permiso", a.getPermiso().name());
            m.put("efecto", a.getEfecto().name());
            return m;
        }).toList();
    }

    @Transactional
    public AlcanceEmpleado crearExcepcion(Integer empleadoId, Integer tipoUsuarioId, String permiso, String efecto) {
        PermisoAlcance p = permiso(permiso);
        EfectoAlcance e = efecto(efecto);
        Empleado empleado = empleadoId == null ? null : empleadoRepository.findById(empleadoId).orElse(null);
        if (empleado == null) throw new IllegalArgumentException("Empleado no encontrado");
        TipoUsuario rol = rol(tipoUsuarioId);
        if (p == PermisoAlcance.GESTIONA && e == EfectoAlcance.AGREGA) validarGestiona(empleado.getRol(), empleado.getNombre(), rol);
        if (excepcionRepository.existsByEmpleadoIdAndTipoUsuarioIdAndPermiso(empleadoId, tipoUsuarioId, p)) {
            throw new IllegalArgumentException("La excepción ya existe");
        }
        AlcanceEmpleado a = new AlcanceEmpleado();
        a.setEmpleado(empleado);
        a.setTipoUsuario(rol);
        a.setPermiso(p);
        a.setEfecto(e);
        a.setCreadoPorUsuarioId(usuarioActual.requerido().getId());
        return excepcionRepository.save(a);
    }

    @Transactional
    public void eliminarExcepcion(Integer id) {
        excepcionRepository.deleteById(id);
    }

    // ---------- Arman el horario de su propio rol ----------

    @Transactional(readOnly = true)
    public List<Map<String, Object>> propioRol() {
        return empleadoRepository.findByActivo(true).stream()
                .filter(e -> Boolean.TRUE.equals(e.getGestionaPropioRol()))
                .sorted(Comparator.comparing(Empleado::getNombre, Comparator.nullsLast(String::compareToIgnoreCase)))
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("empleadoId", e.getId());
                    m.put("nombre", e.getNombre());
                    m.put("rol", e.getRol());
                    return m;
                }).toList();
    }

    @Transactional
    public void marcarPropioRol(Integer empleadoId, boolean valor) {
        Empleado empleado = empleadoId == null ? null : empleadoRepository.findById(empleadoId).orElse(null);
        if (empleado == null) throw new IllegalArgumentException("Empleado no encontrado");
        String rol = empleado.getRol();
        if (rol == null || Roles.esAdmin(rol)) {
            throw new IllegalArgumentException("Solo un empleado con rol puede armar el horario de su propio rol");
        }
        empleado.setGestionaPropioRol(valor);
        empleadoRepository.save(empleado);
    }

    // ---------- Validaciones ----------

    private void validarGestiona(String rolResponsable, String quien, TipoUsuario aCargo) {
        if (!Roles.esGestion(rolResponsable)) {
            throw new IllegalArgumentException("Solo los roles de gestión pueden tener personal a cargo");
        }
        if (!alcanceService.permitidoPorLimite(rolResponsable, aCargo.getCodigo())) {
            throw new IllegalArgumentException(aCargo.getNombre() + " no puede quedar a cargo de " + quien
                    + ": nadie gestiona a su propio rol ni a un rango superior");
        }
    }

    private TipoUsuario rol(Integer id) {
        TipoUsuario t = id == null ? null : tipoUsuarioRepository.findById(id).orElse(null);
        if (t == null) throw new IllegalArgumentException("Rol no encontrado");
        if (Boolean.TRUE.equals(t.getEsSistema())) {
            throw new IllegalArgumentException("El administrador no participa en el alcance");
        }
        return t;
    }

    private static int nivel(TipoUsuario t) {
        return t.getNivelJerarquia() != null ? t.getNivelJerarquia() : 0;
    }

    private static PermisoAlcance permiso(String valor) {
        try {
            return PermisoAlcance.valueOf(valor == null ? "" : valor.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Permiso no válido: use GESTIONA o VE");
        }
    }

    private static EfectoAlcance efecto(String valor) {
        try {
            return EfectoAlcance.valueOf(valor == null ? "" : valor.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Efecto no válido: use AGREGA o QUITA");
        }
    }
}
