package com.example.ControlNGR.config;

import com.example.ControlNGR.service.MantenimientoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.task.ThreadPoolTaskSchedulerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Las tareas automáticas (@Scheduled) no se ejecutan mientras se restaura un respaldo. */
@Configuration
public class MantenimientoSchedulingConfig {

    private static final Logger log = LoggerFactory.getLogger(MantenimientoSchedulingConfig.class);

    @Bean
    public ThreadPoolTaskSchedulerCustomizer pausarTareasEnMantenimiento(MantenimientoService mantenimiento) {
        return scheduler -> scheduler.setTaskDecorator(tarea -> () -> {
            if (mantenimiento.activo()) {
                log.debug("Tarea automática omitida: sistema en mantenimiento");
                return;
            }
            tarea.run();
        });
    }
}
