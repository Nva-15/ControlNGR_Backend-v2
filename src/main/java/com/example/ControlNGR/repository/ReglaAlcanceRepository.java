package com.example.ControlNGR.repository;

import org.springframework.data.jpa.repository.Modifying;
import com.example.ControlNGR.entity.PermisoAlcance;
import com.example.ControlNGR.entity.ReglaAlcance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReglaAlcanceRepository extends JpaRepository<ReglaAlcance, Integer> {

    @Query("SELECT LOWER(r.rolACargo.codigo) FROM ReglaAlcance r WHERE r.activo = true " +
           "AND r.permiso = :permiso AND LOWER(r.responsable.codigo) = LOWER(:rol)")
    List<String> rolesACargo(@Param("rol") String rolResponsable, @Param("permiso") PermisoAlcance permiso);

    boolean existsByResponsableIdAndRolACargoIdAndPermiso(Integer responsableId, Integer rolACargoId, PermisoAlcance permiso);

    List<ReglaAlcance> findByPermiso(PermisoAlcance permiso);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM ReglaAlcance r WHERE r.responsable.id = :id OR r.rolACargo.id = :id")
    int borrarPorRol(@Param("id") Integer tipoUsuarioId);
}
