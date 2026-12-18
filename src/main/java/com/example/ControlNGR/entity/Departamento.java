package com.example.ControlNGR.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "departamentos")
public class Departamento {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "nombre", nullable = false, length = 100, unique = true)
    private String nombre;

    @Column(name = "descripcion", length = 255)
    private String descripcion;

    @Column(name = "responsable_id")
    private Integer responsableId;

    @Column(name = "activo", nullable = false)
    private Boolean activo = true;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Integer getResponsableId() { return responsableId; }
    public void setResponsableId(Integer responsableId) { this.responsableId = responsableId; }

    /** Solo en la respuesta al reactivarlo: colaboradores que volvieron a los horarios en ese momento. */
    @Transient
    private Integer incorporadosAlHorario;

    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }

    /** Solo en la respuesta al reactivarlo: periodos de vacaciones abonados en ese momento. */
    @Transient
    private Integer vacacionesAbonadas;

    public Integer getVacacionesAbonadas() { return vacacionesAbonadas; }
    public void setVacacionesAbonadas(Integer vacacionesAbonadas) { this.vacacionesAbonadas = vacacionesAbonadas; }

    public Integer getIncorporadosAlHorario() { return incorporadosAlHorario; }
    public void setIncorporadosAlHorario(Integer incorporadosAlHorario) { this.incorporadosAlHorario = incorporadosAlHorario; }
}
