package com.example.ControlNGR.repository;

import com.example.ControlNGR.entity.Puesto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PuestoRepository extends JpaRepository<Puesto, Integer> {

    @Query("SELECT p FROM Puesto p LEFT JOIN p.departamento d ORDER BY d.nombre, p.nombre")
    List<Puesto> listar();

    /** Mismo nombre en el mismo departamento (sin distinguir mayúsculas). */
    @Query("SELECT COUNT(p) > 0 FROM Puesto p WHERE LOWER(p.nombre) = LOWER(:nombre) " +
           "AND ((:departamentoId IS NULL AND p.departamento IS NULL) OR p.departamento.id = :departamentoId) " +
           "AND (:excluirId IS NULL OR p.id <> :excluirId)")
    boolean existeNombre(@Param("nombre") String nombre, @Param("departamentoId") Integer departamentoId,
                         @Param("excluirId") Integer excluirId);

    /** [puestoId, empleados que lo ocupan]. */
    @Query("SELECT e.puesto.id, COUNT(e) FROM Empleado e WHERE e.puesto IS NOT NULL GROUP BY e.puesto.id")
    List<Object[]> contarEmpleados();

    long countByTipoUsuarioId(Integer tipoUsuarioId);
}
