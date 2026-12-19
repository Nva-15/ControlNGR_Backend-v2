package com.example.ControlNGR.service;

import com.example.ControlNGR.security.Roles;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Quién puede cambiar roles (al asignar un puesto se aplica el rol del puesto). */
class PerfilDepartamentoTest {

    @Test
    void elSupervisorCambiaRolesSoloEntreElPersonalOperativo() {
        assertTrue(Roles.puedeAsignarRol("supervisor", "noc"), "HD → NOC");
        assertFalse(Roles.puedeAsignarRol("supervisor", "supervisor"));
        assertFalse(Roles.puedeAsignarRol("supervisor", "jefe"));
        assertTrue(Roles.puedeAsignarRol("admin", "director"), "el administrador, todo");
    }
}
