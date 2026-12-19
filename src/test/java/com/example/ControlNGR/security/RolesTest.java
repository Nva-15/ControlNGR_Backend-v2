package com.example.ControlNGR.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Grupos de rol: solo dirección y gerencia ven a toda la empresa; Jefe y Gestor son pares. */
class RolesTest {

    @Test
    void gerenciaEsDireccionYGerente() {
        assertTrue(Roles.esGerencia("director"));
        assertTrue(Roles.esGerencia("GERENTE"));
        assertFalse(Roles.esGerencia("jefe"));
        assertFalse(Roles.esGerencia("gestor"));
    }

    @Test
    void jefaturasIncluyenJefeYGestor() {
        assertTrue(Roles.esJefatura("jefe"));
        assertTrue(Roles.esJefatura("gestor"));
        assertTrue(Roles.esJefatura("gerente"));
        assertFalse(Roles.esJefatura("supervisor"));
        assertFalse(Roles.esJefatura(null));
    }
}
