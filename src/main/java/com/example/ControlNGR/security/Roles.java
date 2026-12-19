package com.example.ControlNGR.security;

import java.util.List;
import java.util.Set;

/**
 * Codigos de rol (tabla tipos_usuario) y agrupaciones usadas en permisos.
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

    /** Alta direccion: ve a toda la empresa (reportes, saldos, solicitudes). */
    public static final Set<String> GERENCIA = Set.of(DIRECTOR, GERENTE);

    /** Jefaturas que administran accesos (usuario y contraseña), siempre dentro de su linea. */
    public static final Set<String> JEFATURAS = Set.of(DIRECTOR, GERENTE, JEFE, GESTOR);

    /** Personal operativo a cargo de los supervisores. */
    public static final Set<String> OPERATIVOS = Set.of(TECNICO, HD, NOC, BO);

    /** Roles con personal a cargo (gestionan horarios, eventos, empleados). */
    public static final Set<String> GESTION = Set.of(DIRECTOR, GERENTE, JEFE, SUPERVISOR, GESTOR);

    /** Todos los roles de personal (todos menos admin). */
    public static final List<String> PERSONAL = List.of(
            DIRECTOR, GERENTE, JEFE, SUPERVISOR, GESTOR, TECNICO, HD, NOC, BO, ASISTENTE);

    // Autoridades de Spring Security (ROLE_ + codigo en mayusculas)
    public static final String[] AUTH_PERSONAL = PERSONAL.stream().map(String::toUpperCase).toArray(String[]::new);
    public static final String[] AUTH_PERSONAL_Y_ADMIN = concat(AUTH_PERSONAL, "ADMIN");
    public static final String[] AUTH_GESTION = {"DIRECTOR", "GERENTE", "JEFE", "SUPERVISOR", "GESTOR"};
    public static final String[] AUTH_GESTION_Y_ADMIN = concat(AUTH_GESTION, "ADMIN");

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

    /** Todos los roles de personal (todos menos admin), según el registro de tipos de acceso. */
    public static Set<String> personal() {
        return TiposAcceso.codigosPersonal();
    }

    private static String[] concat(String[] base, String extra) {
        String[] r = java.util.Arrays.copyOf(base, base.length + 1);
        r[base.length] = extra;
        return r;
    }
}
