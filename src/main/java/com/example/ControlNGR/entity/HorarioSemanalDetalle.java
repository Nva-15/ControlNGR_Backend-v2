package com.example.ControlNGR.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.Locale;

@Entity
@Table(name = "horarios_semanales_detalle")
public class HorarioSemanalDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "horario_semanal_id", nullable = false)
    private HorarioSemanal horarioSemanal;

    @ManyToOne
    @JoinColumn(name = "empleado_id", nullable = false)
    private Empleado empleado;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "dia_semana", length = 20)
    private String diaSemana;

    @Column(name = "hora_entrada")
    private LocalTime horaEntrada;

    @Column(name = "hora_salida")
    private LocalTime horaSalida;

    @Column(name = "hora_almuerzo_inicio")
    private LocalTime horaAlmuerzoInicio;

    @Column(name = "hora_almuerzo_fin")
    private LocalTime horaAlmuerzoFin;

    @Column(name = "tipo_dia", length = 20)
    private String tipoDia; // normal, descanso, vacaciones, permiso, compensado

    @Column(name = "turno", length = 20)
    private String turno; // manana, tarde

    /** Funciones del turno: códigos separados por coma (p. ej. "SP,PRE"). */
    @Column(name = "funciones", length = 100)
    private String funciones;

    @Column(name = "origen_tipo_dia", length = 30)
    private String origenTipoDia; // manual, solicitud_aprobada

    @ManyToOne
    @JoinColumn(name = "solicitud_ref_id")
    private Solicitud solicitudRef;

    /** Publicado: el personal lo ve y cuenta para asistencia y solicitudes. Se publica por fila (persona y día). */
    @Column(name = "publicado", nullable = false)
    private Boolean publicado = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "publicado_por_id")
    private Usuario publicadoPor;

    @Column(name = "publicado_en")
    private LocalDateTime publicadoEn;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "modificado_por_id")
    private Usuario modificadoPor;

    @Column(name = "modificado_en")
    private LocalDateTime modificadoEn;

    public void publicar(Usuario por, LocalDateTime en) {
        this.publicado = true;
        this.publicadoPor = por;
        this.publicadoEn = en;
    }

    public void despublicar() {
        this.publicado = false;
        this.publicadoPor = null;
        this.publicadoEn = null;
    }

    /** Registro de quién cambió el día y cuándo. */
    public void registrarCambio(Usuario por, LocalDateTime en) {
        this.modificadoPor = por;
        this.modificadoEn = en;
    }

    public Boolean getPublicado() { return publicado; }
    public Usuario getPublicadoPor() { return publicadoPor; }
    public LocalDateTime getPublicadoEn() { return publicadoEn; }
    public Usuario getModificadoPor() { return modificadoPor; }
    public LocalDateTime getModificadoEn() { return modificadoEn; }

    // Constructores
    public HorarioSemanalDetalle() {
        this.tipoDia = "normal";
        this.origenTipoDia = "manual";
    }

    public HorarioSemanalDetalle(HorarioSemanal horarioSemanal, Empleado empleado, LocalDate fecha) {
        this();
        this.horarioSemanal = horarioSemanal;
        this.empleado = empleado;
        this.fecha = fecha;
        this.calcularDiaSemana();
    }

    // Calcular día de la semana en español
    public void calcularDiaSemana() {
        if (fecha != null) {
            String diaIngles = fecha.getDayOfWeek().toString().toLowerCase();
            this.diaSemana = traducirDiaAEspanol(diaIngles);
        }
    }

    private String traducirDiaAEspanol(String diaIngles) {
        switch (diaIngles) {
            case "monday": return "lunes";
            case "tuesday": return "martes";
            case "wednesday": return "miercoles";
            case "thursday": return "jueves";
            case "friday": return "viernes";
            case "saturday": return "sabado";
            case "sunday": return "domingo";
            default: return diaIngles;
        }
    }

    // Copiar datos desde un Horario base
    public void copiarDesdeHorarioBase(Horario horarioBase) {
        if (horarioBase != null) {
            this.horaEntrada = horarioBase.getHoraEntrada();
            this.horaSalida = horarioBase.getHoraSalida();
            this.horaAlmuerzoInicio = horarioBase.getHoraAlmuerzoInicio();
            this.horaAlmuerzoFin = horarioBase.getHoraAlmuerzoFin();
            this.tipoDia = horarioBase.getTipoDia() != null ? horarioBase.getTipoDia() : "normal";
            this.turno = horarioBase.getTurno();
            this.funciones = horarioBase.getFunciones();
            this.origenTipoDia = "manual";
        }
    }

    /** Origen de un día asignado por una solicitud aprobada. */
    public static final String ORIGEN_SOLICITUD_APROBADA = "solicitud_aprobada";
    /** Origen de un día reservado para una compensación pendiente (horario en borrador): no se le asigna turno. */
    public static final String ORIGEN_RESERVA = "reserva_solicitud";

    /** Día que viene de una solicitud (aprobada o reservada): el supervisor no lo edita. */
    public boolean esDeSolicitud() {
        return ORIGEN_SOLICITUD_APROBADA.equals(origenTipoDia) || ORIGEN_RESERVA.equals(origenTipoDia);
    }

    public boolean esReserva() {
        return ORIGEN_RESERVA.equals(origenTipoDia);
    }

    /** Reserva el día para una compensación pendiente: queda como no laboral y sin turno. */
    public void marcarPorReserva(Solicitud solicitud) {
        marcarPorSolicitud(solicitud);
        this.origenTipoDia = ORIGEN_RESERVA;
    }

    // Marcar como día de solicitud aprobada
    public void marcarPorSolicitud(Solicitud solicitud) {
        this.solicitudRef = solicitud;
        this.origenTipoDia = "solicitud_aprobada";

        // El tipo de dia lo define el catalogo de tipos de solicitud
        this.tipoDia = solicitud.getTipoSolicitud().getTipoDiaHorario();

        // Limpiar horarios cuando es día no laboral
        this.horaEntrada = null;
        this.horaSalida = null;
        this.horaAlmuerzoInicio = null;
        this.horaAlmuerzoFin = null;
        this.turno = null;
        this.funciones = null;
    }

    // Revertir a estado normal (cuando se rechaza una solicitud)
    public void revertirSolicitud() {
        this.solicitudRef = null;
        this.origenTipoDia = "manual";
        this.tipoDia = "normal";
    }

    // Getters y Setters
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public HorarioSemanal getHorarioSemanal() {
        return horarioSemanal;
    }

    public void setHorarioSemanal(HorarioSemanal horarioSemanal) {
        this.horarioSemanal = horarioSemanal;
    }

    public Empleado getEmpleado() {
        return empleado;
    }

    public void setEmpleado(Empleado empleado) {
        this.empleado = empleado;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public void setFecha(LocalDate fecha) {
        this.fecha = fecha;
        calcularDiaSemana();
    }

    public String getDiaSemana() {
        return diaSemana;
    }

    public void setDiaSemana(String diaSemana) {
        this.diaSemana = diaSemana;
    }

    public LocalTime getHoraEntrada() {
        return horaEntrada;
    }

    public void setHoraEntrada(LocalTime horaEntrada) {
        this.horaEntrada = horaEntrada;
    }

    public LocalTime getHoraSalida() {
        return horaSalida;
    }

    public void setHoraSalida(LocalTime horaSalida) {
        this.horaSalida = horaSalida;
    }

    public LocalTime getHoraAlmuerzoInicio() {
        return horaAlmuerzoInicio;
    }

    public void setHoraAlmuerzoInicio(LocalTime horaAlmuerzoInicio) {
        this.horaAlmuerzoInicio = horaAlmuerzoInicio;
    }

    public LocalTime getHoraAlmuerzoFin() {
        return horaAlmuerzoFin;
    }

    public void setHoraAlmuerzoFin(LocalTime horaAlmuerzoFin) {
        this.horaAlmuerzoFin = horaAlmuerzoFin;
    }

    public String getTipoDia() {
        return tipoDia;
    }

    public void setTipoDia(String tipoDia) {
        this.tipoDia = tipoDia;
    }

    public String getFunciones() { return funciones; }
    public void setFunciones(String funciones) { this.funciones = funciones; }

    public String getTurno() {
        return turno;
    }

    public void setTurno(String turno) {
        this.turno = turno;
    }

    public String getOrigenTipoDia() {
        return origenTipoDia;
    }

    public void setOrigenTipoDia(String origenTipoDia) {
        this.origenTipoDia = origenTipoDia;
    }

    public Solicitud getSolicitudRef() {
        return solicitudRef;
    }

    public void setSolicitudRef(Solicitud solicitudRef) {
        this.solicitudRef = solicitudRef;
    }
}
