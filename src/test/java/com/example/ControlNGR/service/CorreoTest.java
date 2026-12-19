package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.Correo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Formato del correo del empleado: el mismo al crear, al editar y desde su perfil. */
class CorreoTest {

    @Test
    void vacioEsSinCorreo() {
        assertNull(Correo.normalizar(null));
        assertNull(Correo.normalizar("  "));
    }

    @Test
    void seGuardaEnMinusculasYSinEspacios() {
        assertEquals("ana.perez@ngr.com.pe", Correo.normalizar("  Ana.Perez@NGR.com.pe "));
    }

    @Test
    void rechazaFormatosInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> Correo.normalizar("no-es-correo"));
        assertThrows(IllegalArgumentException.class, () -> Correo.normalizar("a@b"));
        assertThrows(IllegalArgumentException.class, () -> Correo.normalizar("a@b."));
        assertThrows(IllegalArgumentException.class, () -> Correo.normalizar("@ngr.com"));
        assertThrows(IllegalArgumentException.class, () -> Correo.normalizar("ana perez@ngr.com"));
        assertThrows(IllegalArgumentException.class, () -> Correo.normalizar("ana@@ngr.com"));
    }
}
