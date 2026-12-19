package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.AlcanceEmpleado;
import com.example.ControlNGR.entity.EfectoAlcance;
import com.example.ControlNGR.entity.PermisoAlcance;
import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAlcanceRepository;
import com.example.ControlNGR.repository.ReglaAprobacionRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Alcance de responsabilidad según "¿Quién está a cargo de quién?" (tabla reglas_aprobacion):
 * cada rol aprueba su línea directa y gestiona la cadena completa que depende de ella.
 * Alcance efectivo = cadena + agregados − quitados de la persona (tabla alcance_empleado),
 * siempre dentro del límite por nivel jerárquico ({@link #permitidoPorLimite}).
 */
@Service
@Transactional(readOnly = true)
public class AlcanceService {

    private final ReglaAprobacionRepository aprobacionRepository;
    private final AlcanceEmpleadoRepository excepcionRepository;
    private final TipoUsuarioRepository tipoUsuarioRepository;
    private final ReglaAlcanceRepository reglaAlcanceRepository;

    public AlcanceService(ReglaAprobacionRepository aprobacionRepository, AlcanceEmpleadoRepository excepcionRepository,
                          TipoUsuarioRepository tipoUsuarioRepository, ReglaAlcanceRepository reglaAlcanceRepository) {
        this.aprobacionRepository = aprobacionRepository;
        this.excepcionRepository = excepcionRepository;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
        this.reglaAlcanceRepository = reglaAlcanceRepository;
    }

    /** Roles que gestiona quien tiene el rol indicado; empleadoId (puede ser null) aporta sus excepciones. */
    public Set<String> rolesQueGestiona(String rol, Integer empleadoId) {
        if (rol == null) return Set.of();
        String propio = rol.toLowerCase();
        if (Roles.esAdmin(propio)) return Set.copyOf(Roles.personal());
        Map<String, Integer> niveles = niveles();
        Set<String> roles = cadena(propio);
        if (empleadoId != null) {
            List<AlcanceEmpleado> propias = excepcionRepository.findByEmpleadoIdAndPermiso(empleadoId, PermisoAlcance.GESTIONA);
            propias.stream().filter(a -> a.getEfecto() == EfectoAlcance.AGREGA)
                    .forEach(a -> roles.add(a.getTipoUsuario().getCodigo().toLowerCase()));
            propias.stream().filter(a -> a.getEfecto() == EfectoAlcance.QUITA)
                    .forEach(a -> roles.remove(a.getTipoUsuario().getCodigo().toLowerCase()));
        }
        roles.removeIf(r -> !permitido(niveles, propio, r));
        return Set.copyOf(roles);
    }

    public Set<String> rolesQueGestiona(Usuario u) {
        return rolesQueGestiona(u.getRol(), empleadoId(u));
    }

    public boolean gestiona(String rol, Integer empleadoId, String rolObjetivo) {
        if (Roles.esAdmin(rol)) return true;
        if (rolObjetivo == null) return false;
        return rolesQueGestiona(rol, empleadoId).contains(rolObjetivo.toLowerCase());
    }

    public boolean gestiona(Usuario editor, String rolObjetivo) {
        return gestiona(editor.getRol(), empleadoId(editor), rolObjetivo);
    }

    /** Roles que ve en reportes: null si ve a todos (dirección y gerencia); el resto de gestión, su línea. */
    public Set<String> alcanceReportes(Usuario u) {
        String rol = u.getRol();
        if (Roles.esGerencia(rol)) return null;
        if (!Roles.esGestion(rol)) {
            throw new AccesoDenegadoException("Solo las jefaturas consultan el dashboard de asistencia");
        }
        return rolesQueGestiona(u);
    }

    /** Roles cuyo horario publicado ve (solo mirar): reglas "Ve" del rol + agregados − quitados de la persona. */
    public Set<String> rolesQueVe(String rol, Integer empleadoId) {
        if (rol == null) return Set.of();
        Set<String> roles = new HashSet<>();
        reglaAlcanceRepository.rolesACargo(rol.toLowerCase(), PermisoAlcance.VE).forEach(r -> roles.add(r.toLowerCase()));
        if (empleadoId != null) {
            List<AlcanceEmpleado> propias = excepcionRepository.findByEmpleadoIdAndPermiso(empleadoId, PermisoAlcance.VE);
            propias.stream().filter(a -> a.getEfecto() == EfectoAlcance.AGREGA)
                    .forEach(a -> roles.add(a.getTipoUsuario().getCodigo().toLowerCase()));
            propias.stream().filter(a -> a.getEfecto() == EfectoAlcance.QUITA)
                    .forEach(a -> roles.remove(a.getTipoUsuario().getCodigo().toLowerCase()));
        }
        return Set.copyOf(roles);
    }

    /** Qué puede hacer el usuario con el horario de cada persona (se calcula una vez por petición). */
    public VistaHorario vistaHorario(Usuario u) {
        String rol = u.getRol() == null ? null : u.getRol().toLowerCase();
        Integer empleadoId = empleadoId(u);
        boolean propioRol = u.getEmpleado() != null && Boolean.TRUE.equals(u.getEmpleado().getGestionaPropioRol());
        return new VistaHorario(Roles.esAdmin(rol), Roles.esGerencia(rol), empleadoId, rol, propioRol,
                rolesQueGestiona(rol, empleadoId), rolesQueVe(rol, empleadoId));
    }

    /** Límite: nadie gestiona al admin ni a alguien de su mismo nivel jerárquico o superior. */
    public boolean permitidoPorLimite(String rolEditor, String rolObjetivo) {
        if (rolEditor == null || rolObjetivo == null) return false;
        return permitido(niveles(), rolEditor.toLowerCase(), rolObjetivo.toLowerCase());
    }

    /** Todos los roles que dependen del rol, directa o indirectamente (sin repetir, tolera ciclos). */
    private Set<String> cadena(String rol) {
        Set<String> visitados = new HashSet<>();
        Deque<String> pendientes = new ArrayDeque<>(List.of(rol));
        while (!pendientes.isEmpty()) {
            for (String r : aprobacionRepository.rolesQueAprueba(pendientes.pop())) {
                String codigo = r.toLowerCase();
                if (visitados.add(codigo)) pendientes.push(codigo);
            }
        }
        return visitados;
    }

    private static boolean permitido(Map<String, Integer> niveles, String editor, String objetivo) {
        if (Roles.esAdmin(objetivo)) return false;
        return niveles.getOrDefault(objetivo, 0) < niveles.getOrDefault(editor, 0);
    }

    private Map<String, Integer> niveles() {
        Map<String, Integer> m = new HashMap<>();
        for (TipoUsuario t : tipoUsuarioRepository.findAll()) {
            m.put(t.getCodigo().toLowerCase(), t.getNivelJerarquia() != null ? t.getNivelJerarquia() : 0);
        }
        return m;
    }

    private static Integer empleadoId(Usuario u) {
        return u.getEmpleado() != null ? u.getEmpleado().getId() : null;
    }
}
