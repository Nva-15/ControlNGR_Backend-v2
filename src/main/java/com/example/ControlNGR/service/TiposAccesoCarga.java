package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.security.TipoAcceso;
import com.example.ControlNGR.security.TiposAcceso;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Carga el tipo de acceso de cada rol desde la base al arrancar y cuando el admin cambia un rol. */
@Service
public class TiposAccesoCarga {

    private static final Logger log = LoggerFactory.getLogger(TiposAccesoCarga.class);
    private final TipoUsuarioRepository tipoUsuarioRepository;

    public TiposAccesoCarga(TipoUsuarioRepository tipoUsuarioRepository) {
        this.tipoUsuarioRepository = tipoUsuarioRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void alArrancar() {
        recargar();
        List<String> nuevos = tipoUsuarioRepository.findAll().stream()
                .filter(t -> !Boolean.TRUE.equals(t.getEsSistema()))
                .filter(t -> !TiposAcceso.porDefecto().containsKey(t.getCodigo()) && t.getTipoAcceso() == TipoAcceso.PERSONAL)
                .map(TipoUsuario::getCodigo).toList();
        if (!nuevos.isEmpty()) log.info("Roles con tipo de acceso Personal por defecto (revise en el panel): {}", nuevos);
    }

    public void recargar() {
        Map<String, TipoAcceso> m = new HashMap<>();
        for (TipoUsuario t : tipoUsuarioRepository.findAll()) {
            if (Boolean.TRUE.equals(t.getEsSistema()) || t.getCodigo() == null) continue;
            m.put(t.getCodigo(), t.getTipoAcceso() != null ? t.getTipoAcceso() : TipoAcceso.PERSONAL);
        }
        TiposAcceso.cargar(m);
    }
}
