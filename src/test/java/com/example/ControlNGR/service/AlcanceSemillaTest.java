package com.example.ControlNGR.service;

import com.example.ControlNGR.security.Roles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Con los datos de la BD tras V26, cada rol gestiona exactamente su línea según "¿Quién está a cargo de quién?". */
@SpringBootTest
class AlcanceSemillaTest {

    @Autowired
    private AlcanceService alcance;

    private static final Map<String, Set<String>> ESPERADO = Map.of(
            "director", Set.of("gerente", "jefe", "gestor", "supervisor", "tecnico", "hd", "noc", "bo", "asistente"),
            "gerente", Set.of("jefe", "gestor", "supervisor", "tecnico", "hd", "noc", "bo", "asistente"),
            "jefe", Set.of("supervisor", "tecnico", "hd", "noc", "bo"),
            "gestor", Set.of("asistente"),
            "supervisor", Set.of("tecnico", "hd", "noc", "bo"));

    @Test
    void gestionaSegunTablaEsperada() {
        List<String> todos = new ArrayList<>(Roles.personal());
        todos.add(Roles.ADMIN);
        for (String e : todos) {
            for (String o : todos) {
                boolean esperado = Roles.esAdmin(e) || ESPERADO.getOrDefault(e, Set.of()).contains(o);
                assertEquals(esperado, alcance.gestiona(e, null, o), e + " → " + o);
            }
        }
    }
}
