-- ============================================================
-- Control NGR - Catálogo de turnos
-- Turnos que el editor de horarios ofrece para asignar (se administran en Panel admin → Turnos y funciones).
-- Eliminar uno no cambia los horarios ya asignados: solo deja de ofrecerse.
-- ============================================================
CREATE TABLE turnos_catalogo (
    id                   INT AUTO_INCREMENT PRIMARY KEY,
    nombre               VARCHAR(60)  NULL COMMENT 'Nombre opcional, p. ej. Mañana presencial',
    turno                VARCHAR(10)  NOT NULL COMMENT 'manana o tarde',
    hora_entrada         TIME         NOT NULL,
    hora_salida          TIME         NOT NULL,
    hora_almuerzo_inicio TIME         NULL,
    hora_almuerzo_fin    TIME         NULL,
    funciones            VARCHAR(100) NULL COMMENT 'Códigos de funciones de turno separados por coma',
    fecha_creacion       DATETIME     NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Se parte de los turnos de los horarios base (un turno por combinación de horas y funciones)
INSERT INTO turnos_catalogo (turno, hora_entrada, hora_salida, hora_almuerzo_inicio, hora_almuerzo_fin, funciones)
SELECT t, e, s, MIN(ai), MIN(af), f
  FROM (SELECT IF(turno = 'tarde', 'tarde', 'manana') AS t, hora_entrada AS e, hora_salida AS s,
               IF(turno = 'tarde', NULL, hora_almuerzo_inicio) AS ai, IF(turno = 'tarde', NULL, hora_almuerzo_fin) AS af,
               NULLIF(funciones, '') AS f
          FROM horarios
         WHERE tipo_dia = 'normal' AND hora_entrada IS NOT NULL AND hora_salida IS NOT NULL
           AND hora_entrada <> hora_salida) x
 GROUP BY t, e, s, f
 ORDER BY t, e, s;
