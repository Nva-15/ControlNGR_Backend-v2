package com.example.ControlNGR.repository;

import com.example.ControlNGR.security.TipoAcceso;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** V28 asigna a cada rol actual el tipo de acceso equivalente a las listas fijas de antes. */
@SpringBootTest
class TipoAccesoMigracionTest {

    @Autowired private TipoUsuarioRepository tipos;

    @Test
    void cadaRolTieneSuTipo() {
        Map<String, TipoAcceso> esperado = Map.of("director", TipoAcceso.GERENCIA, "gerente", TipoAcceso.GERENCIA,
                "jefe", TipoAcceso.JEFATURA, "gestor", TipoAcceso.JEFATURA, "supervisor", TipoAcceso.SUPERVISION,
                "tecnico", TipoAcceso.PERSONAL, "hd", TipoAcceso.PERSONAL, "noc", TipoAcceso.PERSONAL,
                "bo", TipoAcceso.PERSONAL, "asistente", TipoAcceso.PERSONAL);
        tipos.findAll().stream().filter(t -> esperado.containsKey(t.getCodigo()))
                .forEach(t -> assertEquals(esperado.get(t.getCodigo()), t.getTipoAcceso(), t.getCodigo()));
    }
}
