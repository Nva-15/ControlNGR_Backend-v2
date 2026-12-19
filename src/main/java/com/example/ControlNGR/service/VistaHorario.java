package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.Empleado;

import java.util.Objects;
import java.util.Set;

/**
 * Qué puede hacer un usuario con el horario de cada persona, calculado una vez por petición.
 * <ul>
 *   <li>Edita: el admin, quien gestiona su rol o, con la casilla "propio rol", los de su mismo rol (él incluido).</li>
 *   <li>Ve en borrador: quien la edita, más dirección, gerencia y admin.</li>
 *   <li>Ve publicada: quien la ve en borrador, la propia persona y quien tiene su rol en la lista "Ve".</li>
 * </ul>
 */
public record VistaHorario(boolean admin, boolean gerencia, Integer empleadoId, String rol, boolean propioRol,
                           Set<String> gestiona, Set<String> ve) {

    /** Procesos internos sin usuario (tareas programadas): ven y editan todo. */
    public static VistaHorario sistema() {
        return new VistaHorario(true, true, null, null, false, Set.of(), Set.of());
    }

    public boolean edita(Empleado e) {
        if (admin) return true;
        String objetivo = rolDe(e);
        if (objetivo == null) return false;
        return gestiona.contains(objetivo) || (propioRol && objetivo.equals(rol));
    }

    public boolean veBorrador(Empleado e) {
        return admin || gerencia || edita(e);
    }

    public boolean vePublicado(Empleado e) {
        if (veBorrador(e)) return true;
        if (empleadoId != null && Objects.equals(empleadoId, e.getId())) return true;
        String objetivo = rolDe(e);
        return objetivo != null && ve.contains(objetivo);
    }

    /** Tiene el horario de alguien a su cargo (ve borradores y puede publicar). */
    public boolean editaAlguno() {
        return admin || !gestiona.isEmpty() || propioRol;
    }

    private static String rolDe(Empleado e) {
        return e == null || e.getRol() == null ? null : e.getRol().toLowerCase();
    }
}
