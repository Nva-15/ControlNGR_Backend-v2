package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.Respaldo;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Restaura un respaldo desde el panel admin. Con el sistema en mantenimiento: crea un respaldo de
 * seguridad, reemplaza toda la base por la del respaldo, la lleva a la versión actual (Flyway),
 * repone las fotos y evidencias si el respaldo las trae y conserva la lista de respaldos de este
 * servidor. Si algo falla con la base ya tocada, vuelve sola al respaldo de seguridad.
 */
@Service
public class RestauracionService {

    private static final Logger log = LoggerFactory.getLogger(RestauracionService.class);
    private static final ZoneId ZONA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final long LIMITE_MINUTOS = 60;
    /** Tamaño máximo de un ZIP subido. */
    public static final long MAXIMO_SUBIDA = 4L * 1024 * 1024 * 1024;
    /** Datos propios de este servidor que no cambian al restaurar. */
    static final List<String> CONSERVADAS = List.of("respaldos", "restauraciones", "respaldo_programacion");
    public static final String CONFIRMACION = "RESTAURAR";

    private final RespaldoService respaldos;
    private final MantenimientoService mantenimiento;
    private final JdbcTemplate jdbc;
    private final Flyway flyway;

    public RestauracionService(RespaldoService respaldos, MantenimientoService mantenimiento,
                               JdbcTemplate jdbc, Flyway flyway) {
        this.respaldos = respaldos;
        this.mantenimiento = mantenimiento;
        this.jdbc = jdbc;
        this.flyway = flyway;
    }

    // ---------- Consultas ----------

    /** Últimas restauraciones (para el panel). */
    public List<Map<String, Object>> historial() {
        return jdbc.queryForList("SELECT id, archivo, respaldo_seguridad AS respaldoSeguridad, incluyo_archivos AS incluyoArchivos, "
                + "estado, mensaje, usuario, iniciado_en AS iniciadoEn, finalizado_en AS finalizadoEn "
                + "FROM restauraciones ORDER BY iniciado_en DESC, id DESC LIMIT 10");
    }

    /** Versión de la base que usa el sistema instalado (última migración aplicada). */
    public String versionActual() {
        MigrationInfo actual = flyway.info().current();
        return actual == null || actual.getVersion() == null ? "0" : actual.getVersion().getVersion();
    }

    // ---------- Subir un ZIP ----------

    /** Guarda un ZIP subido, lo valida y lo agrega a la lista de respaldos. */
    public Map<String, Object> subir(InputStream contenido, String nombreOriginal, String usuario) throws IOException {
        String nombre = nombreOriginal == null || nombreOriginal.isBlank() ? "respaldo.zip"
                : Path.of(nombreOriginal.replace('\\', '/')).getFileName().toString();
        if (!nombre.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new IllegalArgumentException("Suba el archivo .zip de un respaldo de Control NGR.");
        }
        Files.createDirectories(respaldos.carpeta());
        Path temporal = respaldos.carpeta().resolve(".tmp_subida_" + UUID.randomUUID() + ".zip");
        try {
            try (OutputStream out = Files.newOutputStream(temporal)) {
                byte[] buf = new byte[64 * 1024];
                long total = 0;
                int n;
                while ((n = contenido.read(buf)) > 0) {
                    total += n;
                    if (total > MAXIMO_SUBIDA) {
                        throw new IllegalArgumentException("El archivo supera el máximo de " + (MAXIMO_SUBIDA >> 30) + " GB.");
                    }
                    out.write(buf, 0, n);
                }
            }
            RespaldoZip.Analisis a = validar(temporal);
            Map<String, Object> r = respaldos.registrarSubido(temporal, nombre, a, usuario);
            log.info("Respaldo subido por {}: {} (base v{})", usuario, nombre, a.versionBd());
            return r;
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    // ---------- Restaurar ----------

    /** Valida e inicia la restauración en segundo plano; el sistema entra en mantenimiento. */
    public Map<String, Object> iniciar(Long respaldoId, String usuario) throws IOException {
        Respaldo r = respaldos.completado(respaldoId);
        Path zip = respaldos.rutaDe(r.getArchivo());
        RespaldoZip.Analisis a = validar(zip);
        if (mantenimiento.activo() || !respaldos.tomarTurno()) {
            throw new IllegalStateException("Hay un respaldo o una restauración en curso. Espere a que termine.");
        }
        try {
            mantenimiento.iniciar("Preparando la restauración");
            final String archivo = r.getArchivo();
            // De un ZIP subido interesa la fecha en que se generó, no la de subida
            final String fechaRespaldo = a.generado() != null ? a.generado() : r.getIniciadoEn().format(FECHA);
            respaldos.enSegundoPlano(() -> ejecutar(archivo, fechaRespaldo, zip, a, usuario));
        } catch (RuntimeException e) {
            mantenimiento.terminar(false, "No se pudo iniciar la restauración: " + e.getMessage());
            respaldos.soltarTurno();
            throw e;
        }
        log.warn("Restauración del respaldo {} iniciada por {}", r.getArchivo(), usuario);
        return Map.of("mensaje", "Restauración iniciada. El sistema estará en mantenimiento unos minutos.",
                "conArchivos", a.conArchivos());
    }

    /** Es un respaldo de Control NGR y no es de una versión más nueva que la instalada. */
    RespaldoZip.Analisis validar(Path zip) throws IOException {
        RespaldoZip.Analisis a = RespaldoZip.analizar(zip);
        String actual = versionActual();
        if (RespaldoZip.compararVersiones(a.versionBd(), actual) > 0) {
            throw new IllegalArgumentException("Este respaldo es de una versión más nueva del sistema (base v" + a.versionBd()
                    + ") que la instalada (v" + actual + "). Actualice el sistema antes de restaurarlo.");
        }
        return a;
    }

    private void ejecutar(String archivo, String fechaRespaldo, Path zip, RespaldoZip.Analisis a, String usuario) {
        LocalDateTime inicio = ahora();
        Path trabajo = respaldos.carpeta().resolve(".tmp_restaurar_" + System.currentTimeMillis());
        Respaldo seguridad = null;
        List<Tabla> conservadas = List.of();
        boolean baseTocada = false;
        try {
            Thread.sleep(2000); // las peticiones que ya estaban en curso terminan
            mantenimiento.paso("Creando un respaldo de seguridad del estado actual");
            seguridad = respaldos.respaldoDeSeguridad(a.conArchivos(), usuario);
            if (seguridad == null || !"COMPLETADO".equals(seguridad.getEstado())) {
                throw new Abortada("No se pudo crear el respaldo de seguridad"
                        + (seguridad != null && seguridad.getMensaje() != null ? ": " + seguridad.getMensaje() : "")
                        + ". No se cambió nada.");
            }
            mantenimiento.paso("Preparando el respaldo");
            Files.createDirectories(trabajo);
            conservadas = leerConservadas();
            baseTocada = true;
            aplicar(zip, a.conArchivos(), trabajo, conservadas);

            String msg = "Se restauró el respaldo del " + fechaRespaldo
                    + (a.conArchivos() ? " con fotos y evidencias" : " (solo base de datos)")
                    + ". Si necesita volver atrás, restaure " + seguridad.getArchivo() + ".";
            registrar(archivo, seguridad.getArchivo(), a.conArchivos(), "COMPLETADO", msg, usuario, inicio);
            log.warn("Restauración completada: {} (seguridad: {})", archivo, seguridad.getArchivo());
            mantenimiento.terminar(true, msg);
        } catch (Exception e) {
            String causa = e instanceof Abortada ? e.getMessage()
                    : (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            log.error("Restauración de {} fallida", archivo, e);
            String msg = e instanceof Abortada ? causa : "No se pudo restaurar el respaldo: " + causa;
            if (baseTocada && seguridad != null) {
                mantenimiento.paso("Hubo un error: volviendo al estado anterior");
                try {
                    limpiar(trabajo);
                    Files.createDirectories(trabajo);
                    aplicar(respaldos.rutaDe(seguridad.getArchivo()), Boolean.TRUE.equals(seguridad.getIncluyeArchivos()),
                            trabajo, conservadas);
                    msg += ". El sistema volvió al estado anterior; no se perdió nada.";
                } catch (Exception e2) {
                    log.error("No se pudo volver al respaldo de seguridad {}", seguridad.getArchivo(), e2);
                    msg += ". ATENCIÓN: tampoco se pudo volver al estado anterior. Restaure " + seguridad.getArchivo()
                            + " con scripts/restaurar desde el servidor.";
                }
            }
            try {
                registrar(archivo, seguridad == null ? null : seguridad.getArchivo(), a.conArchivos(), "FALLIDO", msg, usuario, inicio);
            } catch (Exception e3) {
                log.error("No se pudo registrar la restauración fallida", e3);
            }
            mantenimiento.terminar(false, msg);
        } finally {
            limpiar(trabajo);
            respaldos.soltarTurno();
        }
    }

    /** Reemplaza la base (y los archivos, si corresponde) por los del ZIP y la deja en la versión actual. */
    private void aplicar(Path zip, boolean conArchivos, Path trabajo, List<Tabla> conservadas)
            throws IOException, InterruptedException {
        Path sql = trabajo.resolve(RespaldoZip.SQL);
        RespaldoZip.extraerSql(zip, sql);
        if (conArchivos) RespaldoZip.extraerArchivos(zip, trabajo);

        mantenimiento.paso("Restaurando la base de datos");
        vaciarBaseDeDatos();
        importar(sql);

        mantenimiento.paso("Actualizando la base de datos a la versión actual del sistema");
        flyway.migrate();
        reponerConservadas(conservadas);

        if (conArchivos) {
            mantenimiento.paso("Restaurando fotos y evidencias");
            reemplazarCarpeta(trabajo.resolve("img"), respaldos.carpetaImagenes());
            reemplazarCarpeta(trabajo.resolve("evidencias"), respaldos.carpetaEvidencias());
        }
    }

    // ---------- Base de datos ----------

    private record Tabla(String nombre, List<Map<String, Object>> filas) {
    }

    private List<Tabla> leerConservadas() {
        List<Tabla> lista = new ArrayList<>();
        for (String t : CONSERVADAS) {
            if (existeTabla(t)) lista.add(new Tabla(t, jdbc.queryForList("SELECT * FROM `" + t + "`")));
        }
        return lista;
    }

    /** Vuelve a poner las tablas propias de este servidor (con las columnas que existan ahora). */
    private void reponerConservadas(List<Tabla> conservadas) {
        for (Tabla t : conservadas) {
            if (!existeTabla(t.nombre())) continue;
            Set<String> columnas = new HashSet<>(jdbc.queryForList(
                    "SELECT column_name FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ?",
                    String.class, t.nombre()));
            jdbc.update("DELETE FROM `" + t.nombre() + "`");
            for (Map<String, Object> fila : t.filas()) {
                List<String> cols = fila.keySet().stream().filter(c -> columnas.contains(c)).toList();
                if (cols.isEmpty()) continue;
                String sql = "INSERT INTO `" + t.nombre() + "` (" + String.join(", ", cols.stream().map(c -> "`" + c + "`").toList())
                        + ") VALUES (" + String.join(", ", Collections.nCopies(cols.size(), "?")) + ")";
                jdbc.update(sql, cols.stream().map(fila::get).toArray());
            }
        }
    }

    private boolean existeTabla(String nombre) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                Integer.class, nombre);
        return n != null && n > 0;
    }

    /** Borra todas las tablas, vistas y rutinas de la base configurada (no la base en sí). */
    private void vaciarBaseDeDatos() {
        jdbc.execute((ConnectionCallback<Void>) con -> {
            try (Statement st = con.createStatement()) {
                List<String[]> objetos = new ArrayList<>();
                try (var rs = st.executeQuery("SELECT table_name, table_type FROM information_schema.tables WHERE table_schema = DATABASE()")) {
                    while (rs.next()) objetos.add(new String[] { rs.getString(1), rs.getString(2) });
                }
                List<String[]> rutinas = new ArrayList<>();
                try (var rs = st.executeQuery("SELECT routine_name, routine_type FROM information_schema.routines WHERE routine_schema = DATABASE()")) {
                    while (rs.next()) rutinas.add(new String[] { rs.getString(1), rs.getString(2) });
                }
                st.execute("SET FOREIGN_KEY_CHECKS = 0");
                try {
                    for (String[] o : objetos) {
                        st.execute(("VIEW".equals(o[1]) ? "DROP VIEW IF EXISTS `" : "DROP TABLE IF EXISTS `") + o[0].replace("`", "``") + "`");
                    }
                    for (String[] r : rutinas) {
                        st.execute("DROP " + ("FUNCTION".equals(r[1]) ? "FUNCTION" : "PROCEDURE") + " IF EXISTS `" + r[0].replace("`", "``") + "`");
                    }
                } finally {
                    st.execute("SET FOREIGN_KEY_CHECKS = 1");
                }
            }
            return null;
        });
    }

    /** Importa el volcado con el cliente mysql (el mismo que usa scripts/restaurar). */
    private void importar(Path sql) throws IOException, InterruptedException {
        String[] c = respaldos.conexion();
        List<String> comando = List.of("mysql", "-h", c[0], "-P", c[1], "-u", c[3],
                "--default-character-set=utf8mb4", "--max-allowed-packet=512M", c[2]);
        Path errores = sql.resolveSibling("errores.txt");
        ProcessBuilder pb = new ProcessBuilder(comando)
                .redirectInput(sql.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(errores.toFile());
        pb.environment().put("MYSQL_PWD", c[4]);
        Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            throw new IOException("El cliente mysql no está instalado en el servidor del backend", e);
        }
        if (!p.waitFor(LIMITE_MINUTOS, TimeUnit.MINUTES)) {
            p.destroyForcibly();
            throw new IOException("La restauración superó el tiempo máximo de " + LIMITE_MINUTOS + " minutos");
        }
        if (p.exitValue() != 0) {
            String detalle = Files.exists(errores) ? Files.readString(errores, StandardCharsets.UTF_8)
                    .replaceAll("(?m)^mysql: \\[Warning\\].*$", "").trim() : "";
            throw new IOException("mysql terminó con error " + p.exitValue() + (detalle.isEmpty() ? "" : ": " + detalle));
        }
    }

    private void registrar(String archivo, String seguridad, boolean conArchivos, String estado, String mensaje,
                           String usuario, LocalDateTime inicio) {
        jdbc.update("INSERT INTO restauraciones (archivo, respaldo_seguridad, incluyo_archivos, estado, mensaje, usuario, "
                        + "iniciado_en, finalizado_en) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                archivo, seguridad, conArchivos, estado, mensaje.length() > 500 ? mensaje.substring(0, 500) : mensaje,
                usuario, inicio, ahora());
    }

    // ---------- Archivos ----------

    /** Deja en {@code destino} exactamente lo de {@code origen} (la carpeta en sí no se borra: puede ser un volumen). */
    private static void reemplazarCarpeta(Path origen, Path destino) throws IOException {
        Files.createDirectories(destino);
        try (Stream<Path> s = Files.list(destino)) {
            for (Path p : s.toList()) borrarRecursivo(p);
        }
        if (!Files.isDirectory(origen)) return;
        try (Stream<Path> s = Files.walk(origen)) {
            for (Path p : s.toList()) {
                Path d = destino.resolve(origen.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(d);
                else Files.copy(p, d, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void borrarRecursivo(Path p) throws IOException {
        if (!Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        if (Files.isDirectory(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            try (Stream<Path> s = Files.list(p)) {
                for (Path h : s.toList()) borrarRecursivo(h);
            }
        }
        Files.delete(p);
    }

    private static void limpiar(Path carpeta) {
        try {
            borrarRecursivo(carpeta);
        } catch (IOException e) {
            log.warn("No se pudo borrar la carpeta temporal {}", carpeta, e);
        }
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZONA).withNano(0);
    }

    /** Fallo antes de tocar la base: no hay nada que deshacer. */
    private static class Abortada extends RuntimeException {
        Abortada(String mensaje) {
            super(mensaje);
        }
    }
}
