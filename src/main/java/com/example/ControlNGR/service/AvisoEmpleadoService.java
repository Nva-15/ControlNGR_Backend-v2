package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.AvisoEmpleado;
import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.repository.AvisoEmpleadoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Avisos dentro del sistema para el colaborador: los ve en la campana hasta marcarlos como leídos. */
@Service
public class AvisoEmpleadoService {

    private static final Logger logger = LoggerFactory.getLogger(AvisoEmpleadoService.class);
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final int MAXIMO_LISTA = 30;

    private final AvisoEmpleadoRepository repository;

    public AvisoEmpleadoService(AvisoEmpleadoRepository repository) {
        this.repository = repository;
    }

    /** Registra un aviso en la transacción actual. Un error aquí no debe impedir la operación principal. */
    public void avisar(Empleado empleado, Integer solicitudId, String titulo, String mensaje) {
        if (empleado == null) return;
        try {
            repository.save(new AvisoEmpleado(empleado, solicitudId, recortar(titulo, 150), recortar(mensaje, 600),
                    LocalDateTime.now(LIMA)));
        } catch (Exception e) {
            logger.error("No se pudo registrar el aviso para el empleado {}: {}", empleado.getId(), e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public long noLeidos(Integer empleadoId) {
        return repository.countByEmpleadoIdAndLeidoEnIsNull(empleadoId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> recientes(Integer empleadoId) {
        return repository.findRecientes(empleadoId, PageRequest.of(0, MAXIMO_LISTA)).stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("solicitudId", a.getSolicitudId());
            m.put("titulo", a.getTitulo());
            m.put("mensaje", a.getMensaje());
            m.put("creadoEn", a.getCreadoEn());
            m.put("leido", a.getLeidoEn() != null);
            return m;
        }).toList();
    }

    @Transactional
    public void marcarLeido(Integer empleadoId, Long avisoId) {
        repository.findByIdAndEmpleadoId(avisoId, empleadoId).ifPresent(a -> {
            if (a.getLeidoEn() == null) a.setLeidoEn(LocalDateTime.now(LIMA));
        });
    }

    @Transactional
    public int marcarTodosLeidos(Integer empleadoId) {
        return repository.marcarTodosLeidos(empleadoId, LocalDateTime.now(LIMA));
    }

    private static String recortar(String texto, int max) {
        if (texto == null) return "";
        return texto.length() <= max ? texto : texto.substring(0, max - 1) + "…";
    }
}
