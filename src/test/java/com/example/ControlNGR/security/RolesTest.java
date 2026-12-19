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

    @Test
    void equivalenciaConLasListasDeAntes() {
        java.util.Set<String> gestion = java.util.Set.of("director", "gerente", "jefe", "supervisor", "gestor");
        java.util.Set<String> jefatura = java.util.Set.of("director", "gerente", "jefe", "gestor");
        java.util.Set<String> gerencia = java.util.Set.of("director", "gerente");
        for (String r : java.util.List.of("director", "gerente", "jefe", "supervisor", "gestor", "tecnico", "hd", "noc", "bo", "asistente")) {
            org.junit.jupiter.api.Assertions.assertEquals(gestion.contains(r), Roles.esGestion(r), r);
            org.junit.jupiter.api.Assertions.assertEquals(jefatura.contains(r), Roles.esJefatura(r), r);
            org.junit.jupiter.api.Assertions.assertEquals(gerencia.contains(r), Roles.esGerencia(r), r);
            assertTrue(Roles.personal().contains(r), r);
        }
        assertFalse(Roles.personal().contains("admin"));
    }
}
