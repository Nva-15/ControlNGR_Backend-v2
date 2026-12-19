package com.example.ControlNGR.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.time.LocalDate;

/**
 * Datos personales y laborales. Las credenciales y el rol viven en {@link Usuario}.
 * Los getters getRol/getUsername/getUsuarioActivo se mantienen para que el JSON
 * que recibe el frontend siga teniendo la misma forma.
 */
@Entity
@Table(name = "empleados")
public class Empleado {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    /** DNI o CE (ver {@link DocumentoIdentidad}). */
    @Column(name = "tipo_documento", nullable = false, length = 3)
    private String tipoDocumento = DocumentoIdentidad.DNI;

    @Column(name = "dni", nullable = false, length = 20, unique = true)
    private String dni;

    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "cargo", length = 100)
    private String cargo;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "departamento_id")
    private Departamento departamento;

    /** Puesto que ocupa: de él salen el cargo, el departamento y el rol. */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "puesto_id")
    private Puesto puesto;

    /** Arma el horario de los de su mismo rol, incluido el suyo (lo activa solo el administrador). */
    @Column(name = "gestiona_propio_rol", nullable = false)
    private Boolean gestionaPropioRol = false;

    @Column(name = "email", length = 100)
    private String email;

    /** Fecha en que el empleado acepto el uso de su rostro para marcar (Ley 29733). */
    @JsonIgnore
    @Column(name = "consentimiento_facial_at")
    private java.time.LocalDateTime consentimientoFacialAt;

    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    @Column(name = "hobby", columnDefinition = "TEXT")
    private String hobby;

    @Column(name = "cumpleanos")
    private LocalDate cumpleanos;

    @Column(name = "ingreso")
    private LocalDate ingreso;

    @Column(name = "foto", length = 255)
    private String foto = "img/perfil.png";

    @Column(name = "activo", nullable = false)
    private Boolean activo = true;

    @Column(name = "identificador", length = 50, unique = true)
    private String identificador;

    @JsonIgnore
    @OneToOne(mappedBy = "empleado", fetch = FetchType.EAGER)
    private Usuario usuario;

    public Empleado() {}

    // ---- Datos derivados del usuario (solo lectura) ----
    @JsonProperty("rol")
    public String getRol() {
        return usuario != null ? usuario.getRol() : null;
    }

    @JsonProperty("username")
    public String getUsername() {
        return usuario != null ? usuario.getUsername() : null;
    }

    @JsonProperty("usuarioActivo")
    public Boolean getUsuarioActivo() {
        return usuario != null ? usuario.getActivo() : Boolean.FALSE;
    }

    /** Ultimo ingreso al sistema. No va en el JSON de la entidad: EmpleadoController lo agrega solo para quien administra. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public java.time.LocalDateTime getUltimoAcceso() {
        return usuario != null ? usuario.getUltimoAcceso() : null;
    }

    /** Aun no cambia la contraseña inicial o restablecida (igual que ultimoAcceso, solo para quien administra). */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public Boolean getDebeCambiarPassword() {
        return usuario != null && Boolean.TRUE.equals(usuario.getDebeCambiarPassword());
    }

    @JsonProperty("departamentoId")
    public Integer getDepartamentoId() {
        return departamento != null ? departamento.getId() : null;
    }

    @JsonProperty("departamentoNombre")
    public String getDepartamentoNombre() {
        return departamento != null ? departamento.getNombre() : null;
    }

    /** Su departamento está activo (o no tiene departamento). Un departamento desactivado no ingresa ni marca. */
    @JsonProperty("departamentoActivo")
    public boolean departamentoActivo() {
        return departamento == null || Boolean.TRUE.equals(departamento.getActivo());
    }

    /** Activo y con su departamento activo: puede ingresar, marcar y entra en horarios y tareas automáticas. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean estaHabilitado() {
        return Boolean.TRUE.equals(activo) && departamentoActivo();
    }

    // ---- Getters y Setters ----
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getDni() { return dni; }
    public void setDni(String dni) { this.dni = dni; }
    public String getTipoDocumento() { return tipoDocumento; }
    public void setTipoDocumento(String tipoDocumento) { this.tipoDocumento = tipoDocumento; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }

    public Departamento getDepartamento() { return departamento; }
    public void setDepartamento(Departamento departamento) { this.departamento = departamento; }

    public Boolean getGestionaPropioRol() { return gestionaPropioRol; }
    public void setGestionaPropioRol(Boolean gestionaPropioRol) { this.gestionaPropioRol = gestionaPropioRol; }

    public Puesto getPuesto() { return puesto; }
    public void setPuesto(Puesto puesto) { this.puesto = puesto; }

    @JsonProperty("puestoId")
    public Integer getPuestoId() { return puesto != null ? puesto.getId() : null; }

    @JsonProperty("puestoNombre")
    public String getPuestoNombre() { return puesto != null ? puesto.getNombre() : null; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public java.time.LocalDateTime getConsentimientoFacialAt() { return consentimientoFacialAt; }
    public void setConsentimientoFacialAt(java.time.LocalDateTime consentimientoFacialAt) { this.consentimientoFacialAt = consentimientoFacialAt; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public String getHobby() { return hobby; }
    public void setHobby(String hobby) { this.hobby = hobby; }

    public LocalDate getCumpleanos() { return cumpleanos; }
    public void setCumpleanos(LocalDate cumpleanos) { this.cumpleanos = cumpleanos; }

    public LocalDate getIngreso() { return ingreso; }
    public void setIngreso(LocalDate ingreso) { this.ingreso = ingreso; }

    public String getFoto() { return foto; }
    public void setFoto(String foto) { this.foto = foto; }

    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }

    public String getIdentificador() { return identificador; }
    public void setIdentificador(String identificador) { this.identificador = identificador; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    /** Su rol trabaja con horario (configurable por rol en el panel admin). Sin usuario: se asume que si. */
    @JsonIgnore
    public boolean tieneHorario() {
        return usuario == null || usuario.getTipoUsuario() == null || usuario.getTipoUsuario().tieneHorario();
    }
}
