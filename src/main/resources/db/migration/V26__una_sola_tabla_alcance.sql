-- Una sola tabla de responsables: "¿Quién está a cargo de quién?" (reglas_aprobacion).
-- Se aprueba la línea directa y se gestiona la cadena completa, así que las filas GESTIONA
-- de reglas_alcance sobran. Las filas VE se conservan para los horarios.
DELETE FROM reglas_alcance WHERE permiso = 'GESTIONA';

-- El Gestor (Almacén y apertura de tiendas) es par del Jefe.
UPDATE tipos_usuario SET nivel_jerarquia = 80 WHERE codigo = 'gestor';
