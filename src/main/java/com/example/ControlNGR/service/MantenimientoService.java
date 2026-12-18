package com.example.ControlNGR.service;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Modo mantenimiento mientras se restaura un respaldo: la API responde 503 a todos (salvo el
 * estado público de /api/mantenimiento) y las tareas automáticas no se ejecutan.
 * También guarda el resultado de la última restauración para que el panel lo muestre al terminar.
 */
@Service
public class MantenimientoService {

    public static final String MENSAJE =
            "El sistema está en mantenimiento (restaurando un respaldo). Intente nuevamente en unos minutos.";

    private volatile boolean activo;
    private volatile String paso;
    private volatile String estado;
    private volatile String mensaje;
    private volatile LocalDateTime iniciadoEn;
    private volatile LocalDateTime finalizadoEn;

    public boolean activo() {
        return activo;
    }

    public synchronized void iniciar(String primerPaso) {
        activo = true;
        estado = "EN_CURSO";
        paso = primerPaso;
        mensaje = null;
        iniciadoEn = ahora();
        finalizadoEn = null;
    }

    public void paso(String texto) {
        paso = texto;
    }

    /** Termina el mantenimiento: el sistema vuelve a atender con el resultado indicado. */
    public synchronized void terminar(boolean exito, String mensajeFinal) {
        estado = exito ? "COMPLETADO" : "FALLIDO";
        mensaje = mensajeFinal;
        paso = null;
        finalizadoEn = ahora();
        activo = false;
    }

    /** Estado público (sin datos sensibles): lo consultan el panel y quien ve la pantalla de mantenimiento. */
    public Map<String, Object> estadoPublico() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mantenimiento", activo);
        m.put("estado", estado);
        m.put("paso", paso);
        m.put("mensaje", mensaje);
        m.put("iniciadoEn", iniciadoEn);
        m.put("finalizadoEn", finalizadoEn);
        return m;
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZoneId.of("America/Lima")).withNano(0);
    }
}
