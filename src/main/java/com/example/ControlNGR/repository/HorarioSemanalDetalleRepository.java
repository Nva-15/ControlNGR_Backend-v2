package com.example.ControlNGR.repository;

import com.example.ControlNGR.entity.HorarioSemanalDetalle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface HorarioSemanalDetalleRepository extends JpaRepository<HorarioSemanalDetalle, Integer> {

    // Buscar todos los detalles de una semana
    List<HorarioSemanalDetalle> findByHorarioSemanalId(Integer horarioSemanalId);

    // Buscar detalles de un empleado en un rango de fechas
    List<HorarioSemanalDetalle> findByEmpleadoIdAndFechaBetween(
            Integer empleadoId, LocalDate fechaInicio, LocalDate fechaFin);

    // Buscar detalle específico de empleado en una fecha
    Optional<HorarioSemanalDetalle> findByEmpleadoIdAndFecha(Integer empleadoId, LocalDate fecha);

    // Buscar horario de empleado en fecha específica (query explícito)
    @Query("SELECT d FROM HorarioSemanalDetalle d WHERE d.empleado.id = :empleadoId AND d.fecha = :fecha")
    Optional<HorarioSemanalDetalle> findHorarioEmpleadoEnFecha(
            @Param("empleadoId") Integer empleadoId,
            @Param("fecha") LocalDate fecha);

    /** Días publicados (fila por fila) en un rango: resumen de asistencia. */
    @Query("SELECT d FROM HorarioSemanalDetalle d WHERE d.fecha BETWEEN :desde AND :hasta AND d.publicado = true")
    List<HorarioSemanalDetalle> findPublicadosEntre(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    /** Día publicado de un empleado en una fecha (el que cuenta para marcar asistencia). */
    @Query("SELECT d FROM HorarioSemanalDetalle d " +
           "WHERE d.empleado.id = :empleadoId AND d.fecha = :fecha AND d.publicado = true")
    Optional<HorarioSemanalDetalle> findHorarioActivoEmpleadoEnFecha(
            @Param("empleadoId") Integer empleadoId,
            @Param("fecha") LocalDate fecha);

    // Buscar todos los detalles asociados a una solicitud
    List<HorarioSemanalDetalle> findBySolicitudRefId(Integer solicitudId);

    // Buscar detalles de un empleado en una semana específica
    @Query("SELECT d FROM HorarioSemanalDetalle d " +
           "WHERE d.horarioSemanal.id = :semanaId AND d.empleado.id = :empleadoId " +
           "ORDER BY d.fecha ASC")
    List<HorarioSemanalDetalle> findByHorarioSemanalIdAndEmpleadoId(
            @Param("semanaId") Integer semanaId,
            @Param("empleadoId") Integer empleadoId);

    // Buscar detalles por tipo de día
    List<HorarioSemanalDetalle> findByHorarioSemanalIdAndTipoDia(
            Integer horarioSemanalId, String tipoDia);

    // Buscar detalles originados por solicitud
    @Query("SELECT d FROM HorarioSemanalDetalle d " +
           "WHERE d.horarioSemanal.id = :semanaId AND d.origenTipoDia = 'solicitud_aprobada'")
    List<HorarioSemanalDetalle> findDetallesConSolicitud(@Param("semanaId") Integer semanaId);

    // Eliminar detalles de una semana por empleado
    @Modifying
    @Query("DELETE FROM HorarioSemanalDetalle d " +
           "WHERE d.horarioSemanal.id = :semanaId AND d.empleado.id = :empleadoId")
    void deleteByHorarioSemanalIdAndEmpleadoId(
            @Param("semanaId") Integer semanaId,
            @Param("empleadoId") Integer empleadoId);

    // Contar detalles por tipo de día en una semana
    @Query("SELECT COUNT(d) FROM HorarioSemanalDetalle d " +
           "WHERE d.horarioSemanal.id = :semanaId AND d.tipoDia = :tipoDia")
    long countByTipoDiaInSemana(
            @Param("semanaId") Integer semanaId,
            @Param("tipoDia") String tipoDia);

    // Buscar todos los detalles de una semana ordenados por empleado y fecha
    @Query("SELECT d FROM HorarioSemanalDetalle d " +
           "WHERE d.horarioSemanal.id = :semanaId " +
           "ORDER BY d.empleado.nombre ASC, d.fecha ASC")
    List<HorarioSemanalDetalle> findByHorarioSemanalIdOrdenado(@Param("semanaId") Integer semanaId);

    /** Pares (empleadoId, fecha) que ya tienen día en la semana a partir de una fecha. */
    @Query("SELECT d.empleado.id, d.fecha FROM HorarioSemanalDetalle d " +
           "WHERE d.horarioSemanal.id = :semanaId AND d.fecha >= :desde")
    List<Object[]> findEmpleadoYFechaDesde(@Param("semanaId") Integer semanaId, @Param("desde") LocalDate desde);

    /** Días de un empleado desde una fecha con un origen dado (p. ej. los que esperan su horario base). */
    List<HorarioSemanalDetalle> findByEmpleadoIdAndFechaGreaterThanEqualAndOrigenTipoDia(
            Integer empleadoId, LocalDate fecha, String origenTipoDia);

    /**
     * Días con horario creado (semana publicada o en borrador) de los empleados activos de un equipo
     * en una fecha. Las semanas históricas no cuentan.
     */
    @Query("SELECT d FROM HorarioSemanalDetalle d WHERE d.fecha = :fecha AND d.horarioSemanal.estado IN ('activo', 'borrador') " +
           "AND d.empleado.departamento.id = :departamentoId AND d.empleado.activo = true")
    List<HorarioSemanalDetalle> findConHorarioDeEquipoEnFecha(@Param("departamentoId") Integer departamentoId,
                                                              @Param("fecha") LocalDate fecha);

    /** Filas publicadas de una semana. */
    long countByHorarioSemanalIdAndPublicadoTrue(Integer semanaId);

    /** Días de una semana reservados o asignados por solicitudes, con un origen dado. */
    List<HorarioSemanalDetalle> findByHorarioSemanalIdAndOrigenTipoDia(Integer semanaId, String origenTipoDia);

}
