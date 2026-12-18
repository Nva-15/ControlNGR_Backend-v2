-- ============================================================
-- Control NGR - Catálogo de puestos
-- Un puesto ("Analista de Data Maestra") pertenece a un departamento y define el rol (perfil de acceso)
-- de quienes lo ocupan. El empleado toma de su puesto el cargo, el departamento y el rol.
-- Los puestos se crean a partir de las combinaciones departamento + cargo + rol que ya existen; si un
-- mismo cargo tiene dos roles en un departamento, se distinguen con el nombre del rol entre paréntesis.
-- El campo "nivel" del empleado se elimina: el organigrama se arma con el rol y el departamento.
-- ============================================================
CREATE TABLE puestos (
    id               INT          AUTO_INCREMENT PRIMARY KEY,
    nombre           VARCHAR(150) NOT NULL COMMENT 'Se copia como cargo de quienes lo ocupan',
    departamento_id  INT          NULL,
    tipo_usuario_id  INT          NOT NULL COMMENT 'Rol (perfil de acceso) de quienes lo ocupan',
    descripcion      VARCHAR(255) NULL,
    activo           BOOLEAN      NOT NULL DEFAULT TRUE COMMENT 'Inactivo: no se asigna a nadie más',
    cargo_origen     VARCHAR(100) NULL,
    CONSTRAINT fk_puestos_departamento FOREIGN KEY (departamento_id) REFERENCES departamentos (id),
    CONSTRAINT fk_puestos_tipo_usuario FOREIGN KEY (tipo_usuario_id) REFERENCES tipos_usuario (id),
    INDEX idx_puestos_departamento (departamento_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO puestos (nombre, departamento_id, tipo_usuario_id, activo, cargo_origen)
SELECT LEFT(CASE WHEN x.roles > 1 THEN CONCAT(c.cargo, ' (', t.nombre, ')') ELSE c.cargo END, 150),
       c.departamento_id, c.tipo_usuario_id, TRUE, c.cargo
FROM (SELECT DISTINCT e.departamento_id, TRIM(e.cargo) AS cargo, u.tipo_usuario_id
      FROM empleados e JOIN usuarios u ON u.empleado_id = e.id
      WHERE e.cargo IS NOT NULL AND TRIM(e.cargo) <> '') c
JOIN tipos_usuario t ON t.id = c.tipo_usuario_id
JOIN (SELECT e.departamento_id, TRIM(e.cargo) AS cargo, COUNT(DISTINCT u.tipo_usuario_id) AS roles
      FROM empleados e JOIN usuarios u ON u.empleado_id = e.id
      WHERE e.cargo IS NOT NULL AND TRIM(e.cargo) <> ''
      GROUP BY e.departamento_id, TRIM(e.cargo)) x
  ON x.departamento_id <=> c.departamento_id AND x.cargo = c.cargo
WHERE t.es_sistema = FALSE;

ALTER TABLE empleados
    ADD COLUMN puesto_id INT NULL AFTER departamento_id,
    ADD CONSTRAINT fk_empleados_puesto FOREIGN KEY (puesto_id) REFERENCES puestos (id);

UPDATE empleados e
JOIN usuarios u ON u.empleado_id = e.id
JOIN puestos p ON p.departamento_id <=> e.departamento_id
              AND p.tipo_usuario_id = u.tipo_usuario_id
              AND p.cargo_origen = TRIM(e.cargo)
SET e.puesto_id = p.id, e.cargo = p.nombre;

ALTER TABLE puestos DROP COLUMN cargo_origen;
ALTER TABLE empleados DROP COLUMN nivel;
