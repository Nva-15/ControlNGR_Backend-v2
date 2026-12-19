# Roles configurables con tipo de acceso — Diseño

Fecha: 2026-12-19 · Estado: propuesto · Sigue a: `2026-12-19-alcance-responsabilidad-design.md`

## 1. Intención

El administrador quiere manejar los roles desde el Panel maestro, sin tocar código:
crear un rol nuevo, darle su **nivel** (seguridad), decir **qué puede hacer en el sistema**
y **a qué roles gestiona** (aprueba sus solicitudes y arma su horario).

Hoy la tabla "¿Quién está a cargo de quién?" ya define a quién gestiona cada rol, pero lo que
cada rol puede hacer (pantallas, menús, APIs) está fijo en el código por el nombre del rol.
Por eso un rol nuevo creado en la base de datos no funciona: no entra a ninguna pantalla de
gestión aunque tenga gente a cargo.

Ejemplo que debe funcionar al final: el admin crea "Coordinador", nivel 70, tipo de acceso
**Supervisión**; en la tabla agrega "Técnico de Soporte → Coordinador (A cargo)"; crea un puesto
"Coordinador de soporte"; asigna a una persona. Esa persona entra, ve Empleados, Horarios y
Reportes de los técnicos, aprueba sus solicitudes y publica su horario. No ve el Panel maestro.

## 2. Decisiones ya tomadas por el usuario

- **Todo se define por rol.** No hay alcance por departamento: todos los supervisores gestionan
  a todos los técnicos, HD, NOC y BO.
- El **Responsable** del departamento es **solo informativo** (no da permisos). No cambia.
- Ejemplo de configuración deseada: Supervisor gestiona a HD, Técnico, NOC y BO; Gestor gestiona a
  Asistentes de Almacén; Gerente gestiona a todos.

## 3. Objetivos, no objetivos y anti-objetivos

**Objetivos**
- Botón **Nuevo rol** en Panel maestro → Roles y aprobaciones.
- Cada rol tiene un **Tipo de acceso** editable, que reemplaza las listas fijas del código.
- Lo que un rol puede hacer sale de: tipo de acceso + nivel + tabla "a cargo / solo ve" +
  casillas que ya existen (registra solicitudes, marca asistencia, con horario, activo).

**No objetivos**
- Alcance por departamento (descartado por el usuario).
- Una matriz de permisos pantalla por pantalla.
- Editar o crear el rol **admin** (sigue fijo y aparte).
- Cambiar el código (identificador) de un rol ya creado.

**Anti-objetivos (sería un fracaso aunque "funcione")**
- Que tras la migración **alguien gane o pierda un acceso**: los 10 roles actuales deben poder
  hacer exactamente lo mismo que hoy.
- Que un cambio en el panel deje a alguien con gente a cargo pero sin pantallas para gestionarla,
  o con pantallas de gestión sin nadie a cargo, sin aviso.

## 4. Enfoques considerados

| Enfoque | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Tipo de acceso explícito** (elegido) | Cada rol elige 1 de 4 plantillas: Gerencia, Jefatura, Supervisión, Personal | Claro, se ve en la tabla, mapea 1 a 1 con los grupos que hoy están en el código | Un campo más que configurar |
| B. Derivarlo de la tabla "a cargo" | Si gestiona a alguien → gestión; si gestiona a todos → gerencia | Sin campo nuevo | No distingue Jefatura (accesos) de Supervisión; quitar una fila de la tabla le quita pantallas a alguien sin que se note |
| C. Permisos por pantalla | Matriz de casillas por rol y pantalla | Máxima flexibilidad | Grande, fácil de configurar mal, va contra "claro y definido" |

El usuario eligió A ("Escribir el diseño" sobre la propuesta con tipo de acceso).

## 5. Tipos de acceso

Son acumulativos: cada tipo incluye todo lo del anterior.

| Tipo | Equivale hoy a | Qué agrega | Roles actuales |
|---|---|---|---|
| **Personal** | todo rol que no es admin | Inicio, perfil, sus saldos, solicitudes, eventos (ver y responder), marcar asistencia, su horario y el que "Solo ve" | Técnico, HD, NOC, BO, Asistente |
| **Supervisión** | `esGestion` | Puede tener gente a cargo. Empleados (su línea, registrar en puestos de su línea, ver rostro), Horarios (editar y publicar su área), Reportes de asistencia y alertas, crear/editar eventos y ver resultados, editar herramientas | Supervisor |
| **Jefatura** | `esJefatura` | Administra accesos (usuario, contraseña y rol) de su línea; empieza sin filtro de departamento en Empleados y Horarios | Jefe, Gestor |
| **Gerencia** | `esGerencia` | Ve a toda la empresa sin filtro de alcance; cambia el estado de la semana y la elimina; ve solicitudes y saldos de todos | Director, Gerente |

Nota: hoy Director y Gerente también son Jefatura y Supervisión (las listas del código los
incluyen), y Gestor es Jefatura. La migración respeta eso exactamente.

## 6. Modelo de datos

- `tipos_usuario.tipo_acceso` VARCHAR(20) NOT NULL, valores `GERENCIA | JEFATURA | SUPERVISION | PERSONAL`.
  El rol admin (`es_sistema = 1`) guarda `PERSONAL` y nunca se consulta: se reconoce por `es_sistema`.
- Migración **V28**: director, gerente → GERENCIA; jefe, gestor → JEFATURA; supervisor → SUPERVISION;
  el resto → PERSONAL. Cualquier otro código que exista en producción → PERSONAL, y se lista en el
  log de arranque para revisión.
- Sin otros cambios de tablas: nivel, casillas, puestos y reglas ya existen.

## 7. Backend

**Un solo lugar que responde "¿qué tipo de acceso tiene este rol?"**
- Las funciones `Roles.esGestion / esJefatura / esGerencia` y la lista `Roles.PERSONAL` dejan de
  leer listas fijas y consultan los tipos de acceso cargados desde `tipos_usuario`
  (Supervisión o más / Jefatura o más / Gerencia; Personal = todo rol no sistema y activo).
- La carga se refresca cuando el admin crea o edita un rol. Las ~19 llamadas existentes no cambian
  de firma.
- Los nombres fijos (`Roles.SUPERVISOR`, etc.) solo quedan donde se usa el **código** a propósito
  (por ejemplo, el rol por defecto al crear un usuario).

**Seguridad de las APIs**
- Al autenticar cada petición, el usuario recibe, además de `ROLE_<CODIGO>`, la autoridad de su tipo
  y de los tipos inferiores (`ACCESO_PERSONAL`, `ACCESO_SUPERVISION`, …). El admin conserva `ROLE_ADMIN`.
- Las reglas de `WebSecurityConfig` pasan de listas de roles (`AUTH_GESTION`, `AUTH_PERSONAL`) a
  esas autoridades. Mismo resultado para los roles actuales.
- Como el usuario se lee de la base en cada petición, un cambio de tipo de acceso rige en la
  siguiente petición del backend.

**Validaciones nuevas**
- Solo un rol de Supervisión o más puede estar del lado "Con" en una fila **A cargo** (ya existe la
  validación; ahora usa el tipo de acceso).
- No se puede bajar un rol a **Personal** si tiene gente a cargo en la tabla: mensaje
  "Primero quite a quién gestiona <rol>".
- Nombre y código únicos. El código se genera del nombre (minúsculas, sin tildes ni espacios,
  máx. 20) y no se edita después.
- Eliminar un rol: solo si nadie lo tiene asignado y no tiene puestos; se borran también sus filas
  de la tabla "a cargo / solo ve" y sus excepciones.

**Respuesta de inicio de sesión**
- El login y los datos del usuario actual agregan `tipoAcceso` y `rolNombre` (este último ya existe).

## 8. Frontend

**Sesión y menús**
- `isGestion / isJefatura / isGerencia` del servicio de autenticación usan `tipoAcceso` en lugar de
  listas de códigos. Sesiones guardadas de antes sin `tipoAcceso`: se recarga el usuario actual al
  abrir la app; si no se puede, se usa el mapeo de la migración como respaldo.
- Nombres de rol: se usa `rolNombre` del servidor; la tabla fija `ROL_LABELS` queda solo de respaldo.

**Otras listas fijas que pasan a usar el tipo de acceso**
- Departamentos: quién puede ser Responsable → Supervisión o más.
- Roles y aprobaciones: quién puede tener excepciones "a cargo" → Supervisión o más.
- Insignia de color del rol → por tipo (Gerencia vino, Jefatura vino, Supervisión oro, Personal azul).
- Organigrama: los niveles (Dirección, Gerencia, Jefatura, Supervisión) se arman por tipo de acceso
  y, dentro de Gerencia, por nivel (el de mayor nivel arriba). Con los roles actuales debe verse igual que hoy.

**Panel maestro → Roles y aprobaciones**
```
Roles                                                      [+ Nuevo rol]
ROL           EMPLEADOS  NIVEL  TIPO DE ACCESO   REGISTRA  MARCA  CON HORARIO  ACTIVO
Director          2       100   [Gerencia   ▾]     ☐        ☑       ☐          ☑
Supervisor        6        60   [Supervisión▾]     ☑        ☑       ☑          ☑
Coordinador       0        70   [Supervisión▾]     ☑        ☑       ☑          ☑   🗑
Técnico           2        10   [Personal   ▾]     ☑        ☑       ☑          ☑
```
- **Nuevo rol** abre un formulario: nombre, nivel, tipo de acceso y las tres casillas. Ayuda:
  "Después agregue a quién gestiona en la tabla de abajo y cree un puesto para asignar personas."
- Cambiar el tipo de acceso pide confirmación con lo que cambia
  ("Los 6 Supervisores podrán administrar accesos de su línea").
- Ayuda bajo la tabla con el cuadro de la sección 5 en una línea por tipo.

## 9. Pruebas que deben existir

- **Equivalencia**: para cada uno de los 10 roles actuales, tras V28, `esGestion / esJefatura /
  esGerencia` y la lista de personal dan lo mismo que las listas fijas de hoy.
- **APIs**: con un usuario de cada rol actual, las respuestas 200/403 de las pantallas principales
  (empleados, horarios, reportes, eventos, saldos, panel) son iguales antes y después.
- **Rol nuevo (e2e)**: crear "Coordinador" (Supervisión, nivel 70) → regla Técnico → Coordinador →
  puesto → empleado; el coordinador ve y publica a los técnicos, aprueba sus solicitudes y recibe 403
  en el panel maestro y con asistentes.
- **Validaciones**: bajar a Personal con gente a cargo → 400; eliminar rol con personas → 400;
  nombre duplicado → 400.
- **Interfaz**: botón Nuevo rol, columna Tipo de acceso, menús del coordinador, organigrama igual
  para los roles actuales; sin errores JS.

## 10. Riesgos

- Es un cambio transversal (seguridad de todas las pantallas). Se mitiga con la prueba de
  equivalencia antes de habilitar "Nuevo rol" en la interfaz.
- Pestañas abiertas antes de un cambio de tipo muestran menús viejos hasta recargar; el backend ya
  aplica el permiso nuevo, así que no hay acceso indebido.

## 11. Queda a criterio de quien implemente

- Cómo se guarda y refresca en memoria el tipo de acceso de cada rol.
- El nombre exacto de las autoridades y cómo se arman las reglas de `WebSecurityConfig`.
- El orden de las tareas, siempre que la equivalencia se verifique antes de la interfaz de creación.
