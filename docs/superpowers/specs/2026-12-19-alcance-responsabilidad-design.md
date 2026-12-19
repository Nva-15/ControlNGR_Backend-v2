# Diseño: alcance de responsabilidad ("¿quién tiene a cargo a quién?")

Fecha: 2026-12-19
Estado: **borrador para aprobación** (no hay código todavía)
Cubre: decisión A (alcance), suplencias, saldos con confirmación, y las decisiones B y C del informe de QA.

---

## 1. Problema

Hoy la regla de "a cargo" está escrita en el código y repartida en tres lugares, cada uno con su propia lógica:

| Lugar | Cómo decide hoy |
|---|---|
| Dashboard y ficha de asistencia (`ReporteAsistenciaService.rolesVisibles`) | Fijo: gerencia ve a todos, supervisor ve a los operativos, gestor ve a los asistentes |
| Edición de empleados (`Roles.puedeAdministrar`) | Fijo, por jerarquía de roles |
| "Mis personas a cargo" en solicitudes (`SolicitudService.rolesACargo`) | Sale de la tabla `reglas_aprobacion` |

Además, el horario semanal es **uno solo para toda la empresa**: cualquier usuario de gestión lo crea, lo edita y lo publica completo.

Consecuencias:
- Si un supervisor asume otra área, hay que cambiar el código.
- Cualquier supervisor puede editar y publicar el horario de áreas que no le corresponden.

## 2. Objetivo

1. Definir en el **Panel maestro → Roles y aprobaciones**, por **rol**, a quiénes gestiona y a quiénes ve cada uno.
2. Permitir **excepciones por persona**, que solo configura el administrador.
3. Que cada responsable **cree, edite y publique** el horario de su gente, y que cada uno **vea** el horario de las áreas con las que trabaja.
4. **Suplencias:** que alguien asuma temporalmente lo que le corresponde a otro (por ejemplo, el jefe de vacaciones).
5. **Saldos:** el supervisor ve el saldo de su gente y propone ajustes que el jefe confirma.
6. Instalarlo **sin cambiar nada** el día del despliegue: los valores iniciales reproducen el comportamiento actual.

Fuera de alcance: alcance por departamento (opción 2) y la combinación rol + departamento (opción 3).

---

## 3. Conceptos

### 3.1 Los tres permisos de horario

| Permiso | Qué permite | Quién lo tiene |
|---|---|---|
| **Mi horario** | Ver el propio horario publicado | Todos (como hoy) |
| **Gestiona** | Crear, editar, ver en borrador y **publicar** el horario de otros. También define el alcance de asistencia y de empleados | Rol responsable → roles a cargo |
| **Ve** | Solo **mirar** el horario **publicado** de otros roles: solo turnos, sin saldos, asistencia ni datos personales | Rol → roles que trabajan a la par |

### 3.2 Aprobación de solicitudes

No cambia: sigue en la tabla actual **"¿Quién aprueba a quién?"** (`reglas_aprobacion`). Gestionar horarios y aprobar solicitudes son permisos distintos y cada uno tiene su propia tabla.

### 3.3 Regla de oro

> Nadie gestiona ni aprueba lo suyo, salvo que el administrador lo habilite expresamente (sección 5.2). Las solicitudes propias **nunca** se las aprueba uno mismo.

---

## 4. Configuración por rol (Panel maestro → Roles y aprobaciones)

Se agregan dos secciones al lado de "¿Quién aprueba a quién?" y con el mismo estilo: se elige un rol y se marcan los roles.

### 4.1 Valores iniciales: "Gestiona"

Reproducen lo que hace el sistema hoy:

| Rol | Gestiona |
|---|---|
| Director | Gerente, Jefe, Supervisor, Gestor, Técnico, HD, NOC, Back Office, Asistente |
| Gerente | Jefe, Supervisor, Gestor, Técnico, HD, NOC, Back Office, Asistente |
| Jefe | Supervisor, Gestor, Técnico, HD, NOC, Back Office, Asistente |
| Supervisor | Técnico de Soporte, NOC, Help Desk, Back Office |
| Gestor | Asistente de Almacén |

> Ajuste tras revisar el código: hoy la gerencia administra a **todos los rangos inferiores** (`Roles.puedeAdministrar`), por eso el Jefe arranca gestionando a todos los de abajo y no solo a los supervisores. Se recorta luego desde el panel.
>
> Límite fijo de seguridad: nadie gestiona al admin, a su propio rol (salvo la casilla 5.2, que llega con los horarios) ni a un rango de gerencia igual o superior al suyo, aunque se configure.
>
> En los reportes de asistencia, Director, Gerente y Jefe siguen viendo a todos (como hoy).

> Nota: hoy `OPERATIVOS` incluye a Back Office, por eso aparece en la lista del supervisor. Se puede quitar desde el panel.

### 4.2 Valores iniciales: "Ve"

| Rol | Ve (solo lectura, publicado) |
|---|---|
| Técnico de Soporte | Técnico de Soporte, NOC, Help Desk |
| NOC | NOC, Técnico de Soporte, Help Desk |
| Help Desk | Help Desk, NOC, Técnico de Soporte |
| Asistente de Almacén | Asistente de Almacén |
| Back Office | Back Office |

Help Desk tiene hoy 0 personas y su departamento está inactivo. La regla queda lista para cuando se reactive.

### 4.3 Cadena

Quien gestiona un rol **ve** (en solo lectura) a todo lo que ese rol gestiona. Así, el Jefe gestiona a los Supervisores y ve a Técnico, NOC y HD sin poder editarles el horario. Esto evita tener que repetir filas.

### 4.4 Tablas nuevas (migración V25)

```
reglas_alcance
  id, tipo_usuario_responsable_id, tipo_usuario_a_cargo_id,
  permiso  ENUM('GESTIONA','VE'),
  activo, created_at
  UNIQUE (responsable, a_cargo, permiso)
```

La migración inserta los valores de 4.1 y 4.2.

---

## 5. Excepciones por persona (solo el administrador)

En el Panel maestro → Roles y aprobaciones se agrega la sección **"Excepciones por persona"** (solo admin). Ahí se elige el empleado y el rol que se le agrega o quita.

### 5.1 Agregar o quitar roles

Para una persona concreta se pueden **agregar** o **quitar** roles de su lista "Gestiona" o "Ve". Por ejemplo, un supervisor que no lleva NOC.

```
alcance_empleado
  id, empleado_id, tipo_usuario_id,
  permiso ENUM('GESTIONA','VE'),
  efecto  ENUM('AGREGA','QUITA'),
  creado_por_usuario_id, created_at
```

Alcance efectivo = (reglas del rol) + (agregados) − (quitados).

### 5.2 "Puede gestionar el horario de su propio rol"

Es una casilla en la ficha y **solo la activa el administrador**. Caso real: un supervisor que arma el horario de los demás supervisores y el suyo.

Con la casilla activa:
- Gestiona el horario de todas las personas de su mismo rol, **incluido el suyo**.
- **Registro:** cada cambio o publicación en esas filas guarda quién lo hizo y cuándo.
- **Aviso:** cuando publica horarios de su rol, al Jefe (o a quien gestione ese rol) le llega una notificación.
- El Jefe **no pierde el control**: puede seguir editándolos.
- La casilla **no** da permiso para aprobar solicitudes (eso es la suplencia, sección 6).

Se guarda como un campo `gestiona_propio_rol TINYINT(1) DEFAULT 0` en `empleados`.

---

## 6. Suplencias (cuando el jefe se ausenta)

**Pregunta del usuario:** ¿quien arma el horario de los supervisores podría también aprobar solicitudes cuando el jefe esté de vacaciones?

**Propuesta:** sí, pero como una **suplencia con fechas** y no atada a la casilla de horario. Motivos:
- La casilla de horario es permanente. Aprobar solicitudes en lugar del jefe solo debe pasar mientras el jefe no está.
- Así cualquier persona puede ser suplente, no solo el supervisor de la casilla.

Cómo funciona (**el propio titular delega**, sin pasar por el administrador):
- Desde su perfil, el titular (por ejemplo, el Jefe) entra a **"Delegar mis funciones"** y elige *a quién*, *desde*, *hasta* y *motivo*.
- **A quién puede delegar:** solo a una persona que él gestiona (en el ejemplo, uno de sus supervisores). Así nadie le pasa su rol a alguien de otra área.
- **Duración máxima:** 30 días por delegación. Es un parámetro del sistema que el administrador puede cambiar. Si la ausencia es más larga, se registra otra delegación.
- **Una sola delegación vigente** por titular.
- **El titular puede cancelarla** en cualquier momento, por ejemplo si vuelve antes.
- **El suplente no puede volver a delegar.**
- **El administrador** ve todas las delegaciones y puede crearlas o cancelarlas. Esto sirve si el Jefe se ausenta de improviso y no alcanzó a delegar.
- **Avisos:** al registrarse se avisa al suplente, al superior del titular (el Gerente) y al administrador. Al empezar, también se avisa a la gente del área.
- Entre esas fechas el suplente **suma** los permisos del titular: aprobar, gestionar y ver. No pierde los suyos y el titular tampoco pierde los suyos.
- Cuando la fecha "hasta" se cumple, se acaba sola.
- **Límites:**
  - El suplente **no aprueba sus propias solicitudes**. Esas pasan al siguiente nivel (el Gerente).
  - No confirma ajustes de saldo propuestos por él mismo.
- Las aprobaciones registran "aprobado por X **en suplencia de** Y".

```
suplencias
  id, titular_empleado_id, suplente_empleado_id,
  desde DATE, hasta DATE, motivo VARCHAR(255),
  creado_por_usuario_id, created_at, activo, cancelado_en, cancelado_por_id
```

Parámetro nuevo: `SUPLENCIA_MAX_DIAS` (por defecto 30).

Integración: `puedeAprobar`, `rolesQueAprueba`, `notificarAprobadores` y el cálculo de alcance agregan "los roles del titular" cuando hay una suplencia vigente hoy.

---

## 7. Horario semanal publicado por partes

### 7.1 Modelo

Se mantiene **una sola semana** (`horarios_semanales`) para no romper "la semana vigente", que usan la asistencia, las solicitudes y los reportes.

- Se agregan a `horarios_semanales_detalle`: `publicado TINYINT(1)`, `publicado_por_id`, `publicado_en`, `modificado_por_id`, `modificado_en`.
- **Crear la semana:** cualquier responsable puede crear el contenedor de la semana si no existe. Si ya existe, entra a la misma.
- **Editar:** cada uno edita solo las filas de las personas que gestiona (alcance efectivo, suplencia o casilla 5.2).
- **Publicar:** "Publicar mi área" publica solo las filas que gestiona. Las validaciones actuales (descansos y horas completas) se aplican **solo a esas filas**.
- **Despublicar o eliminar:** solo sobre las filas propias. Eliminar la semana completa queda para gerencia y admin, y solo si no hay filas publicadas por otros.

### 7.2 Qué ve cada uno

| Usuario | Ve |
|---|---|
| Empleado | Su fila, si está publicada |
| Con permiso "Ve" | Filas **publicadas** de los roles que ve |
| Con permiso "Gestiona" | Filas de su gente en borrador y publicadas |
| Gerencia y admin | Todo |

### 7.3 Asistencia y solicitudes

Solo cuentan las **filas publicadas**. Si una persona no tiene fila publicada, se usa su horario base, igual que hoy cuando no hay semana publicada.

> **Riesgo a revisar en el plan:** hoy el estado de la semana (borrador/activo) decide si la semana "cuenta". Al pasar a publicación por fila hay que ajustar todos los lugares que consultan la semana vigente (asistencia, `diasDeDescanso`, solicitudes, reportes, alertas). Se hará un inventario y una prueba de cada uno.

### 7.4 Migración de datos

- Semanas en estado `activo` o `historico`: todas sus filas quedan como `publicado = 1`.
- Semanas en `borrador`: sus filas quedan como `publicado = 0`.
- El estado de la semana se mantiene para compatibilidad. "Activa" pasa a significar "tiene al menos una fila publicada".

---

## 8. Saldos: el supervisor propone y el jefe confirma

- El supervisor ve el saldo de vacaciones y compensación de **las personas que gestiona**.
- Puede **proponer un ajuste**: días (±0.5), tipo de saldo y **motivo obligatorio**.
- La propuesta queda **pendiente**. La confirma o rechaza **el Jefe** o, si no hay un jefe activo, el Gerente. Un suplente vigente también puede confirmar.
- Al confirmar se genera el movimiento (`AJUSTE`, origen nuevo `PROPUESTA_APROBADA`) y se notifica al empleado.
- No se puede proponer un ajuste sobre uno mismo, ni confirmar una propuesta propia.
- La **carga inicial** sigue siendo solo del administrador.

```
propuestas_ajuste_saldo
  id, empleado_id, tipo_saldo, dias DECIMAL(6,1), motivo,
  estado ENUM('PENDIENTE','CONFIRMADA','RECHAZADA'),
  propuesto_por_id, resuelto_por_id, resuelto_en, comentario_resolucion,
  movimiento_saldo_id, created_at
```

---

## 9. Decisiones B y C del informe de QA (por confirmar)

- **B: revertir una solicitud aprobada o rechazada.** Solo se permite mientras la solicitud **no haya empezado** (fecha de inicio ≥ hoy). Además, solo la puede revertir **quien la resolvió**, su superior o gerencia y admin. Hoy cualquier aprobador puede revertir la decisión de otro.
- **C: el admin no entra a Eventos.** Se mantiene así: Eventos es de gestión y el admin es un rol técnico.

---

## 10. Puntos de cambio en el código (resumen)

- Nuevo `AlcanceService`, que concentra la regla: `rolesQueGestiona(empleado)`, `rolesQueVe(empleado)`, `gestiona(editor, objetivo)`, `ve(editor, objetivo)`. Considera reglas por rol, excepciones, la casilla 5.2 y suplencias vigentes.
- Reemplaza a `ReporteAsistenciaService.rolesVisibles` y a `Roles.puedeAdministrar` (backend y su copia en el frontend). `SolicitudService.rolesACargo` **se mantiene**: describe a quién se aprueba y sigue saliendo de `reglas_aprobacion`.
- `SolicitudService.puedeAprobar` y los servicios relacionados suman las suplencias.
- `HorarioSemanalService` y su controlador: edición y publicación por fila, y filtros de lectura.
- Panel maestro: dos secciones nuevas. Ficha de empleado: sección "Responsabilidades" (admin). Perfil: "Delegar mis funciones" (titular). Panel admin: lista de delegaciones.
- Saldos: propuestas y bandeja de confirmación para el Jefe.
- Migración V25 con valores iniciales que reproducen el comportamiento actual.

## 11. Pruebas

- Unitarias de `AlcanceService`: rol, agregados, quitados, cadena, casilla 5.2 y suplencia con fechas (antes, durante y después).
- "Nada cambia al desplegar": con los valores iniciales, el alcance de cada rol es igual al actual (prueba comparativa).
- Horario: un supervisor no puede editar ni publicar filas fuera de su alcance. Publicar valida solo sus filas. Un empleado no ve borradores.
- Suplencia: el suplente aprueba lo del titular pero no lo suyo, y deja de poder hacerlo al terminar la fecha. El titular solo delega a personas que gestiona, sin pasar el máximo de días ni tener dos vigentes. La cancelación corta el permiso de inmediato.
- Saldos: proponer, confirmar y rechazar; no se puede proponer ni confirmar lo propio.
- Pruebas e2e y de interfaz como en las rondas de QA anteriores.

## 12. Orden de entrega sugerido

1. `AlcanceService` y las tablas, con valores iniciales. Reemplazo de las tres reglas fijas, sin cambios visibles.
2. Panel maestro: secciones Gestiona y Ve, y excepciones por persona.
3. Horario publicado por partes.
4. Suplencias.
5. Propuestas de ajuste de saldo.
6. Decisión B.

Cada etapa se despliega por separado, con su respaldo previo de la base de datos.

---

## Anexo (2026-12-19): una sola tabla "¿Quién está a cargo de quién?"

Decidido con el usuario después de desplegar la etapa 1. **Reemplaza la sección 4.1** (la tabla GESTIONA separada) y ajusta el punto 3.2.

1. **Una sola tabla.** `reglas_aprobacion` pasa a llamarse en pantalla **"¿Quién está a cargo de quién?"** y es la única fuente:
   - **Aprueba:** solo la línea directa, como hasta hoy (el Jefe aprueba a los Supervisores).
   - **Gestiona** (editar, administrar, reportes, saldos): la línea directa **y todo lo que cuelga de ella** (cadena).
   - Se eliminan las filas GESTIONA de `reglas_alcance` y la sección "¿Quién gestiona a quién?" del panel. Las filas VE se conservan para la etapa de horarios.
   - Las **excepciones por persona** siguen igual y se aplican después de la cadena.
2. **Organigrama:**
   ```
   Director (100) → Gerente (90) → Jefe (80) → Supervisor (60) → Técnico, HD, NOC, BO (10)
                                 → Gestor (80) → Asistente de Almacén (10)
   ```
   El Gestor sube a **nivel 80**, igual que el Jefe: está a cargo de Almacén y de la apertura de tiendas.
3. **Límite de seguridad por nivel** (`tipos_usuario.nivel_jerarquia`, editable en el panel): nadie gestiona a alguien de **su mismo nivel o superior**, ni al admin. Reemplaza al rango fijo del código.
4. **Jefe y Gestor son pares; cada uno ve solo su línea.** La "gerencia" que ve a toda la empresa queda en **Director y Gerente**.

   | Poder | Antes | Ahora |
   |---|---|---|
   | Ver a todos en reportes y saldos | Director, Gerente, Jefe | Director, Gerente |
   | Ver cualquier solicitud | Director, Gerente, Jefe | Director, Gerente. El resto: su línea |
   | Asignar rol o puesto y registrar empleados | Director, Gerente, Jefe, Supervisor | Quien gestiona ese rol |
   | Usuario y contraseña (accesos) | Director, Gerente, Jefe | Director, Gerente, Jefe y Gestor, solo sobre su línea |
5. **Resultado con los datos actuales:**
   - Director y Gerente gestionan a todos los de abajo.
   - Jefe: Supervisor, Técnico, HD, NOC, BO.
   - Gestor: Asistente.
   - Supervisor: Técnico, HD, NOC, BO.

## Anexo (2026-12-19): ajustes para el horario por partes

- **Reemplaza la tabla 4.2:** Soporte (Técnico), Help Desk, NOC y Back Office trabajan en conjunto. Cada uno ve el horario **publicado** de los cuatro. Asistente de Almacén sigue viendo solo a Asistente.
- Despublicar afecta solo desde hoy: los días pasados quedan publicados.
- Eliminar la semana completa: director, gerente o admin, y solo si no hay nadie publicado.
- Crear o copiar una semana que ya existe abre la existente, con un aviso.
- La casilla "arma el horario de su propio rol" se activa en el Panel maestro (Roles y aprobaciones), no en la ficha.
- "Solo ve el horario" no tiene una sección propia. Se configura en la misma tabla "¿Quién está a cargo de quién?", que suma la columna **Relación**: "A cargo" (aprueba y gestiona) o "Solo ve el horario". Por dentro se siguen guardando por separado (`reglas_aprobacion` y `reglas_alcance` VE).
