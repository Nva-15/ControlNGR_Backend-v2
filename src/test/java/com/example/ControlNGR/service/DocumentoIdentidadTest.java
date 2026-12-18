package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.DocumentoIdentidad;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Formato del documento de identidad: DNI de 8 dígitos y CE de 8 a 11. */
class DocumentoIdentidadTest {

    @Test
    void tipoPorDefectoEsDni() {
        assertEquals("DNI", DocumentoIdentidad.tipo(null));
        assertEquals("DNI", DocumentoIdentidad.tipo(" "));
        assertEquals("CE", DocumentoIdentidad.tipo(" ce "));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.tipo("PAS"));
    }

    @Test
    void dniSoloOchoDigitos() {
        assertEquals("72636913", DocumentoIdentidad.numero("DNI", " 72636913 "));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("DNI", "7263691"));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("DNI", "726369134"));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("DNI", "7263691A"));
    }

    @Test
    void ceDeOchoAOnceDigitos() {
        assertEquals("00123456", DocumentoIdentidad.numero("CE", "00123456"));
        assertEquals("12345678901", DocumentoIdentidad.numero("CE", "12345678901"));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("CE", "1234567"));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("CE", "123456789012"));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("CE", "12345-678"));
        assertThrows(IllegalArgumentException.class, () -> DocumentoIdentidad.numero("CE", null));
    }
}
