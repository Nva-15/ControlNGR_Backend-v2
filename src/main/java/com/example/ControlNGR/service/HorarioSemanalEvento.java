package com.example.ControlNGR.service;

import java.time.LocalDate;
import java.util.List;

/**
 * Cambio en una semana de horario que afecta a las compensaciones en espera o reservadas.
 * Se procesa al confirmarse la transacción (SolicitudService).
 *
 * @param reservadas solicitudes que tenían días reservados en la semana (solo al eliminarla)
 */
public record HorarioSemanalEvento(Tipo tipo, Integer semanaId, LocalDate inicio, LocalDate fin, List<Integer> reservadas) {

    public enum Tipo { CREADA, PUBLICADA, ELIMINADA }
}
