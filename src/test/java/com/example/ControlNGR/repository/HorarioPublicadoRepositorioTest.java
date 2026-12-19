package com.example.ControlNGR.repository;

import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.HorarioSemanal;
import com.example.ControlNGR.entity.HorarioSemanalDetalle;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Las consultas de asistencia y del resumen cuentan solo las filas publicadas. */
@SpringBootTest
@Transactional
class HorarioPublicadoRepositorioTest {

    @Autowired private HorarioSemanalRepository semanaRepo;
    @Autowired private HorarioSemanalDetalleRepository detalleRepo;
    @Autowired private EmpleadoRepository empleadoRepo;

    @Test
    void soloCuentanLasFilasPublicadas() {
        LocalDate lunes = LocalDate.of(2031, 1, 6);
        Empleado e = empleadoRepo.findById(8).orElseThrow();
        HorarioSemanal s = new HorarioSemanal(lunes, lunes.plusDays(6), null);
        s.setEstado("activo");
        s = semanaRepo.save(s);
        HorarioSemanalDetalle publicada = new HorarioSemanalDetalle(s, e, lunes);
        publicada.publicar(null, lunes.atStartOfDay());
        detalleRepo.save(publicada);
        detalleRepo.save(new HorarioSemanalDetalle(s, e, lunes.plusDays(1)));

        assertEquals(1, detalleRepo.findPublicadosEntre(lunes, lunes.plusDays(6)).size());
        assertTrue(detalleRepo.findHorarioActivoEmpleadoEnFecha(8, lunes).isPresent());
        assertTrue(detalleRepo.findHorarioActivoEmpleadoEnFecha(8, lunes.plusDays(1)).isEmpty());
        assertEquals(1, detalleRepo.countByHorarioSemanalIdAndPublicadoTrue(s.getId()));
    }
}
