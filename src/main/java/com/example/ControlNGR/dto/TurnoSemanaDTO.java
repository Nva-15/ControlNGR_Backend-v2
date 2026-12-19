package com.example.ControlNGR.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/**
 * Turnos de varios días de una persona, cada día con el suyo. En una semana de horarios {@code clave} es la
 * fecha (AAAA-MM-DD); en el horario base, el día de la semana (lunes ... domingo).
 *
 * @param guardarComoBase solo en una semana: guarda también estos turnos como horario base de la persona
 * @param vigenteDesde solo en el horario base: desde qué fecha programa los días (si no se indica, conserva
 *                     la que tenía o, si es nuevo, desde hoy)
 */
public record TurnoSemanaDTO(List<Dia> dias, Boolean guardarComoBase, LocalDate vigenteDesde) {

    public TurnoSemanaDTO(List<Dia> dias, Boolean guardarComoBase) {
        this(dias, guardarComoBase, null);
    }

    public static final String LABORAL = "normal";
    public static final String DESCANSO = "descanso";
    /** No trabaja porque es feriado (solo en fechas registradas en Feriados; no cuenta como su descanso semanal). */
    public static final String DESCANSO_FERIADO = "descanso_feriado";
    /** Días de descanso permitidos por semana. */
    public static final int MAX_DESCANSOS = 1;
    /**
     * Ausencias que eximen del descanso semanal: cubren días seguidos y el descanso habitual pudo caer dentro.
     * El compensado, el permiso y el descanso feriado no lo reemplazan.
     */
    public static final Set<String> EXIMEN_DESCANSO = Set.of("vacaciones", "descanso_medico", "licencia");
    /** Días de una semana completa: solo a quien la tiene entera se le exige el descanso. */
    public static final int DIAS_SEMANA = 7;

    /** Un día: laboral (con turno, horas y funciones), descanso o descanso feriado. */
    public record Dia(String clave, String tipoDia, String turno, LocalTime horaEntrada, LocalTime horaSalida,
                      LocalTime horaAlmuerzoInicio, LocalTime horaAlmuerzoFin, List<String> funciones) {

        public boolean esLaboral() {
            return LABORAL.equals(tipoDia);
        }

        public boolean esTarde() {
            return "tarde".equalsIgnoreCase(turno);
        }

        public String turnoNormalizado() {
            return esTarde() ? "tarde" : "manana";
        }

        public LocalTime almuerzoInicio() {
            return esTarde() ? null : horaAlmuerzoInicio;
        }

        public LocalTime almuerzoFin() {
            return esTarde() ? null : horaAlmuerzoFin;
        }

        void validar() {
            if (clave == null || clave.isBlank()) {
                throw new IllegalArgumentException("Falta el día");
            }
            if (!LABORAL.equals(tipoDia) && !DESCANSO.equals(tipoDia) && !DESCANSO_FERIADO.equals(tipoDia)) {
                throw new IllegalArgumentException("Cada día debe ser laboral, descanso o descanso feriado");
            }
            if (!esLaboral()) return;
            if (horaEntrada == null || horaSalida == null) {
                throw new IllegalArgumentException("Indique la hora de entrada y de salida (" + clave + ")");
            }
            validarJornada(horaEntrada, horaSalida, almuerzoInicio(), almuerzoFin(), clave);
        }
    }

    /** Duración máxima de un turno, en horas. */
    public static final int MAX_HORAS_TURNO = 16;

    /**
     * Horas de un día laboral: la salida distinta de la entrada (si es menor, el turno cruza la medianoche), hasta
     * {@value #MAX_HORAS_TURNO} horas, y el refrigerio (si lo tiene) completo y dentro del turno.
     */
    public static void validarJornada(LocalTime entrada, LocalTime salida, LocalTime almInicio, LocalTime almFin, String clave) {
        String dia = clave != null ? " (" + clave + ")" : "";
        if (entrada.equals(salida)) {
            throw new IllegalArgumentException("La hora de salida debe ser distinta a la de entrada" + dia);
        }
        int duracion = desde(entrada, salida);
        if (duracion > MAX_HORAS_TURNO * 60) {
            throw new IllegalArgumentException("El turno de " + entrada + " a " + salida + " dura más de " + MAX_HORAS_TURNO
                    + " horas: revise la hora de entrada y de salida" + dia);
        }
        if ((almInicio == null) != (almFin == null)) {
            throw new IllegalArgumentException("Indique el inicio y el fin del refrigerio" + dia);
        }
        if (almInicio == null) return;
        int ini = desde(entrada, almInicio);
        int fin = almFin.equals(entrada) ? 0 : desde(entrada, almFin);
        if (fin <= ini) {
            throw new IllegalArgumentException("El fin del refrigerio debe ser posterior a su inicio" + dia);
        }
        if (fin > duracion) {
            throw new IllegalArgumentException("El refrigerio debe estar dentro del turno (" + entrada + " a " + salida + ")" + dia);
        }
        if (ini == 0 && fin == duracion) {
            throw new IllegalArgumentException("El refrigerio no puede ocupar todo el turno" + dia);
        }
    }

    /** Minutos desde {@code a} hasta {@code b}, contando el paso por la medianoche. */
    private static int desde(LocalTime a, LocalTime b) {
        int m = (b.toSecondOfDay() - a.toSecondOfDay()) / 60;
        return m < 0 ? m + 24 * 60 : m;
    }

    /** Valida cada día; los días no se repiten. */
    public void validar() {
        if (dias == null || dias.isEmpty()) {
            throw new IllegalArgumentException("Indique al menos un día");
        }
        if (dias.stream().map(Dia::clave).distinct().count() != dias.size()) {
            throw new IllegalArgumentException("Un día aparece más de una vez");
        }
        dias.forEach(Dia::validar);
    }

    /**
     * Si a quien tiene estos tipos de día en la semana le falta su día de descanso: semana completa, sin ningún
     * descanso y sin vacaciones, descanso médico ni licencia.
     */
    public static boolean faltaDescanso(java.util.Collection<String> tiposDia) {
        return tiposDia.size() >= DIAS_SEMANA
                && tiposDia.stream().noneMatch(t -> DESCANSO.equals(t) || EXIMEN_DESCANSO.contains(t));
    }

    /** Mensaje cuando a una persona le falta su día de descanso. */
    public static String mensajeFaltaDescanso(String nombre) {
        return "Elija el día de descanso de " + (nombre != null ? nombre : "el colaborador")
                + ": cada semana debe tener uno (solo se exceptúa si tiene vacaciones, descanso médico o licencia).";
    }

    /** Mensaje cuando una persona queda con más descansos de los permitidos. */
    public static String mensajeDescansos(String nombre, long descansos) {
        return "Solo se permite " + MAX_DESCANSOS + " día de descanso por semana: "
                + (nombre != null ? nombre + " quedaría con " : "quedarían ") + descansos + ".";
    }
}
