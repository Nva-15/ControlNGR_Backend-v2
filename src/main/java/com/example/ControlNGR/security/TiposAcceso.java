package com.example.ControlNGR.security;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Registro en memoria del tipo de acceso de cada rol (código → tipo). Arranca con el mapeo de los
 * roles de siempre y se recarga desde tipos_usuario al iniciar y cada vez que el admin cambia un rol.
 */
public final class TiposAcceso {

    private static final Map<String, TipoAcceso> POR_DEFECTO = Map.of(
            "director", TipoAcceso.GERENCIA, "gerente", TipoAcceso.GERENCIA,
            "jefe", TipoAcceso.JEFATURA, "gestor", TipoAcceso.JEFATURA,
            "supervisor", TipoAcceso.SUPERVISION,
            "tecnico", TipoAcceso.PERSONAL, "hd", TipoAcceso.PERSONAL, "noc", TipoAcceso.PERSONAL,
            "bo", TipoAcceso.PERSONAL, "asistente", TipoAcceso.PERSONAL);

    private static volatile Map<String, TipoAcceso> porCodigo = POR_DEFECTO;

    private TiposAcceso() {}

    /** Mapeo de los roles de siempre (el mismo que asigna la migración V28). */
    public static Map<String, TipoAcceso> porDefecto() { return POR_DEFECTO; }

    /** Tipo de acceso del rol; un código desconocido es Personal. */
    public static TipoAcceso de(String codigo) {
        if (codigo == null) return null;
        return porCodigo.getOrDefault(codigo.toLowerCase(), TipoAcceso.PERSONAL);
    }

    /** Reemplaza el registro completo (sin el rol del administrador). */
    public static void cargar(Map<String, TipoAcceso> nuevo) {
        Map<String, TipoAcceso> m = new HashMap<>();
        nuevo.forEach((k, v) -> { if (k != null && v != null && !Roles.esAdmin(k)) m.put(k.toLowerCase(), v); });
        porCodigo = Map.copyOf(m);
    }

    /** Todos los roles de personal (todos menos el administrador). */
    public static Set<String> codigosPersonal() { return porCodigo.keySet(); }
}
