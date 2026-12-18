package com.example.ControlNGR.entity;

import java.util.regex.Pattern;

/**
 * Tipos de documento de identidad del empleado y su formato.
 * DNI: 8 dígitos. CE (carné de extranjería): de 8 a 11 dígitos, según el año en que se emitió.
 */
public final class DocumentoIdentidad {
    public static final String DNI = "DNI";
    public static final String CE = "CE";

    private static final Pattern FORMATO_DNI = Pattern.compile("^[0-9]{8}$");
    private static final Pattern FORMATO_CE = Pattern.compile("^[0-9]{8,11}$");

    private DocumentoIdentidad() {}

    /** Tipo normalizado (DNI si no se indica). Lanza IllegalArgumentException si no es DNI ni CE. */
    public static String tipo(String tipo) {
        if (tipo == null || tipo.isBlank()) return DNI;
        String t = tipo.trim().toUpperCase();
        if (!DNI.equals(t) && !CE.equals(t)) {
            throw new IllegalArgumentException("Tipo de documento no válido: use DNI o CE");
        }
        return t;
    }

    /** Verifica que el número cumpla el formato de su tipo y lo devuelve sin espacios. */
    public static String numero(String tipo, String numero) {
        String n = numero == null ? "" : numero.trim();
        if (CE.equals(tipo)) {
            if (!FORMATO_CE.matcher(n).matches()) {
                throw new IllegalArgumentException("El carné de extranjería debe tener entre 8 y 11 dígitos");
            }
        } else if (!FORMATO_DNI.matcher(n).matches()) {
            throw new IllegalArgumentException("El DNI debe tener 8 dígitos");
        }
        return n;
    }
}
