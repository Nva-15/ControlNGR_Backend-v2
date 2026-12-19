package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.AlcanceEmpleado;
import com.example.ControlNGR.entity.EfectoAlcance;
import com.example.ControlNGR.entity.PermisoAlcance;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.repository.AlcanceEmpleadoRepository;
import com.example.ControlNGR.repository.ReglaAlcanceRepository;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Alcance de responsabilidad: a qué roles gestiona cada usuario.
 * Alcance efectivo = reglas del rol (tabla reglas_alcance) + agregados − quitados de la persona
 * (tabla alcance_empleado), siempre dentro del límite fijo de {@link #permitidoPorLimite}.
 */
@Service
@Transactional(readOnly = true)
public class AlcanceService {

    private final ReglaAlcanceRepository reglaRepository;
    private final AlcanceEmpleadoRepository excepcionRepository;

    public AlcanceService(ReglaAlcanceRepository reglaRepository, AlcanceEmpleadoRepository excepcionRepository) {
        this.reglaRepository = reglaRepository;
        this.excepcionRepository = excepcionRepository;
    }

    /** Roles que gestiona quien tiene el rol indicado; empleadoId (puede ser null) aporta sus excepciones. */
    public Set<String> rolesQueGestiona(String rol, Integer empleadoId) {
        if (rol == null) return Set.of();
        String propio = rol.toLowerCase();
        if (Roles.esAdmin(propio)) return Set.copyOf(Roles.PERSONAL);
        Set<String> roles = new HashSet<>(reglaRepository.rolesACargo(propio, PermisoAlcance.GESTIONA));
        if (empleadoId != null) {
            List<AlcanceEmpleado> propias = excepcionRepository.findByEmpleadoIdAndPermiso(empleadoId, PermisoAlcance.GESTIONA);
            propias.stream().filter(a -> a.getEfecto() == EfectoAlcance.AGREGA)
                    .forEach(a -> roles.add(a.getTipoUsuario().getCodigo().toLowerCase()));
            propias.stream().filter(a -> a.getEfecto() == EfectoAlcance.QUITA)
                    .forEach(a -> roles.remove(a.getTipoUsuario().getCodigo().toLowerCase()));
        }
        roles.removeIf(r -> !permitidoPorLimite(propio, r));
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

    /**
     * Roles que ve en reportes de asistencia: null si ve a todos (dirección, gerencia y jefatura);
     * para el resto de gestión, los roles que gestiona más los que esos roles gestionan (cadena).
     */
    public Set<String> alcanceReportes(Usuario u) {
        String rol = u.getRol();
        if (Roles.esGerencia(rol)) return null;
        if (!Roles.esGestion(rol)) {
            throw new AccesoDenegadoException("Solo las jefaturas consultan el dashboard de asistencia");
        }
        Set<String> alcance = new HashSet<>(rolesQueGestiona(u));
        Deque<String> pendientes = new ArrayDeque<>(alcance);
        while (!pendientes.isEmpty()) {
            for (String r : reglaRepository.rolesACargo(pendientes.pop(), PermisoAlcance.GESTIONA)) {
                if (permitidoPorLimite(rol.toLowerCase(), r) && alcance.add(r)) pendientes.push(r);
            }
        }
        return Set.copyOf(alcance);
    }

    /** Límite fijo: nadie gestiona al admin, a su propio rol ni a un rango de gerencia igual o superior. */
    public static boolean permitidoPorLimite(String rolEditor, String rolObjetivo) {
        if (rolEditor == null || rolObjetivo == null) return false;
        String editor = rolEditor.toLowerCase();
        String objetivo = rolObjetivo.toLowerCase();
        if (Roles.esAdmin(objetivo) || editor.equals(objetivo)) return false;
        int rango = Roles.rango(objetivo);
        return rango == 0 || rango < Roles.rango(editor);
    }

    private static Integer empleadoId(Usuario u) {
        return u.getEmpleado() != null ? u.getEmpleado().getId() : null;
    }
}
