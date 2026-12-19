# Roles configurables con tipo de acceso — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que el admin cree roles desde el Panel maestro y que lo que cada rol puede hacer salga de su **tipo de acceso** (Gerencia, Jefatura, Supervisión, Personal) en lugar de listas fijas por nombre de rol.

**Architecture:** `tipos_usuario` gana `tipo_acceso`. Un registro en memoria (`security/TiposAcceso`) responde el tipo de cada código de rol; arranca con el mapeo actual y se recarga desde la base al iniciar y cada vez que el admin cambia un rol. `Roles.esGestion/esJefatura/esGerencia` y las autoridades de Spring (`ACCESO_*`) salen de ese registro. El frontend recibe `tipoAcceso` en la sesión y un catálogo de roles (`GET /api/alcance/roles`).

**Tech Stack:** Spring Boot 3.5 / Java 21, MySQL 8 + Flyway, JUnit 5 + Mockito; Angular 20 standalone + Tailwind.

**Spec:** `docs/superpowers/specs/2026-12-19-roles-configurables-design.md`

## Global Constraints

- Trabajo directo en `main` de los dos repos (pedido del usuario). Commits solo como Nva-15:
  `git -c user.name=Nva-15 -c user.email=157530865+Nva-15@users.noreply.github.com commit ...`, sin trailers.
- Valores de `tipo_acceso`: `GERENCIA`, `JEFATURA`, `SUPERVISION`, `PERSONAL`.
- Mapeo de la migración V28: director, gerente → GERENCIA; jefe, gestor → JEFATURA; supervisor → SUPERVISION; cualquier otro → PERSONAL.
- Jerarquía: `esGestion` = SUPERVISION|JEFATURA|GERENCIA; `esJefatura` = JEFATURA|GERENCIA; `esGerencia` = GERENCIA.
- Autoridades: admin → `ROLE_ADMIN`; resto → `ROLE_<CODIGO>`, `ACCESO_PERSONAL` y, según el tipo, `ACCESO_SUPERVISION`, `ACCESO_JEFATURA`, `ACCESO_GERENCIA` (acumulativas).
- El rol admin (`es_sistema = 1`) no se crea, no se edita, no se elimina.
- Código del rol: se genera del nombre (minúsculas, sin tildes, todo lo que no sea `a-z0-9` → `_`, sin `_` repetidos ni en los extremos, máx. 20) y no se edita.
- Textos fijos:
  - "Ya existe un rol con ese nombre o código"
  - "Primero quite a quién gestiona <nombre del rol>"
  - "No se puede eliminar: <n> persona(s) tienen este rol"
  - "No se puede eliminar: el rol tiene puestos. Elimínelos o muévalos primero"
  - Ayuda del formulario: "Después agregue a quién gestiona en la tabla de abajo y cree un puesto para asignar personas."
- Anti-objetivo: con los 10 roles actuales nadie gana ni pierde un acceso (Tarea 1 Step 0 y Tarea 6).
- Pasos de actualización para el usuario en español, cada comando en su bloque, con respaldo previo (V28).

## Review Focus

1. **Sesión guardada antes del despliegue** (sin `tipoAcceso` en localStorage): los menús deben seguir iguales sin volver a iniciar sesión. → Tarea 4 (`tipoAccesoDeRespaldo`) y Tarea 6 (UI).
2. **Admin cambia el tipo de un rol con gente conectada**: el backend aplica el cambio en la siguiente petición; nadie conserva acceso por un token viejo. → Tarea 2 (`autoridadesSeLeenEnCadaPeticion`, el filtro lee el usuario de la base).
3. **Rol nuevo sin puestos ni reglas**: aparece en el panel, no rompe Organigrama, Eventos (selector de roles) ni Reportes. → Tarea 6 (UI).
4. **Nombre con tildes o símbolos** ("Coordinación NOC/BO"): código válido y único. → Tarea 3 (`codigoDesdeNombre`).
5. **Bajar a Personal un rol que tiene gente a cargo**, o eliminar un rol con personas o puestos: se rechaza con el texto fijo. → Tarea 3.

---

### Task 1: Tipo de acceso en datos y registro en memoria

**Files:**
- Create: `src/main/resources/db/migration/V28__tipo_acceso_roles.sql`
- Create: `src/main/java/com/example/ControlNGR/security/TipoAcceso.java` (enum `GERENCIA, JEFATURA, SUPERVISION, PERSONAL`)
- Create: `src/main/java/com/example/ControlNGR/security/TiposAcceso.java`
- Create: `src/main/java/com/example/ControlNGR/service/TiposAccesoCarga.java`
- Modify: `entity/TipoUsuario.java` (campo `tipoAcceso`, `@Enumerated(STRING)`, default `PERSONAL`)
- Modify: `security/Roles.java`, `service/AlcanceService.java` (uso de `Roles.PERSONAL`)
- Test: `security/RolesTest.java` (ampliar), `security/TiposAccesoTest.java`, `repository/TipoAccesoMigracionTest.java` (@SpringBootTest, como `HorarioPublicadoRepositorioTest`)

**Interfaces:**
- Produces:
  - `TiposAcceso.de(String codigo): TipoAcceso` (null → null; código desconocido → `PERSONAL`; insensible a mayúsculas)
  - `TiposAcceso.cargar(Map<String, TipoAcceso> porCodigo)` (reemplaza todo el mapa; los códigos de sistema no entran)
  - `TiposAcceso.codigosPersonal(): Set<String>` (todos los códigos cargados)
  - Estado inicial = mapeo de V28 para los 10 códigos actuales.
  - `TiposAccesoCarga.recargar()` (@Service): lee `tipoUsuarioRepository.findAll()`, omite `esSistema`, llama a `cargar`. Se ejecuta al arrancar (`@EventListener(ApplicationReadyEvent.class)`). Al arrancar, registra en el log (INFO) los códigos que no son de los 10 actuales y quedaron en `PERSONAL`, para revisión.
  - `Roles.esGestion/esJefatura/esGerencia(String)` mismas firmas, ahora vía `TiposAcceso`.
  - `Roles.personal(): Set<String>` reemplaza a `Roles.PERSONAL` (se elimina la constante).

- [ ] **Step 0: Línea base de accesos (antes de tocar nada).** Con el jar actual corriendo, ejecutar `scratchpad/qa/roles_matriz.py --guardar base.json`: para un usuario de cada rol con cuenta en la BD de prueba (admin, director, gerente, jefe, supervisor, técnico; gestor y asistente cambiando temporalmente el tipo de usuario de Beto y Ana como en `una_tabla_e2e.py`) llama a GET de `/empleados/pagina`, `/horarios-semanales`, `/reportes-asistencia/dashboard`, `/eventos`, `/saldos/empleado/8`, `/admin/tipos-usuario`, `/alcance/mio`, `/herramientas`, `/solicitudes` y guarda los códigos HTTP. Expected: archivo con la matriz.
- [ ] **Step 1: Pruebas que fallan.**
  - `RolesTest`: para los 10 códigos, `esGestion/esJefatura/esGerencia` dan exactamente lo de hoy (tabla en Global Constraints); `Roles.personal()` contiene los 10 y no `admin`.
  - `TiposAccesoTest.rolNuevoCargado`: tras `cargar(Map.of(..., "coordinador", SUPERVISION))`, `Roles.esGestion("coordinador")` es true y `esJefatura` false; `TiposAcceso.de("desconocido") == PERSONAL`; `de(null) == null`. Restaurar el mapa por defecto en `@AfterEach`.
  - `TipoAccesoMigracionTest`: tras Flyway, `tipo_acceso` de cada código coincide con el mapeo.
- [ ] **Step 2:** `./gradlew test --tests '*RolesTest*' --tests '*TiposAccesoTest*'` → FALLA (no compila).
- [ ] **Step 3: Implementar.** V28: `ALTER TABLE tipos_usuario ADD COLUMN tipo_acceso VARCHAR(20) NOT NULL DEFAULT 'PERSONAL'` + `UPDATE`s del mapeo. Registro con mapa inmutable en un campo `volatile`.
- [ ] **Step 4:** `./gradlew test` (con las variables de la BD de prueba) → PASA todo.
- [ ] **Step 5: Commit** `feat: tipo de acceso por rol (V28) y registro en memoria`

### Task 2: Autoridades de seguridad y tipo de acceso en la sesión

**Files:**
- Modify: `config/JWTFilter.java`, `config/WebSecurityConfig.java`, `security/Roles.java` (quita `AUTH_*`, agrega `autoridades`)
- Modify: `controller/AuthController.java` (login `usuarioData`, `/verify`, `/perfil`: agregan `tipoAcceso`; `/verify` también `rolNombre`)
- Modify: `controller/AlcanceController.java`: `GET /api/alcance/roles`
- Test: `security/AutoridadesTest.java`, `controller/AlcanceControllerTest.java` (ampliar)

**Interfaces:**
- Consumes: `TiposAcceso.de`, `TipoAcceso` (Tarea 1).
- Produces:
  - `Roles.autoridades(String rol): List<String>` según Global Constraints.
  - Constantes `Roles.ACCESO_PERSONAL = "ACCESO_PERSONAL"`, `ACCESO_SUPERVISION`, `ACCESO_JEFATURA`, `ACCESO_GERENCIA`.
  - `GET /api/alcance/roles` → `[{codigo, nombre, nivel, tipoAcceso, activo}]` de roles no sistema, orden nivel desc; acceso: `ACCESO_PERSONAL` o `ROLE_ADMIN`.
  - Campo `tipoAcceso` (string) en `usuario` del login y en `/verify`; para admin, `"ADMIN"`.

- [ ] **Step 1: Pruebas que fallan.**
  - `AutoridadesTest`: `autoridades("admin") == [ROLE_ADMIN]`; `autoridades("tecnico")` = `[ROLE_TECNICO, ACCESO_PERSONAL]`; `supervisor` agrega `ACCESO_SUPERVISION`; `jefe` y `gestor` agregan también `ACCESO_JEFATURA`; `gerente` y `director` agregan las cuatro.
  - `autoridadesSeLeenEnCadaPeticion`: con `TiposAcceso.cargar` cambiando `supervisor` a `PERSONAL`, `autoridades("supervisor")` ya no tiene `ACCESO_SUPERVISION` (restaurar después).
  - `AlcanceControllerTest.rolesDevuelveTipoAcceso`: con el repositorio simulado, la respuesta trae `tipoAcceso` y omite el rol sistema.
- [ ] **Step 2:** `./gradlew test --tests '*AutoridadesTest*' --tests '*AlcanceControllerTest*'` → FALLA.
- [ ] **Step 3: Implementar.** `JWTFilter` usa `Roles.autoridades(usuario.getRol())`. En `WebSecurityConfig`: `hasAnyRole(AUTH_PERSONAL)` → `hasAuthority(ACCESO_PERSONAL)`; `AUTH_PERSONAL_Y_ADMIN` → `hasAnyAuthority(ACCESO_PERSONAL, "ROLE_ADMIN")`; `AUTH_GESTION` → `hasAuthority(ACCESO_SUPERVISION)`; `AUTH_GESTION_Y_ADMIN` → `hasAnyAuthority(ACCESO_SUPERVISION, "ROLE_ADMIN")`. `/api/admin/**` sigue `hasRole("ADMIN")`.
- [ ] **Step 4:** `./gradlew test` → PASA.
- [ ] **Step 5: Commit** `feat: permisos por tipo de acceso y catálogo de roles`

### Task 3: Crear, editar y eliminar roles (API del panel)

**Files:**
- Modify: `service/AdminService.java`, `controller/AdminController.java`
- Modify: repositorios si falta un conteo (`UsuarioRepository.countByTipoUsuarioId`, `PuestoRepository.countByTipoUsuarioId`, borrado de reglas por rol en `ReglaAprobacionRepository`, `ReglaAlcanceRepository`, `AlcanceEmpleadoRepository`)
- Test: `service/RolesConfigurablesTest.java`

**Interfaces:**
- Consumes: `TiposAccesoCarga.recargar()` (Tarea 1).
- Produces:
  - `AdminService.crearTipoUsuario(Map<String,Object> d): TipoUsuario` — campos `nombre` (requerido), `nivelJerarquia`, `tipoAcceso`, `puedeSolicitar`, `marcaAsistencia`, `conHorario`.
  - `AdminService.actualizarTipoUsuario(Integer, Map)` acepta además `tipoAcceso`.
  - `AdminService.eliminarTipoUsuario(Integer id)`.
  - `static String AdminService.codigoDesde(String nombre)`.
  - `POST /api/admin/tipos-usuario` (201, devuelve el rol) y `DELETE /api/admin/tipos-usuario/{id}` (200 `{success, message}`).
  - Las tres llaman a `tiposAccesoCarga.recargar()` al terminar.

- [ ] **Step 1: Pruebas que fallan** (Mockito, estilo `AlcanceAdminServiceTest`):
  - `codigoDesdeNombre`: `"Coordinador de Soporte"` → `"coordinador_de_sopor"`; `"Coordinación NOC/BO"` → `"coordinacion_noc_bo"`.
  - `creaRolYRecarga`: guarda con código generado y tipo dado; `recargar()` llamado una vez.
  - `nombreDuplicadoFalla`: nombre o código existente → "Ya existe un rol con ese nombre o código".
  - `bajarAPersonalConGenteACargoFalla`: el rol es aprobador en alguna regla de `reglas_aprobacion` → "Primero quite a quién gestiona <nombre>".
  - `eliminarConPersonasFalla` → "No se puede eliminar: 2 persona(s) tienen este rol"; `eliminarConPuestosFalla` → texto de puestos.
  - `eliminarBorraSusReglas`: sin personas ni puestos, borra sus filas de reglas de aprobación (como solicitante o aprobador), reglas de alcance y excepciones, y luego el rol.
  - `adminNoSeEdita`: crear con tipo sobre rol sistema o eliminar rol sistema → "El rol del administrador no se puede modificar".
- [ ] **Step 2:** `./gradlew test --tests '*RolesConfigurablesTest*'` → FALLA.
- [ ] **Step 3: Implementar** (`java.text.Normalizer` para quitar tildes).
- [ ] **Step 4:** `./gradlew test` → PASA.
- [ ] **Step 5: Commit** `feat: crear, editar tipo de acceso y eliminar roles desde el panel`

### Task 4: Frontend — sesión y listas fijas por tipo de acceso

**Files:**
- Modify: `src/app/interfaces/auth.ts` (`tipoAcceso?` en el usuario de la sesión y en la respuesta de verify)
- Modify: `src/app/utils/roles.ts`, `src/app/services/auth.ts`
- Create: `src/app/services/roles-catalogo.ts`
- Modify: `components/admin/secciones/departamentos.ts` (`LIDERES`), `components/admin/secciones/roles.ts` (`responsables`), `components/organigrama/organigrama.ts`, `components/eventos/eventos.ts` (`PERSONAL`)

**Interfaces:**
- Consumes: `tipoAcceso` en login y `/verify`; `GET /api/alcance/roles` (Tarea 2).
- Produces:
  - `utils/roles.ts`: `type TipoAcceso = 'GERENCIA'|'JEFATURA'|'SUPERVISION'|'PERSONAL'`; `TIPO_POR_CODIGO` (mapeo de V28, respaldo); `registrarCatalogo(roles: RolCatalogo[])`; `tipoDe(codigo): TipoAcceso | null`; `esGestion/esGerencia/esJefatura(rol)` por tipo; `rolLabel` usa el nombre del catálogo si existe; `rolBadge` por tipo (GERENCIA y JEFATURA `badge-vino`, SUPERVISION `badge-oro`, PERSONAL `badge-blue`, admin `badge-gray`); `rolesPersonal(): string[]` (catálogo, o `PERSONAL` de respaldo).
  - `RolesCatalogoService.cargar(): Observable<RolCatalogo[]>` (una vez por sesión; llama a `registrarCatalogo`).
  - `AuthService.tipoAcceso` (computed: sesión → `TIPO_POR_CODIGO[rol]`); `isGestion/isJefatura/isGerencia` lo usan. Al iniciar con token válido, llama a `verify` y actualiza `tipoAcceso` y `rolNombre` en la sesión guardada.
- Organigrama: Dirección = roles GERENCIA de mayor nivel, Gerencia = el resto de GERENCIA; Jefatura = JEFATURA (los de nivel igual a gestor se agrupan por departamento como hoy hace `gestor`); el bloque de supervisores = SUPERVISION. Con los 10 roles actuales debe quedar igual.

- [ ] **Step 1:** Implementar (sin pruebas unitarias en el frontend; la cobertura es la UI de la Tarea 6, `tipoAccesoDeRespaldo` incluida).
- [ ] **Step 2:** `npx ng build` → sin errores.
- [ ] **Step 3: Commit** (frontend) `feat: menús y listas por tipo de acceso`

### Task 5: Frontend — Nuevo rol y columna Tipo de acceso

**Files:**
- Modify: `src/app/interfaces/admin.ts` (`TipoUsuario.tipoAcceso`), `src/app/services/admin.ts` (`crearTipoUsuario`, `eliminarTipoUsuario`), `components/admin/secciones/roles.ts`

**Interfaces:**
- Consumes: `POST/DELETE /api/admin/tipos-usuario` (Tarea 3); `actualizarTipoUsuario` existente con `tipoAcceso`.

- Tabla Roles: columna **Tipo de acceso** (select con "Gerencia", "Jefatura", "Supervisión", "Personal") entre Nivel y Registra solicitudes; botón **+ Nuevo rol** en la cabecera; ícono eliminar solo cuando `asistencia(t)?.empleados === 0`.
- Cambiar el tipo pide confirmación: "<n> persona(s) con el rol <nombre> pasarán a tener acceso de <tipo>." Si el servidor rechaza, se revierte el select.
- Formulario Nuevo rol (modal o fila): nombre, nivel, tipo de acceso (por defecto Personal), registra solicitudes, marca asistencia, con horario; ayuda con el texto fijo. Tras crear, recarga roles y el catálogo.
- Ayuda bajo la tabla: una línea por tipo, con lo que agrega (sección 5 del spec).
- Selectores `data-`: `data-accion="nuevo-rol"`, `data-campo="tipo-acceso"`, `data-accion="eliminar-rol"`.

- [ ] **Step 1:** Implementar.
- [ ] **Step 2:** `npx ng build` → sin errores.
- [ ] **Step 3: Commit** (frontend) `feat: crear roles y elegir su tipo de acceso en el panel`

### Task 6: Verificación de punta a punta y despliegue

**Files:**
- Create: `scratchpad/qa/roles_matriz.py` (Step 0 de la Tarea 1), `scratchpad/qa/roles_e2e.py`, `scratchpad/qa/roles_ui.py`

- [ ] **Step 1: Equivalencia.** Con el jar nuevo, `roles_matriz.py --comparar base.json` → Expected: 0 diferencias.
- [ ] **Step 2: e2e del rol nuevo.**
  - Admin crea "Coordinador" (SUPERVISION, nivel 70) → 201 con código `coordinador`; repetir → 400 duplicado.
  - Regla A cargo "Técnico de Soporte → Coordinador"; puesto "Coordinador de soporte"; empleado nuevo con ese puesto y usuario.
  - El coordinador: `/empleados/pagina` 200 y ve a Eli; `/horarios-semanales/{id}` con Eli `editable`; publica su área; aprueba una solicitud de Eli; `/admin/tipos-usuario` 403; ficha de una asistente 403.
  - Bajar Coordinador a PERSONAL → 400 "Primero quite a quién gestiona Coordinador"; quitar la regla y bajar → 200 y `/horarios-semanales` → 403 en la siguiente petición.
  - Eliminar con el empleado asignado → 400; tras borrar empleado y puesto → 200.
- [ ] **Step 3: UI.**
  - Panel: botón Nuevo rol, columna Tipo de acceso, crear y eliminar un rol.
  - El coordinador ve el menú Gestión (Empleados, Horarios, Reportes) y no el Panel maestro.
  - `tipoAccesoDeRespaldo`: borrar `tipoAcceso` de la sesión en localStorage y recargar: el supervisor sigue viendo Empleados y Horarios.
  - Organigrama, Eventos (selector de roles con "Coordinador") y Reportes cargan; sin errores JS.
- [ ] **Step 4:** Suite completa (`./gradlew test`) y `npx ng build` → PASAN.
- [ ] **Step 5:** Restaurar la BD de prueba (`qa_db_antes.sql` + `DROP TABLE IF EXISTS alcance_empleado, reglas_alcance; DELETE FROM flyway_schema_history WHERE version IN ('25','26','27','28');`), quitar el symlink de `node_modules`, push de los dos repos.
- [ ] **Step 6:** Pasos de actualización para el usuario, con respaldo previo por V28.
