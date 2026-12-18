package com.example.ControlNGR.config;

import com.example.ControlNGR.service.MantenimientoService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Modo mantenimiento: la API responde 503 y las tareas automáticas no corren. */
class MantenimientoTest {

    @Test
    void tareasAutomaticasSePausanEnMantenimiento() throws Exception {
        MantenimientoService m = new MantenimientoService();
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        new MantenimientoSchedulingConfig().pausarTareasEnMantenimiento(m).customize(scheduler);
        scheduler.initialize();
        try {
            AtomicInteger corridas = new AtomicInteger();
            m.iniciar("Restaurando");
            scheduler.schedule(corridas::incrementAndGet, java.time.Instant.now());
            Thread.sleep(500);
            assertEquals(0, corridas.get(), "en mantenimiento la tarea se omite");
            m.terminar(true, "ok");
            CountDownLatch hecha = new CountDownLatch(1);
            scheduler.schedule(() -> { corridas.incrementAndGet(); hecha.countDown(); }, java.time.Instant.now());
            assertTrue(hecha.await(5, TimeUnit.SECONDS));
            assertEquals(1, corridas.get(), "terminado el mantenimiento vuelve a correr");
        } finally {
            scheduler.shutdown();
        }
    }

    @Test
    void apiResponde503SalvoElEstado() throws Exception {
        MantenimientoService m = new MantenimientoService();
        MantenimientoFilter filtro = new MantenimientoFilter(m);

        MockHttpServletResponse normal = new MockHttpServletResponse();
        filtro.doFilter(new MockHttpServletRequest("GET", "/api/empleados"), normal, new MockFilterChain());
        assertEquals(200, normal.getStatus(), "sin mantenimiento no interviene");

        m.iniciar("Restaurando");
        MockHttpServletResponse api = new MockHttpServletResponse();
        filtro.doFilter(new MockHttpServletRequest("POST", "/api/auth/login"), api, new MockFilterChain());
        assertEquals(503, api.getStatus());
        assertTrue(api.getContentAsString().contains("\"mantenimiento\":true"));

        MockHttpServletResponse estado = new MockHttpServletResponse();
        filtro.doFilter(new MockHttpServletRequest("GET", "/api/mantenimiento"), estado, new MockFilterChain());
        assertEquals(200, estado.getStatus(), "el estado sigue disponible");

        MockHttpServletResponse web = new MockHttpServletResponse();
        filtro.doFilter(new MockHttpServletRequest("GET", "/index.html"), web, new MockFilterChain());
        assertEquals(200, web.getStatus(), "la web sigue cargando para mostrar el aviso");
    }
}
