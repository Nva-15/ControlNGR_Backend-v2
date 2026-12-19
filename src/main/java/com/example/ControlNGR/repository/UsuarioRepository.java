package com.example.ControlNGR.repository;

import com.example.ControlNGR.entity.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Integer> {
    Optional<Usuario> findByUsername(String username);
    Optional<Usuario> findByEmpleadoId(Integer empleadoId);
    boolean existsByUsername(String username);

    long countByTipoUsuarioId(Integer tipoUsuarioId);
}
