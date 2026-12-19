package com.example.ControlNGR.entity;

import java.util.regex.Pattern;

/** Formato del correo del empleado: el mismo al crearlo, al editarlo y desde su perfil. */
public final class Correo {
    private static final Pattern FORMATO = Pattern.compile("^[a-z0-9._%+-]+@[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}$");

    private Correo() {}

    /** Correo en minúsculas y sin espacios, o null si viene vacío. Lanza IllegalArgumentException si no es válido. */
    public static String normalizar(String correo) {
        if (correo == null || correo.isBlank()) return null;
        String c = correo.trim().toLowerCase();
        if (!FORMATO.matcher(c).matches()) {
            throw new IllegalArgumentException("Formato de correo inválido: use, por ejemplo, nombre@empresa.com");
        }
        return c;
    }
}
