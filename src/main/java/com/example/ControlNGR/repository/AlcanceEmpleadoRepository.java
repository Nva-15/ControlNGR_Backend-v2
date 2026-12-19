package com.example.ControlNGR.repository;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import com.example.ControlNGR.entity.AlcanceEmpleado;
import com.example.ControlNGR.entity.PermisoAlcance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AlcanceEmpleadoRepository extends JpaRepository<AlcanceEmpleado, Integer> {

    List<AlcanceEmpleado> findByEmpleadoIdAndPermiso(Integer empleadoId, PermisoAlcance permiso);

    boolean existsByEmpleadoIdAndTipoUsuarioIdAndPermiso(Integer empleadoId, Integer tipoUsuarioId, PermisoAlcance permiso);

    List<AlcanceEmpleado> findAllByOrderByEmpleadoIdAsc();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM AlcanceEmpleado a WHERE a.tipoUsuario.id = :id")
    int borrarPorRol(@Param("id") Integer tipoUsuarioId);
}
