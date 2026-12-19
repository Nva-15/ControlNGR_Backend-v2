package com.example.ControlNGR.entity;

import jakarta.persistence.*;

/** Rol del sistema (admin, director, gerente, jefe, supervisor, gestor, tecnico, hd, noc, bo, asistente). */
@Entity
@Table(name = "tipos_usuario")
public class TipoUsuario {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "codigo", nullable = false, length = 20, unique = true)
    private String codigo;

    @Column(name = "nombre", nullable = false, length = 60)
    private String nombre;

    @Column(name = "descripcion", length = 255)
    private String descripcion;

    @Column(name = "nivel_jerarquia", nullable = false)
    private Integer nivelJerarquia = 0;

    @Column(name = "puede_solicitar", nullable = false)
    private Boolean puedeSolicitar = true;

    @Column(name = "marca_asistencia", nullable = false)
    private Boolean marcaAsistencia = true;

    /** Tiene horario: aparece en Horarios y en el reporte de asistencia, y se le calculan tardanzas.
     *  Si marca asistencia sin horario, tiene horario flexible (marca cualquier dia). */
    @Column(name = "con_horario", nullable = false)
    private Boolean conHorario = true;

    @Column(name = "es_sistema", nullable = false)
    private Boolean esSistema = false;

    @Column(name = "activo", nullable = false)
    private Boolean activo = true;

    /** Qué puede hacer el rol en el sistema (reemplaza las listas fijas de roles). */
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_acceso", nullable = false, length = 20)
    private com.example.ControlNGR.security.TipoAcceso tipoAcceso = com.example.ControlNGR.security.TipoAcceso.PERSONAL;

    public com.example.ControlNGR.security.TipoAcceso getTipoAcceso() { return tipoAcceso; }
    public void setTipoAcceso(com.example.ControlNGR.security.TipoAcceso tipoAcceso) { this.tipoAcceso = tipoAcceso; }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Integer getNivelJerarquia() { return nivelJerarquia; }
    public void setNivelJerarquia(Integer nivelJerarquia) { this.nivelJerarquia = nivelJerarquia; }

    public Boolean getPuedeSolicitar() { return puedeSolicitar; }
    public void setPuedeSolicitar(Boolean puedeSolicitar) { this.puedeSolicitar = puedeSolicitar; }

    public Boolean getMarcaAsistencia() { return marcaAsistencia; }
    public void setMarcaAsistencia(Boolean marcaAsistencia) { this.marcaAsistencia = marcaAsistencia; }

    public Boolean getConHorario() { return conHorario; }
    public void setConHorario(Boolean conHorario) { this.conHorario = conHorario; }

    /** Marca asistencia y trabaja con horario (aparece en Horarios y en el reporte de asistencia). */
    public boolean tieneHorario() {
        return Boolean.TRUE.equals(marcaAsistencia) && Boolean.TRUE.equals(conHorario);
    }

    public Boolean getEsSistema() { return esSistema; }
    public void setEsSistema(Boolean esSistema) { this.esSistema = esSistema; }

    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
}
