package com.example.ControlNGR.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Validación de los ZIP de respaldo antes de restaurarlos. */
class RespaldoZipTest {

    @TempDir
    Path dir;

    private static final String SQL = """
            CREATE DATABASE /*!32312 IF NOT EXISTS*/ `controlngr` /*!40100 DEFAULT CHARACTER SET utf8mb4 */;
            USE `controlngr`;
            CREATE TABLE `empleados` (
              `id` int NOT NULL
            );
            INSERT INTO `empleados` VALUES (1);
            INSERT INTO `flyway_schema_history` VALUES (1,'1','init','SQL','V1__init.sql',1,'root','2026-01-01',10,1),(2,'2','x','SQL','V2__x.sql',2,'root','2026-01-01',10,1),(3,'10','y','SQL','V10__y.sql',3,'root','2026-01-01',10,1),(4,'9','z','SQL','V9__z.sql',4,'root','2026-01-01',10,1);
            """;

    private Path zip(Map<String, String> entradas) throws IOException {
        Path z = dir.resolve("r" + System.nanoTime() + ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(z))) {
            for (Map.Entry<String, String> e : entradas.entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey()));
                out.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return z;
    }

    @Test
    void reconoceVersionArchivosYFecha() throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("controlngr.sql", SQL);
        m.put("img/foto.jpg", "x");
        m.put("LEEME.txt", "Respaldo de Control NGR\nGenerado: 18/12/2026 11:30 (manual, admin)\n");
        RespaldoZip.Analisis a = RespaldoZip.analizar(zip(m));
        assertEquals("10", a.versionBd(), "la mayor versión es 10, no 9 (comparación numérica)");
        assertTrue(a.conArchivos());
        assertEquals("18/12/2026 11:30", a.generado());
    }

    @Test
    void soloBaseDeDatos() throws IOException {
        RespaldoZip.Analisis a = RespaldoZip.analizar(zip(Map.of("controlngr.sql", SQL)));
        assertFalse(a.conArchivos());
        assertNull(a.generado());
    }

    @Test
    void rechazaZipSinSqlOAjeno() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> RespaldoZip.analizar(zip(Map.of("otro.txt", "hola"))));
        assertThrows(IllegalArgumentException.class,
                () -> RespaldoZip.analizar(zip(Map.of("controlngr.sql", "CREATE TABLE `clientes` (id int);"))));
        Path noZip = dir.resolve("falso.zip");
        Files.writeString(noZip, "no soy un zip");
        assertThrows(IllegalArgumentException.class, () -> RespaldoZip.analizar(noZip));
    }

    @Test
    void rechazaRutasPeligrosas() throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("controlngr.sql", SQL);
        m.put("img/../../etc/passwd", "x");
        Path z = zip(m);
        assertThrows(IllegalArgumentException.class, () -> RespaldoZip.analizar(z));
        assertThrows(IllegalArgumentException.class, () -> RespaldoZip.nombreSeguro("/etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> RespaldoZip.nombreSeguro("C:\\Windows\\x"));
        assertEquals("img/a/b.jpg", RespaldoZip.nombreSeguro("img/a/b.jpg"));
    }

    @Test
    void extraeSqlSinCrearNiElegirLaBase() throws IOException {
        Path destino = dir.resolve("out.sql");
        RespaldoZip.extraerSql(zip(Map.of("controlngr.sql", SQL)), destino);
        String sql = Files.readString(destino);
        assertFalse(sql.contains("CREATE DATABASE"));
        assertFalse(sql.contains("USE `controlngr`"));
        assertTrue(sql.contains("INSERT INTO `empleados` VALUES (1);"));
    }

    @Test
    void extraeSoloFotosYEvidencias() throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("controlngr.sql", SQL);
        m.put("img/perfil/1.jpg", "foto");
        m.put("evidencias/2026/a.pdf", "pdf");
        m.put("otro/script.sh", "rm -rf /");
        Path destino = dir.resolve("ext");
        RespaldoZip.extraerArchivos(zip(m), destino);
        assertEquals("foto", Files.readString(destino.resolve("img/perfil/1.jpg")));
        assertEquals("pdf", Files.readString(destino.resolve("evidencias/2026/a.pdf")));
        assertFalse(Files.exists(destino.resolve("otro")));
    }

    @Test
    void comparaVersiones() {
        assertEquals(1, RespaldoZip.compararVersiones("20", "19"));
        assertEquals(-1, RespaldoZip.compararVersiones("9", "10"));
        assertEquals(0, RespaldoZip.compararVersiones("19", "19"));
        assertEquals("10", RespaldoZip.versionMayor("INSERT INTO `flyway_schema_history` VALUES (1,'9','a'),(2,'10','b'),(3,NULL,'r')"));
    }
}
