package com.example.ControlNGR.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

/**
 * Puesto de trabajo de un departamento ("Analista de Data Maestra"). Define el rol (perfil de acceso) de
 * quienes lo ocupan; el empleado toma de su puesto el cargo, el departamento y el rol.
 */
@Entity
@Table(name = "puestos")
public class Puesto {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "departamento_id")
    private Departamento departamento;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "tipo_usuario_id", nullable = false)
    private TipoUsuario tipoUsuario;

    @Column(name = "descripcion", length = 255)
    private String descripcion;

    @Column(name = "activo", nullable = false)
    private Boolean activo = true;

    /** Solo en respuestas del panel: empleados (activos o no) que lo ocupan. */
    @Transient
    private Long empleados;

    /** Solo al editarlo: empleados a los que se les actualizó cargo, departamento o rol. */
    @Transient
    private Integer actualizados;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public Departamento getDepartamento() { return departamento; }
    public void setDepartamento(Departamento departamento) { this.departamento = departamento; }
    public TipoUsuario getTipoUsuario() { return tipoUsuario; }
    public void setTipoUsuario(TipoUsuario tipoUsuario) { this.tipoUsuario = tipoUsuario; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
    public Long getEmpleados() { return empleados; }
    public void setEmpleados(Long empleados) { this.empleados = empleados; }
    public Integer getActualizados() { return actualizados; }
    public void setActualizados(Integer actualizados) { this.actualizados = actualizados; }

    @JsonProperty("departamentoId")
    public Integer getDepartamentoId() { return departamento != null ? departamento.getId() : null; }

    @JsonProperty("departamentoNombre")
    public String getDepartamentoNombre() { return departamento != null ? departamento.getNombre() : null; }

    /** false si su departamento está desactivado: no se asigna a nadie. */
    @JsonProperty("departamentoActivo")
    public boolean departamentoActivo() { return departamento == null || Boolean.TRUE.equals(departamento.getActivo()); }

    @JsonProperty("rol")
    public String getRol() { return tipoUsuario != null ? tipoUsuario.getCodigo() : null; }

    @JsonProperty("rolNombre")
    public String getRolNombre() { return tipoUsuario != null ? tipoUsuario.getNombre() : null; }

    /** Se puede asignar a alguien: activo y en un departamento activo (o sin departamento). */
    @JsonIgnore
    public boolean asignable() { return Boolean.TRUE.equals(activo) && departamentoActivo(); }
}
