package com.example.ControlNGR.repository;

import com.example.ControlNGR.entity.AvisoEmpleado;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AvisoEmpleadoRepository extends JpaRepository<AvisoEmpleado, Long> {

    @Query("SELECT a FROM AvisoEmpleado a WHERE a.empleado.id = :empleadoId ORDER BY a.creadoEn DESC, a.id DESC")
    List<AvisoEmpleado> findRecientes(@Param("empleadoId") Integer empleadoId, Pageable pagina);

    long countByEmpleadoIdAndLeidoEnIsNull(Integer empleadoId);

    Optional<AvisoEmpleado> findByIdAndEmpleadoId(Long id, Integer empleadoId);

    @Modifying
    @Query("UPDATE AvisoEmpleado a SET a.leidoEn = :ahora WHERE a.empleado.id = :empleadoId AND a.leidoEn IS NULL")
    int marcarTodosLeidos(@Param("empleadoId") Integer empleadoId, @Param("ahora") LocalDateTime ahora);
}
