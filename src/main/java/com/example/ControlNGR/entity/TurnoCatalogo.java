package com.example.ControlNGR.entity;

import java.time.LocalTime;
import java.util.List;
import com.example.ControlNGR.service.FuncionTurnoService;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

/** Turno del catálogo: lo que el editor de horarios ofrece para asignar (horas, refrigerio y funciones). */
@Entity
@Table(name = "turnos_catalogo")
public class TurnoCatalogo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "nombre", length = 60)
    private String nombre;

    /** manana o tarde. */
    @Column(name = "turno", nullable = false, length = 10)
    private String turno;

    @JsonFormat(pattern = "HH:mm")
    @Column(name = "hora_entrada", nullable = false)
    private LocalTime horaEntrada;

    @JsonFormat(pattern = "HH:mm")
    @Column(name = "hora_salida", nullable = false)
    private LocalTime horaSalida;

    @JsonFormat(pattern = "HH:mm")
    @Column(name = "hora_almuerzo_inicio")
    private LocalTime horaAlmuerzoInicio;

    @JsonFormat(pattern = "HH:mm")
    @Column(name = "hora_almuerzo_fin")
    private LocalTime horaAlmuerzoFin;

    /** "SP,PRE": en el JSON va como lista. */
    @JsonIgnore
    @Column(name = "funciones", length = 100)
    private String funciones;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getTurno() { return turno; }
    public void setTurno(String turno) { this.turno = turno; }

    public LocalTime getHoraEntrada() { return horaEntrada; }
    public void setHoraEntrada(LocalTime horaEntrada) { this.horaEntrada = horaEntrada; }

    public LocalTime getHoraSalida() { return horaSalida; }
    public void setHoraSalida(LocalTime horaSalida) { this.horaSalida = horaSalida; }

    public LocalTime getHoraAlmuerzoInicio() { return horaAlmuerzoInicio; }
    public void setHoraAlmuerzoInicio(LocalTime horaAlmuerzoInicio) { this.horaAlmuerzoInicio = horaAlmuerzoInicio; }

    public LocalTime getHoraAlmuerzoFin() { return horaAlmuerzoFin; }
    public void setHoraAlmuerzoFin(LocalTime horaAlmuerzoFin) { this.horaAlmuerzoFin = horaAlmuerzoFin; }

    public String getFunciones() { return funciones; }
    public void setFunciones(String funciones) { this.funciones = funciones; }

    @JsonProperty("funciones")
    public List<String> getFuncionesLista() { return FuncionTurnoService.aLista(funciones); }
}
