package com.example.ControlNGR.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** El tipo de acceso de cada rol sale del registro, que se recarga desde la base. */
class TiposAccesoTest {

    @AfterEach
    void restaurar() { TiposAcceso.cargar(TiposAcceso.porDefecto()); }

    @Test
    void rolNuevoCargado() {
        Map<String, TipoAcceso> m = new HashMap<>(TiposAcceso.porDefecto());
        m.put("coordinador", TipoAcceso.SUPERVISION);
        TiposAcceso.cargar(m);
        assertTrue(Roles.esGestion("coordinador"));
        assertTrue(Roles.esGestion("COORDINADOR"));
        assertFalse(Roles.esJefatura("coordinador"));
        assertTrue(Roles.personal().contains("coordinador"));
        assertEquals(TipoAcceso.PERSONAL, TiposAcceso.de("desconocido"));
        assertNull(TiposAcceso.de(null));
    }
}
