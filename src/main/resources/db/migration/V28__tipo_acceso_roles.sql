-- Tipo de acceso por rol: reemplaza las listas fijas de roles del código.
-- Equivalencia exacta con las listas de antes: nadie gana ni pierde accesos.
ALTER TABLE tipos_usuario ADD COLUMN tipo_acceso VARCHAR(20) NOT NULL DEFAULT 'PERSONAL';
UPDATE tipos_usuario SET tipo_acceso = 'GERENCIA' WHERE codigo IN ('director', 'gerente');
UPDATE tipos_usuario SET tipo_acceso = 'JEFATURA' WHERE codigo IN ('jefe', 'gestor');
UPDATE tipos_usuario SET tipo_acceso = 'SUPERVISION' WHERE codigo = 'supervisor';
