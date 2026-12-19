package com.example.ControlNGR.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RolesTest {

    @Test
    void asignacionDeRoles() {
        assertTrue(Roles.puedeAsignarRol("admin", "director"));
        assertTrue(Roles.puedeAsignarRol("gerente", "jefe"));
        assertTrue(Roles.puedeAsignarRol("jefe", "supervisor"));
        assertFalse(Roles.puedeAsignarRol("jefe", "jefe"));
        assertFalse(Roles.puedeAsignarRol("jefe", "director"));
        assertTrue(Roles.puedeAsignarRol("supervisor", "tecnico"));
        assertFalse(Roles.puedeAsignarRol("supervisor", "supervisor"));
        assertFalse(Roles.puedeAsignarRol("supervisor", "asistente"));
        assertFalse(Roles.puedeAsignarRol("gestor", "tecnico"));
        assertTrue(Roles.puedeCrearEmpleados("supervisor"));
        assertFalse(Roles.puedeCrearEmpleados("gestor"));
        assertFalse(Roles.puedeCrearEmpleados("tecnico"));
    }
}
