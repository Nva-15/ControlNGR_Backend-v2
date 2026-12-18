package com.example.ControlNGR.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Aviso dentro del sistema para un colaborador (p. ej. su compensación fue reservada o aprobada). */
@Entity
@Table(name = "avisos_empleado")
public class AvisoEmpleado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "empleado_id", nullable = false)
    private Empleado empleado;

    @Column(name = "solicitud_id")
    private Integer solicitudId;

    @Column(name = "titulo", nullable = false, length = 150)
    private String titulo;

    @Column(name = "mensaje", nullable = false, length = 600)
    private String mensaje;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    @Column(name = "leido_en")
    private LocalDateTime leidoEn;

    public AvisoEmpleado() {}

    public AvisoEmpleado(Empleado empleado, Integer solicitudId, String titulo, String mensaje, LocalDateTime creadoEn) {
        this.empleado = empleado;
        this.solicitudId = solicitudId;
        this.titulo = titulo;
        this.mensaje = mensaje;
        this.creadoEn = creadoEn;
    }

    public Long getId() { return id; }
    public Empleado getEmpleado() { return empleado; }
    public Integer getSolicitudId() { return solicitudId; }
    public String getTitulo() { return titulo; }
    public String getMensaje() { return mensaje; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
    public LocalDateTime getLeidoEn() { return leidoEn; }
    public void setLeidoEn(LocalDateTime leidoEn) { this.leidoEn = leidoEn; }
}
