-- Alcance de responsabilidad: quién gestiona (crea, edita, administra) y quién ve a quién.
-- Reemplaza las reglas fijas del código (Roles.puedeAdministrar y el alcance de reportes).
-- Los valores iniciales reproducen exactamente el comportamiento anterior.

CREATE TABLE reglas_alcance (
    id                          INT AUTO_INCREMENT PRIMARY KEY,
    tipo_usuario_responsable_id INT         NOT NULL,
    tipo_usuario_a_cargo_id     INT         NOT NULL,
    permiso                     VARCHAR(10) NOT NULL COMMENT 'GESTIONA, VE',
    activo                      TINYINT(1)  NOT NULL DEFAULT 1,
    created_at                  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_regla_alcance UNIQUE (tipo_usuario_responsable_id, tipo_usuario_a_cargo_id, permiso),
    CONSTRAINT fk_alcance_responsable FOREIGN KEY (tipo_usuario_responsable_id) REFERENCES tipos_usuario (id),
    CONSTRAINT fk_alcance_a_cargo     FOREIGN KEY (tipo_usuario_a_cargo_id)     REFERENCES tipos_usuario (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE alcance_empleado (
    id                    INT AUTO_INCREMENT PRIMARY KEY,
    empleado_id           INT         NOT NULL,
    tipo_usuario_id       INT         NOT NULL,
    permiso               VARCHAR(10) NOT NULL COMMENT 'GESTIONA, VE',
    efecto                VARCHAR(10) NOT NULL COMMENT 'AGREGA, QUITA',
    creado_por_usuario_id INT         NULL,
    created_at            DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_alcance_empleado UNIQUE (empleado_id, tipo_usuario_id, permiso),
    CONSTRAINT fk_alcance_emp_empleado FOREIGN KEY (empleado_id) REFERENCES empleados (id) ON DELETE CASCADE,
    CONSTRAINT fk_alcance_emp_rol      FOREIGN KEY (tipo_usuario_id) REFERENCES tipos_usuario (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO reglas_alcance (tipo_usuario_responsable_id, tipo_usuario_a_cargo_id, permiso)
SELECT r.id, c.id, x.permiso
FROM (
    SELECT 'director' AS resp, 'gerente' AS cargo, 'GESTIONA' AS permiso
    UNION ALL SELECT 'director', 'jefe', 'GESTIONA'
    UNION ALL SELECT 'director', 'supervisor', 'GESTIONA'
    UNION ALL SELECT 'director', 'gestor', 'GESTIONA'
    UNION ALL SELECT 'director', 'tecnico', 'GESTIONA'
    UNION ALL SELECT 'director', 'hd', 'GESTIONA'
    UNION ALL SELECT 'director', 'noc', 'GESTIONA'
    UNION ALL SELECT 'director', 'bo', 'GESTIONA'
    UNION ALL SELECT 'director', 'asistente', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'jefe', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'supervisor', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'gestor', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'tecnico', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'hd', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'noc', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'bo', 'GESTIONA'
    UNION ALL SELECT 'gerente', 'asistente', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'supervisor', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'gestor', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'tecnico', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'hd', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'noc', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'bo', 'GESTIONA'
    UNION ALL SELECT 'jefe', 'asistente', 'GESTIONA'
    UNION ALL SELECT 'supervisor', 'tecnico', 'GESTIONA'
    UNION ALL SELECT 'supervisor', 'hd', 'GESTIONA'
    UNION ALL SELECT 'supervisor', 'noc', 'GESTIONA'
    UNION ALL SELECT 'supervisor', 'bo', 'GESTIONA'
    UNION ALL SELECT 'gestor', 'asistente', 'GESTIONA'
    UNION ALL SELECT 'tecnico', 'tecnico', 'VE'
    UNION ALL SELECT 'tecnico', 'noc', 'VE'
    UNION ALL SELECT 'tecnico', 'hd', 'VE'
    UNION ALL SELECT 'noc', 'noc', 'VE'
    UNION ALL SELECT 'noc', 'tecnico', 'VE'
    UNION ALL SELECT 'noc', 'hd', 'VE'
    UNION ALL SELECT 'hd', 'hd', 'VE'
    UNION ALL SELECT 'hd', 'noc', 'VE'
    UNION ALL SELECT 'hd', 'tecnico', 'VE'
    UNION ALL SELECT 'asistente', 'asistente', 'VE'
    UNION ALL SELECT 'bo', 'bo', 'VE'
) x
JOIN tipos_usuario r ON LOWER(r.codigo) = x.resp
JOIN tipos_usuario c ON LOWER(c.codigo) = x.cargo;
