package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Con los valores sembrados por V25, el alcance es idéntico al de las reglas fijas anteriores
 * (copiadas aquí literalmente): desplegar no cambia ningún permiso.
 */
@SpringBootTest
class AlcanceSemillaTest {

    @Autowired
    private AlcanceService alcance;

    /** Copia literal de Roles.puedeAdministrar antes de la tabla de alcance. */
    private static boolean legacyPuedeAdministrar(String rolEditor, String rolObjetivo) {
        String editor = rolEditor.toLowerCase();
        String objetivo = rolObjetivo != null ? rolObjetivo.toLowerCase() : "";
        if (Roles.esAdmin(editor)) return true;
        if (Roles.esGerencia(editor)) return !Roles.esAdmin(objetivo) && Roles.rango(objetivo) < Roles.rango(editor);
        if (Roles.SUPERVISOR.equals(editor)) return Roles.OPERATIVOS.contains(objetivo);
        if (Roles.GESTOR.equals(editor)) return Roles.ASISTENTE.equals(objetivo);
        return false;
    }

    /** Copia literal de ReporteAsistenciaService.rolesVisibles antes de la tabla de alcance. */
    private static Set<String> legacyRolesVisibles(String rol) {
        if (Roles.esGerencia(rol)) return null;
        if (Roles.SUPERVISOR.equalsIgnoreCase(rol)) return Roles.OPERATIVOS;
        if (Roles.GESTOR.equalsIgnoreCase(rol)) return Set.of(Roles.ASISTENTE);
        throw new AccesoDenegadoException("Solo las jefaturas consultan el dashboard de asistencia");
    }

    private static List<String> todos() {
        List<String> roles = new ArrayList<>(Roles.PERSONAL);
        roles.add(Roles.ADMIN);
        return roles;
    }

    @Test
    void gestionaIgualQueAntes() {
        for (String e : todos()) {
            for (String o : todos()) {
                assertEquals(legacyPuedeAdministrar(e, o), alcance.gestiona(e, null, o), e + " → " + o);
            }
        }
    }

    @Test
    void reportesIgualQueAntes() {
        for (String rol : Roles.PERSONAL) {
            TipoUsuario t = new TipoUsuario();
            t.setCodigo(rol);
            Usuario u = new Usuario();
            u.setTipoUsuario(t);
            Set<String> esperado;
            try {
                esperado = legacyRolesVisibles(rol);
            } catch (AccesoDenegadoException ex) {
                assertThrows(AccesoDenegadoException.class, () -> alcance.alcanceReportes(u), rol);
                continue;
            }
            assertEquals(esperado, alcance.alcanceReportes(u), rol);
        }
    }
}
