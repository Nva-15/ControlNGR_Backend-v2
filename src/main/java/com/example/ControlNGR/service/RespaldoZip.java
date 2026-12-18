package com.example.ControlNGR.service;

import org.flywaydb.core.api.MigrationVersion;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lectura de los ZIP de respaldo (los que genera el panel): valida que sean de Control NGR, de qué
 * versión de la base son y si traen fotos y evidencias. Nunca confía en las rutas del ZIP.
 */
public final class RespaldoZip {

    public static final String SQL = "controlngr.sql";
    static final String IMG = "img/";
    static final String EVIDENCIAS = "evidencias/";
    private static final String LEEME = "LEEME.txt";
    /** Tope de lo que se descomprime (protege de un ZIP "bomba"). */
    static final long MAXIMO_DESCOMPRIMIDO = 20L * 1024 * 1024 * 1024;

    private static final Pattern VERSION_FLYWAY = Pattern.compile("\\(\\d+,'([0-9][0-9._]*)',");
    private static final Pattern GENERADO = Pattern.compile("Generado:\\s*(\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2})");

    private RespaldoZip() {
    }

    /** Lo que se sabe de un respaldo antes de restaurarlo. */
    public record Analisis(String versionBd, boolean conArchivos, String generado) {
    }

    public static Analisis analizar(Path zip) throws IOException {
        try (ZipFile z = abrir(zip)) {
            boolean conArchivos = false;
            ZipEntry sql = null;
            String generado = null;
            Enumeration<? extends ZipEntry> entradas = z.entries();
            while (entradas.hasMoreElements()) {
                ZipEntry e = entradas.nextElement();
                String nombre = nombreSeguro(e.getName());
                if (e.isDirectory()) continue;
                if (nombre.equals(SQL)) sql = e;
                else if (nombre.startsWith(IMG) || nombre.startsWith(EVIDENCIAS)) conArchivos = true;
                else if (nombre.equals(LEEME)) generado = leerGenerado(z, e);
            }
            if (sql == null) {
                throw new IllegalArgumentException("El ZIP no es un respaldo de Control NGR: no contiene " + SQL + ".");
            }
            return new Analisis(versionDelVolcado(z, sql), conArchivos, generado);
        }
    }

    /**
     * Copia el volcado SQL a {@code destino} sin las líneas que crean o eligen la base de datos
     * (CREATE DATABASE / USE): así se restaura en la base configurada, aunque tenga otro nombre.
     */
    public static void extraerSql(Path zip, Path destino) throws IOException {
        try (ZipFile z = abrir(zip)) {
            ZipEntry e = z.getEntry(SQL);
            if (e == null) throw new IllegalArgumentException("El respaldo no contiene " + SQL);
            long total = 0;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(z.getInputStream(e), StandardCharsets.UTF_8));
                 BufferedWriter out = Files.newBufferedWriter(destino, StandardCharsets.UTF_8)) {
                String linea;
                while ((linea = in.readLine()) != null) {
                    total += linea.length() + 1;
                    if (total > MAXIMO_DESCOMPRIMIDO) throw new IOException("El respaldo supera el tamaño máximo permitido");
                    if (eligeBaseDeDatos(linea)) continue;
                    out.write(linea);
                    out.write('\n');
                }
            }
        }
    }

    /** Extrae img/ y evidencias/ dentro de {@code destino} (destino/img, destino/evidencias). */
    public static void extraerArchivos(Path zip, Path destino) throws IOException {
        Path base = destino.toAbsolutePath().normalize();
        long total = 0;
        try (ZipFile z = abrir(zip)) {
            Enumeration<? extends ZipEntry> entradas = z.entries();
            while (entradas.hasMoreElements()) {
                ZipEntry e = entradas.nextElement();
                String nombre = nombreSeguro(e.getName());
                if (e.isDirectory() || !(nombre.startsWith(IMG) || nombre.startsWith(EVIDENCIAS))) continue;
                Path f = base.resolve(nombre).normalize();
                if (!f.startsWith(base)) throw new IllegalArgumentException("Ruta no válida en el respaldo: " + e.getName());
                Files.createDirectories(f.getParent());
                try (InputStream in = z.getInputStream(e); OutputStream out = Files.newOutputStream(f)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > MAXIMO_DESCOMPRIMIDO) throw new IOException("El respaldo supera el tamaño máximo permitido");
                        out.write(buf, 0, n);
                    }
                }
            }
        }
    }

    /** -1, 0 o 1 al comparar dos versiones de Flyway ("19" &lt; "20", "1.2" &lt; "1.10"). */
    public static int compararVersiones(String a, String b) {
        return Integer.signum(MigrationVersion.fromVersion(a).compareTo(MigrationVersion.fromVersion(b)));
    }

    /** Mayor versión registrada en una línea INSERT INTO `flyway_schema_history`, o null. */
    static String versionMayor(String lineaInsert) {
        Matcher m = VERSION_FLYWAY.matcher(lineaInsert);
        String mayor = null;
        while (m.find()) {
            String v = m.group(1);
            if (mayor == null || compararVersiones(v, mayor) > 0) mayor = v;
        }
        return mayor;
    }

    static boolean eligeBaseDeDatos(String linea) {
        return linea.startsWith("CREATE DATABASE ") || linea.startsWith("USE `");
    }

    /** Rechaza rutas absolutas o con ".." (un ZIP manipulado podría escribir fuera de la carpeta). */
    static String nombreSeguro(String nombre) {
        String n = nombre.replace('\\', '/');
        if (n.startsWith("/") || n.matches("^[A-Za-z]:.*") || n.equals("..") || n.startsWith("../")
                || n.contains("/../") || n.endsWith("/..")) {
            throw new IllegalArgumentException("El ZIP contiene una ruta no permitida: " + nombre);
        }
        return n;
    }

    private static String versionDelVolcado(ZipFile z, ZipEntry sql) throws IOException {
        boolean conEmpleados = false;
        String version = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(z.getInputStream(sql), StandardCharsets.UTF_8))) {
            String linea;
            while ((linea = in.readLine()) != null) {
                if (linea.startsWith("CREATE TABLE `empleados`")) conEmpleados = true;
                else if (linea.startsWith("INSERT INTO `flyway_schema_history` VALUES")) {
                    String v = versionMayor(linea);
                    if (v != null && (version == null || compararVersiones(v, version) > 0)) version = v;
                }
            }
        }
        if (!conEmpleados || version == null) {
            throw new IllegalArgumentException("El archivo " + SQL + " no es un respaldo de Control NGR reconocible.");
        }
        return version;
    }

    private static String leerGenerado(ZipFile z, ZipEntry e) throws IOException {
        if (e.getSize() > 64 * 1024) return null;
        try (InputStream in = z.getInputStream(e)) {
            Matcher m = GENERADO.matcher(new String(in.readNBytes(64 * 1024), StandardCharsets.UTF_8));
            return m.find() ? m.group(1) : null;
        }
    }

    private static ZipFile abrir(Path zip) throws IOException {
        try {
            return new ZipFile(zip.toFile(), StandardCharsets.UTF_8);
        } catch (java.util.zip.ZipException e) {
            throw new IllegalArgumentException("El archivo no es un ZIP válido.");
        }
    }
}
