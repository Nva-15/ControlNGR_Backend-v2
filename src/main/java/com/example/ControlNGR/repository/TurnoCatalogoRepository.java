package com.example.ControlNGR.repository;

import com.example.ControlNGR.entity.TurnoCatalogo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TurnoCatalogoRepository extends JpaRepository<TurnoCatalogo, Integer> {
    /** Mañana primero, luego tarde; cada uno por hora de entrada. */
    List<TurnoCatalogo> findAllByOrderByTurnoAscHoraEntradaAscHoraSalidaAsc();
}
