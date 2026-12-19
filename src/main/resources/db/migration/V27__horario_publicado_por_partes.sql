-- Horario semanal publicado por partes: cada responsable publica las filas de su gente.
-- La publicación pasa de la semana (horarios_semanales.estado) a cada fila.
ALTER TABLE horarios_semanales_detalle
    ADD COLUMN publicado         TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN publicado_por_id  INT NULL,
    ADD COLUMN publicado_en      DATETIME NULL,
    ADD COLUMN modificado_por_id INT NULL,
    ADD COLUMN modificado_en     DATETIME NULL,
    ADD CONSTRAINT fk_detalle_publicado_por FOREIGN KEY (publicado_por_id) REFERENCES usuarios (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_detalle_modificado_por FOREIGN KEY (modificado_por_id) REFERENCES usuarios (id) ON DELETE SET NULL,
    ADD INDEX idx_detalle_fecha_publicado (fecha, publicado);

-- Lo que hoy está publicado (semanas activas o históricas) queda publicado fila por fila
UPDATE horarios_semanales_detalle d
JOIN horarios_semanales s ON s.id = d.horario_semanal_id
SET d.publicado = 1
WHERE s.estado IN ('activo', 'historico');

-- Casilla "arma el horario de su propio rol" (solo la activa el administrador)
ALTER TABLE empleados ADD COLUMN gestiona_propio_rol TINYINT(1) NOT NULL DEFAULT 0;

-- Soporte (técnico), Help Desk, NOC y Back Office trabajan en conjunto: cada uno ve el horario publicado de los cuatro
INSERT IGNORE INTO reglas_alcance (tipo_usuario_responsable_id, tipo_usuario_a_cargo_id, permiso)
SELECT r.id, c.id, 'VE'
FROM tipos_usuario r
JOIN tipos_usuario c ON LOWER(c.codigo) IN ('tecnico', 'hd', 'noc', 'bo')
WHERE LOWER(r.codigo) IN ('tecnico', 'hd', 'noc', 'bo');
