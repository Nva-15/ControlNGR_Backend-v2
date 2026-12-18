-- Cómo aparece cada departamento en el organigrama: fila, orden, color e ícono.
ALTER TABLE departamentos
    ADD COLUMN organigrama_fila   VARCHAR(10) NOT NULL DEFAULT 'SECUNDARIA' COMMENT 'PRINCIPAL o SECUNDARIA',
    ADD COLUMN organigrama_orden  INT         NOT NULL DEFAULT 0,
    ADD COLUMN organigrama_color  VARCHAR(7)  NULL COMMENT '#rrggbb; vacío = color automático',
    ADD COLUMN organigrama_icono  VARCHAR(40) NULL COMMENT 'Ícono de Bootstrap Icons; vacío = edificio';

-- Se conserva el aspecto que ya tenía el organigrama
UPDATE departamentos SET organigrama_fila = 'PRINCIPAL', organigrama_orden = 1, organigrama_color = '#9b1437', organigrama_icono = 'bi-tools'
 WHERE LOWER(TRIM(nombre)) = 'soporte tecnico';
UPDATE departamentos SET organigrama_fila = 'PRINCIPAL', organigrama_orden = 2, organigrama_color = '#2563eb', organigrama_icono = 'bi-headset'
 WHERE LOWER(TRIM(nombre)) = 'hd';
UPDATE departamentos SET organigrama_fila = 'PRINCIPAL', organigrama_orden = 3, organigrama_color = '#0f766e', organigrama_icono = 'bi-broadcast'
 WHERE LOWER(TRIM(nombre)) = 'noc';
UPDATE departamentos SET organigrama_orden = 4, organigrama_color = '#b45309', organigrama_icono = 'bi-folder2-open'
 WHERE LOWER(TRIM(nombre)) = 'back office';
UPDATE departamentos SET organigrama_orden = 5, organigrama_color = '#7e22ce', organigrama_icono = 'bi-box-seam'
 WHERE LOWER(TRIM(nombre)) = 'tiendas y almacen de sistemas';
-- El resto va después, por nombre
UPDATE departamentos d
  JOIN (SELECT id, ROW_NUMBER() OVER (ORDER BY nombre) AS n FROM departamentos WHERE organigrama_orden = 0) x ON x.id = d.id
   SET d.organigrama_orden = 5 + x.n;
