package com.example.ControlNGR.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Autoridades de Spring Security según el tipo de acceso del rol (acumulativas). */
class AutoridadesTest {

    @AfterEach
    void restaurar() { TiposAcceso.cargar(TiposAcceso.porDefecto()); }

    @Test
    void autoridadesPorTipo() {
        assertEquals(List.of("ROLE_ADMIN"), Roles.autoridades("admin"));
        assertEquals(List.of("ROLE_TECNICO", "ACCESO_PERSONAL"), Roles.autoridades("tecnico"));
        assertEquals(List.of("ROLE_SUPERVISOR", "ACCESO_PERSONAL", "ACCESO_SUPERVISION"), Roles.autoridades("supervisor"));
        for (String r : List.of("jefe", "gestor")) {
            assertEquals(List.of("ROLE_" + r.toUpperCase(), "ACCESO_PERSONAL", "ACCESO_SUPERVISION", "ACCESO_JEFATURA"), Roles.autoridades(r));
        }
        for (String r : List.of("gerente", "director")) {
            assertEquals(List.of("ROLE_" + r.toUpperCase(), "ACCESO_PERSONAL", "ACCESO_SUPERVISION", "ACCESO_JEFATURA", "ACCESO_GERENCIA"),
                    Roles.autoridades(r));
        }
    }

    @Test
    void autoridadesSeLeenEnCadaPeticion() {
        Map<String, TipoAcceso> m = new HashMap<>(TiposAcceso.porDefecto());
        m.put("supervisor", TipoAcceso.PERSONAL);
        TiposAcceso.cargar(m);
        assertFalse(Roles.autoridades("supervisor").contains(Roles.ACCESO_SUPERVISION));
    }
}
