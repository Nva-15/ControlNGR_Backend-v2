package com.example.ControlNGR.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Un rol responsable gestiona (o ve) a las personas de otro rol. */
@Entity
@Table(name = "reglas_alcance")
public class ReglaAlcance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "tipo_usuario_responsable_id", nullable = false)
    private TipoUsuario responsable;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "tipo_usuario_a_cargo_id", nullable = false)
    private TipoUsuario rolACargo;

    @Enumerated(EnumType.STRING)
    @Column(name = "permiso", nullable = false, length = 10)
    private PermisoAlcance permiso;

    @Column(name = "activo", nullable = false)
    private Boolean activo = true;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public TipoUsuario getResponsable() { return responsable; }
    public void setResponsable(TipoUsuario responsable) { this.responsable = responsable; }

    public TipoUsuario getRolACargo() { return rolACargo; }
    public void setRolACargo(TipoUsuario rolACargo) { this.rolACargo = rolACargo; }

    public PermisoAlcance getPermiso() { return permiso; }
    public void setPermiso(PermisoAlcance permiso) { this.permiso = permiso; }

    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}
