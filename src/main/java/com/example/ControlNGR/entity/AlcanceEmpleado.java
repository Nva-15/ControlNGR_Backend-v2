package com.example.ControlNGR.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Excepción de alcance para una persona concreta: agrega o quita un rol, sin cambiar su rol. */
@Entity
@Table(name = "alcance_empleado")
public class AlcanceEmpleado {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "empleado_id", nullable = false)
    private Empleado empleado;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "tipo_usuario_id", nullable = false)
    private TipoUsuario tipoUsuario;

    @Enumerated(EnumType.STRING)
    @Column(name = "permiso", nullable = false, length = 10)
    private PermisoAlcance permiso;

    @Enumerated(EnumType.STRING)
    @Column(name = "efecto", nullable = false, length = 10)
    private EfectoAlcance efecto;

    @Column(name = "creado_por_usuario_id")
    private Integer creadoPorUsuarioId;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Empleado getEmpleado() { return empleado; }
    public void setEmpleado(Empleado empleado) { this.empleado = empleado; }

    public TipoUsuario getTipoUsuario() { return tipoUsuario; }
    public void setTipoUsuario(TipoUsuario tipoUsuario) { this.tipoUsuario = tipoUsuario; }

    public PermisoAlcance getPermiso() { return permiso; }
    public void setPermiso(PermisoAlcance permiso) { this.permiso = permiso; }

    public EfectoAlcance getEfecto() { return efecto; }
    public void setEfecto(EfectoAlcance efecto) { this.efecto = efecto; }

    public Integer getCreadoPorUsuarioId() { return creadoPorUsuarioId; }
    public void setCreadoPorUsuarioId(Integer creadoPorUsuarioId) { this.creadoPorUsuarioId = creadoPorUsuarioId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}
