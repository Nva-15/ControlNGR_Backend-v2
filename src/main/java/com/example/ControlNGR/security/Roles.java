package com.example.ControlNGR.security;

import java.util.Set;

/**
 * Codigos de rol (tabla tipos_usuario) y permisos por tipo de acceso (ver TiposAcceso).
 * Quien aprueba a quien NO esta aqui: se configura en la tabla reglas_aprobacion.
 */
public final class Roles {

    public static final String ADMIN = "admin";
    public static final String DIRECTOR = "director";
    public static final String GERENTE = "gerente";
    public static final String JEFE = "jefe";
    public static final String SUPERVISOR = "supervisor";
    public static final String GESTOR = "gestor";
    public static final String TECNICO = "tecnico";
    public static final String HD = "hd";
    public static final String NOC = "noc";
    public static final String BO = "bo";
    public static final String ASISTENTE = "asistente";

    // Autoridades de Spring Security por tipo de acceso (acumulativas)
    public static final String ACCESO_PERSONAL = "ACCESO_PERSONAL";
    public static final String ACCESO_SUPERVISION = "ACCESO_SUPERVISION";
    public static final String ACCESO_JEFATURA = "ACCESO_JEFATURA";
    public static final String ACCESO_GERENCIA = "ACCESO_GERENCIA";
    public static final String ROLE_ADMIN = "ROLE_ADMIN";

    private Roles() {}

    public static boolean esAdmin(String rol) {
        return ADMIN.equalsIgnoreCase(rol);
    }

    /** Ve a toda la empresa (tipo de acceso Gerencia). */
    public static boolean esGerencia(String rol) {
        return !esAdmin(rol) && rol != null && TiposAcceso.de(rol).esGerencia();
    }

    /** Administra accesos de su línea (Jefatura o más). */
    public static boolean esJefatura(String rol) {
        return !esAdmin(rol) && rol != null && TiposAcceso.de(rol).esJefatura();
    }

    /** Puede tener gente a cargo (Supervisión o más). */
    public static boolean esGestion(String rol) {
        return !esAdmin(rol) && rol != null && TiposAcceso.de(rol).esGestion();
    }

    /** Autoridades del usuario: ROLE_<CODIGO> más las de su tipo de acceso y las de los tipos inferiores. */
    public static java.util.List<String> autoridades(String rol) {
        if (rol == null) return java.util.List.of();
        if (esAdmin(rol)) return java.util.List.of(ROLE_ADMIN);
        TipoAcceso t = TiposAcceso.de(rol);
        java.util.List<String> a = new java.util.ArrayList<>(java.util.List.of("ROLE_" + rol.toUpperCase(), ACCESO_PERSONAL));
        if (t.esGestion()) a.add(ACCESO_SUPERVISION);
        if (t.esJefatura()) a.add(ACCESO_JEFATURA);
        if (t.esGerencia()) a.add(ACCESO_GERENCIA);
        return java.util.List.copyOf(a);
    }

    /** Todos los roles de personal (todos menos admin), según el registro de tipos de acceso. */
    public static Set<String> personal() {
        return TiposAcceso.codigosPersonal();
    }

}
