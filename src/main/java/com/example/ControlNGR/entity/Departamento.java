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

    /** Fila del organigrama: PRINCIPAL (arriba, bajo la jefatura) o SECUNDARIA. */
    @Column(name = "organigrama_fila", nullable = false, length = 10)
    private String organigramaFila = "SECUNDARIA";

    /** Posición dentro de su fila (menor primero). */
    @Column(name = "organigrama_orden", nullable = false)
    private Integer organigramaOrden = 0;

    /** Color #rrggbb de su tarjeta; vacío = automático. */
    @Column(name = "organigrama_color", length = 7)
    private String organigramaColor;

    /** Ícono de Bootstrap Icons (bi-...); vacío = edificio. */
    @Column(name = "organigrama_icono", length = 40)
    private String organigramaIcono;

    public String getOrganigramaFila() { return organigramaFila; }
    public void setOrganigramaFila(String organigramaFila) { this.organigramaFila = organigramaFila; }

    public Integer getOrganigramaOrden() { return organigramaOrden; }
    public void setOrganigramaOrden(Integer organigramaOrden) { this.organigramaOrden = organigramaOrden; }

    public String getOrganigramaColor() { return organigramaColor; }
    public void setOrganigramaColor(String organigramaColor) { this.organigramaColor = organigramaColor; }

    public String getOrganigramaIcono() { return organigramaIcono; }
    public void setOrganigramaIcono(String organigramaIcono) { this.organigramaIcono = organigramaIcono; }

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
