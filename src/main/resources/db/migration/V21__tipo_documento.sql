-- ============================================================
-- Control NGR - Tipo de documento del empleado
-- DNI: 8 dígitos. CE (carné de extranjería): de 8 a 11 dígitos según el año de emisión.
-- Hasta ahora solo se guardaba el número y el tipo se deducía por la longitud (más de 8 = CE);
-- los registros existentes se clasifican con esa misma regla.
-- ============================================================
ALTER TABLE empleados
    ADD COLUMN tipo_documento VARCHAR(3) NOT NULL DEFAULT 'DNI' COMMENT 'DNI o CE' AFTER id;

UPDATE empleados SET tipo_documento = 'CE' WHERE CHAR_LENGTH(dni) > 8;
