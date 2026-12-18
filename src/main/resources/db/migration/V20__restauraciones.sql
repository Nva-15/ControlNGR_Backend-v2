-- ============================================================
-- Control NGR - Restauración de respaldos desde el panel admin
-- Historial de restauraciones. Igual que "respaldos", se refiere a este servidor: se conserva al
-- restaurar y los respaldos lo guardan sin datos.
-- respaldos.tipo admite además SEGURIDAD (automático antes de restaurar) y SUBIDO (ZIP subido).
-- ============================================================
CREATE TABLE restauraciones (
    id                  BIGINT       AUTO_INCREMENT PRIMARY KEY,
    archivo             VARCHAR(120) NOT NULL COMMENT 'Respaldo restaurado',
    respaldo_seguridad  VARCHAR(120) NULL COMMENT 'Respaldo creado justo antes, para volver atrás',
    incluyo_archivos    BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'Se reemplazaron fotos y evidencias',
    estado              VARCHAR(12)  NOT NULL COMMENT 'COMPLETADO o FALLIDO',
    mensaje             VARCHAR(500) NULL,
    usuario             VARCHAR(100) NOT NULL,
    iniciado_en         DATETIME     NOT NULL,
    finalizado_en       DATETIME     NOT NULL,
    INDEX idx_restauraciones_iniciado (iniciado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE respaldos MODIFY tipo VARCHAR(12) NOT NULL COMMENT 'MANUAL, PROGRAMADO, SEGURIDAD o SUBIDO';
