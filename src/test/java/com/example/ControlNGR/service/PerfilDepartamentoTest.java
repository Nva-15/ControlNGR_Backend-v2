package com.example.ControlNGR.service;

import com.example.ControlNGR.security.Roles;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Quién puede cambiar roles (al asignar un puesto se aplica el rol del puesto). */
class PerfilDepartamentoTest {

    @Test
    void elSupervisorCambiaRolesSoloEntreElPersonalOperativo() {
        assertTrue(Roles.puedeAdministrar("supervisor", "hd"));
        assertTrue(Roles.puedeAsignarRol("supervisor", "noc"), "HD → NOC");
        assertFalse(Roles.puedeAsignarRol("supervisor", "supervisor"));
        assertFalse(Roles.puedeAsignarRol("supervisor", "jefe"));
        assertTrue(Roles.puedeAdministrar("jefe", "supervisor"), "el jefe edita a sus supervisores");
        assertTrue(Roles.puedeAsignarRol("admin", "director"), "el administrador, todo");
    }
}
