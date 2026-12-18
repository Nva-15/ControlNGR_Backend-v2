-- ============================================================
-- Control NGR - Reserva de compensaciones, plazo de respuesta y avisos al colaborador
-- * Al crear el horario (borrador) las compensaciones en espera que cumplen las reglas quedan
--   RESERVADAS (siguen pendientes, ocupan cupo y bloquean el día); se aprueban al publicar.
-- * Cada equipo define cuántas horas antes de la fecha pedida debe estar decidida la solicitud
--   (plazo de respuesta) y cuándo se recuerda al supervisor (recordatorio, 0 = sin recordatorio).
-- * Avisos dentro del sistema para el colaborador (reserva, aprobación, rechazo).
-- Solo agrega columnas y tablas: no modifica ni borra datos existentes.
-- ============================================================
ALTER TABLE aprobacion_automatica
    ADD COLUMN plazo_respuesta_horas INT NOT NULL DEFAULT 24
        COMMENT 'Horas antes de la fecha pedida en que la solicitud debe estar decidida' AFTER antelacion_horas,
    ADD COLUMN recordatorio_horas    INT NOT NULL DEFAULT 48
        COMMENT 'Horas antes de la fecha pedida en que se recuerda al supervisor (0 = sin recordatorio)' AFTER plazo_respuesta_horas;

-- Equipos ya configurados: valores que respetan Antelación >= Recordatorio > Plazo
UPDATE aprobacion_automatica
   SET plazo_respuesta_horas = LEAST(24, FLOOR(antelacion_horas / 2)),
       recordatorio_horas    = LEAST(48, antelacion_horas);

ALTER TABLE solicitudes
    ADD COLUMN reservada            BOOLEAN NOT NULL DEFAULT FALSE
        COMMENT 'Compensación reservada en un horario en borrador: se aprueba al publicarlo' AFTER aprobacion_automatica,
    ADD COLUMN recordatorio_enviado BOOLEAN NOT NULL DEFAULT FALSE
        COMMENT 'Ya se recordó al supervisor que está sin decidir' AFTER reservada;

CREATE TABLE avisos_empleado (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    empleado_id   INT          NOT NULL,
    solicitud_id  INT          NULL,
    titulo        VARCHAR(150) NOT NULL,
    mensaje       VARCHAR(600) NOT NULL,
    creado_en     DATETIME     NOT NULL,
    leido_en      DATETIME     NULL,
    CONSTRAINT fk_aviso_empleado  FOREIGN KEY (empleado_id) REFERENCES empleados (id) ON DELETE CASCADE,
    CONSTRAINT fk_aviso_solicitud FOREIGN KEY (solicitud_id) REFERENCES solicitudes (id) ON DELETE SET NULL,
    INDEX idx_aviso_empleado (empleado_id, leido_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
