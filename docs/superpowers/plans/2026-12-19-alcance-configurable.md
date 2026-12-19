# Alcance configurable (etapa 1 y 2) — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task (el usuario no usa subagentes). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Reemplazar las reglas fijas de "a quién gestiona cada rol" por una tabla configurable desde el Panel maestro, con excepciones por persona, sin cambiar el comportamiento al desplegar.

**Architecture:** Una tabla `reglas_alcance` (rol → rol, permiso GESTIONA/VE) y otra `alcance_empleado` (excepciones AGREGA/QUITA por persona), sembradas por la migración V25 con lo que hoy hace el código. Un único `AlcanceService` responde "¿qué roles gestiona este usuario?" y reemplaza a `Roles.puedeAdministrar` y a `ReporteAsistenciaService.rolesVisibles`. El frontend deja de copiar la regla y pregunta su alcance a `GET /api/alcance/mio`.

**Tech Stack:** Spring Boot 3.5, Java 21, JPA, Flyway (MySQL 8), JUnit 5 + Mockito; Angular 20 standalone + Tailwind.

**Spec:** `docs/superpowers/specs/2026-12-19-alcance-responsabilidad-design.md` (secciones 4, 5.1, 10 y 11). Este plan cubre las etapas 1 y 2 del punto 12. Horario por partes (incluida la casilla 5.2 y la UI de "Ve"), suplencias, saldos y la decisión B tendrán cada uno su propio plan.

## Global Constraints

- Se trabaja directo en `main` en ambos repos. Los commits van **solo** a nombre de Nva-15, sin trailers: `git -c user.name=Nva-15 -c user.email=157530865+Nva-15@users.noreply.github.com commit -m "..."`.
- Backend: `/home/user/ControlNGR_Backend-v2`. Frontend: `/home/user/controlngr_frontend-v2`. **Nunca** se toca `/home/user/nva-15/controlngr_frontend-v2` (solo presta `node_modules` por enlace simbólico, que se quita antes de hacer commit).
- Las pruebas necesitan la BD: `sh /tmp/claude-0/s/015636929801/scratchpad/db_up.sh`, y luego `DB_HOST=127.0.0.1 DB_PORT=3307 DB_USER=root DB_PASSWORD=test JWT_SECRET=$(openssl rand -hex 32) ./gradlew test`.
- La migración es `V25__alcance_responsabilidad.sql`.
- Los códigos de rol se comparan en minúsculas (`admin, director, gerente, jefe, supervisor, gestor, tecnico, hd, noc, bo, asistente`).
- Sembrado GESTIONA (copiado del spec 4.1):
  - director → gerente, jefe, supervisor, gestor, tecnico, hd, noc, bo, asistente
  - gerente → jefe, supervisor, gestor, tecnico, hd, noc, bo, asistente
  - jefe → supervisor, gestor, tecnico, hd, noc, bo, asistente
  - supervisor → tecnico, hd, noc, bo
  - gestor → asistente
- Sembrado VE (spec 4.2; en esta etapa se guarda pero aún no tiene efecto):
  - tecnico → tecnico, noc, hd
  - noc → noc, tecnico, hd
  - hd → hd, noc, tecnico
  - asistente → asistente
  - bo → bo
- Límite fijo, aunque se configure lo contrario: nadie gestiona al `admin`, a su **propio rol**, ni a un rol de gerencia con rango ≥ al suyo (`Roles.rango`).
- En reportes de asistencia, `Roles.esGerencia` (director, gerente, jefe) sigue viendo a todos (`null`).
- `SolicitudService.rolesACargo` y `Roles.puedeAsignarRol` **no cambian**.
- Textos de error en español, como el resto de la API.

## Review Focus

1. **El admin quita todas las reglas GESTIONA de un rol de gestión** (por ejemplo, supervisor). El dashboard de ese supervisor debe mostrar 0 colaboradores, no fallar con un SQL `IN ()` ni ver a todos. → prueba en la Tarea 3 (`condicionAlcance` con conjunto vacío) y en la Tarea 2 (alcance vacío).
2. **Una excepción AGREGA un rol superior** (supervisor + "jefe" o "gerente") o el propio rol. No debe dar poder sobre esos roles: el límite fijo prevalece. → Tarea 2 (`limiteFijo...`) y Tarea 4 (validación al crear).
3. **Usuario admin sin empleado** (`getEmpleado() == null`). Gestiona a todos y `/api/alcance/mio` no falla. → Tarea 2 y Tarea 3.
4. **Al empleado le cambian el rol** (supervisor → jefe) y tiene excepciones guardadas. Las excepciones siguen por persona, pero el límite fijo se calcula con el **rol actual**. → Tarea 2 (`excepcionesSeEvaluanConRolActual`).
5. **Se elimina un empleado con excepciones.** El borrado no debe fallar por la FK. → Tarea 1 (`ON DELETE CASCADE`) y verificación e2e en la Tarea 6.

---

### Task 1: Migración V25, entidades y repositorios

**Files:**
- Create: `src/main/resources/db/migration/V25__alcance_responsabilidad.sql`
- Create: `src/main/java/com/example/ControlNGR/entity/PermisoAlcance.java` (enum `GESTIONA, VE`)
- Create: `src/main/java/com/example/ControlNGR/entity/EfectoAlcance.java` (enum `AGREGA, QUITA`)
- Create: `src/main/java/com/example/ControlNGR/entity/ReglaAlcance.java`
- Create: `src/main/java/com/example/ControlNGR/entity/AlcanceEmpleado.java`
- Create: `src/main/java/com/example/ControlNGR/repository/ReglaAlcanceRepository.java`
- Create: `src/main/java/com/example/ControlNGR/repository/AlcanceEmpleadoRepository.java`

**Interfaces:**
- Produces:
  - `ReglaAlcance { Integer id; TipoUsuario responsable; TipoUsuario aCargo; PermisoAlcance permiso; Boolean activo; LocalDateTime createdAt }` (mismo estilo que `ReglaAprobacion`, `@Enumerated(STRING)`).
  - `AlcanceEmpleado { Integer id; Empleado empleado; TipoUsuario tipoUsuario; PermisoAlcance permiso; EfectoAlcance efecto; Integer creadoPorUsuarioId; LocalDateTime createdAt }`.
  - `ReglaAlcanceRepository`:
    - `List<String> rolesACargo(String rolResponsable, PermisoAlcance permiso)`. JPQL: `SELECT LOWER(r.aCargo.codigo) ... WHERE r.activo = true AND r.permiso = :permiso AND LOWER(r.responsable.codigo) = LOWER(:rol)`.
    - `boolean existsByResponsableIdAndACargoIdAndPermiso(Integer, Integer, PermisoAlcance)`.
    - `List<ReglaAlcance> findByPermisoOrderByResponsableNivelJerarquiaAsc(PermisoAlcance)`. Si `nivelJerarquia` no es el nombre del campo en `TipoUsuario`, se usa `findByPermiso` y se ordena en el servicio.
  - `AlcanceEmpleadoRepository`:
    - `List<AlcanceEmpleado> findByEmpleadoIdAndPermiso(Integer empleadoId, PermisoAlcance permiso)`.
    - `boolean existsByEmpleadoIdAndTipoUsuarioIdAndPermiso(Integer, Integer, PermisoAlcance)`.
    - `List<AlcanceEmpleado> findAllByOrderByEmpleadoIdAsc()`.

- [ ] **Step 1: Escribir V25.** Crear las tablas como en el spec 4.4 y 5.1:
  - `reglas_alcance` con `UNIQUE (tipo_usuario_responsable_id, tipo_usuario_a_cargo_id, permiso)` y FK a `tipos_usuario`.
  - `alcance_empleado` con `UNIQUE (empleado_id, tipo_usuario_id, permiso)`, FK `empleado_id → empleados(id) ON DELETE CASCADE` y FK a `tipos_usuario`.
  - Sembrar con `INSERT ... SELECT` uniendo `tipos_usuario` por `codigo`, para no depender de los ids. Los pares son exactamente los de Global Constraints.
- [ ] **Step 2: Escribir los enums, las entidades y los repositorios** con las firmas de arriba.
- [ ] **Step 3: Verificar que Flyway aplica y la semilla es correcta.**
  - Run: `sh /tmp/claude-0/s/015636929801/scratchpad/db_up.sh && DB_HOST=127.0.0.1 DB_PORT=3307 DB_USER=root DB_PASSWORD=test JWT_SECRET=$(openssl rand -hex 32) ./gradlew test --tests '*ControlNgrApplicationTests*'`
  - Expected: PASS.
  - Luego: `docker exec ngr-test-db mysql -uroot -ptest controlngr -e "SELECT permiso, COUNT(*) FROM reglas_alcance GROUP BY permiso"`
  - Expected: `GESTIONA 29` y `VE 11`.
- [ ] **Step 4: Commit**
  - `git add src/main/resources/db/migration/V25__alcance_responsabilidad.sql src/main/java/com/example/ControlNGR/entity/{PermisoAlcance,EfectoAlcance,ReglaAlcance,AlcanceEmpleado}.java src/main/java/com/example/ControlNGR/repository/{ReglaAlcance,AlcanceEmpleado}Repository.java`
  - Commit (como Nva-15): `feat: tablas de alcance de responsabilidad con valores actuales`

---

### Task 2: AlcanceService

**Files:**
- Create: `src/main/java/com/example/ControlNGR/service/AlcanceService.java`
- Test: `src/test/java/com/example/ControlNGR/service/AlcanceServiceTest.java` (Mockito, sin BD)
- Test: `src/test/java/com/example/ControlNGR/service/AlcanceSemillaTest.java` (`@SpringBootTest`, con BD)

**Interfaces:**
- Consumes: repositorios de la Tarea 1; `Roles.esAdmin/esGerencia/esGestion/rango/PERSONAL`.
- Produces (`@Service AlcanceService`):
  - `Set<String> rolesQueGestiona(String rol, Integer empleadoId)`. Admin → `Set.copyOf(Roles.PERSONAL)`. Resto → (reglas GESTIONA del rol ∪ AGREGA de la persona) − QUITA de la persona, filtrado por `permitidoPorLimite`. `empleadoId` puede ser `null` (sin excepciones).
  - `Set<String> rolesQueGestiona(Usuario u)`, que llama a la anterior con `u.getRol()` y `u.getEmpleado() != null ? id : null`.
  - `boolean gestiona(Usuario editor, String rolObjetivo)` y `boolean gestiona(String rol, Integer empleadoId, String rolObjetivo)`. Si el editor es admin → true para cualquier objetivo, incluido admin, como la regla antigua. Si no, con `rolObjetivo` null → false.
  - `Set<String> alcanceReportes(Usuario u)`:
    - `esGerencia` → `null` (ve a todos).
    - `esGestion` → `rolesQueGestiona(u)` más la cadena: los roles que gestionan, según reglas GESTIONA por rol y sin excepciones, los roles gestionados (recursivo, sin repetir). Puede ser vacío.
    - Si no → `AccesoDenegadoException("Solo las jefaturas consultan el dashboard de asistencia")`.
  - `static boolean permitidoPorLimite(String rolEditor, String rolObjetivo)`. False si el objetivo es admin, si es igual al editor (ignorando mayúsculas), o si `Roles.rango(objetivo) > 0 && Roles.rango(objetivo) >= Roles.rango(editor)`.

- [ ] **Step 1: Escribir `AlcanceServiceTest`** (repos mockeados) con estos casos:
  - `adminGestionaATodos`: `rolesQueGestiona("admin", null)` == `Set.copyOf(Roles.PERSONAL)`.
  - `supervisorSegunReglas`: con reglas `supervisor → [tecnico, hd, noc, bo]` y sin excepciones, el resultado es `{tecnico, hd, noc, bo}`.
  - `excepcionQuitaYAgrega`: emp 3 tiene QUITA `noc` y AGREGA `asistente` → `{tecnico, hd, bo, asistente}`. Además `gestiona("supervisor", 3, "noc")` es false.
  - `limiteFijoIgnoraRolPropioYSuperiores`: AGREGA `supervisor`, `jefe`, `gerente` y `admin` para un supervisor → ninguno aparece en el resultado.
  - `gerenciaNoGestionaRangoIgualOSuperior`: aunque una regla diga `jefe → gerente`, `gestiona("jefe", null, "gerente")` es false.
  - `excepcionesSeEvaluanConRolActual`: emp 3 con AGREGA `supervisor`. Con rol actual `jefe`, `gestiona("jefe", 3, "supervisor")` es true. Con rol actual `supervisor`, es false.
  - `alcanceReportesGerenciaEsNull`: con rol `jefe`, el resultado es `null`.
  - `alcanceReportesSinReglasEsVacio`: supervisor sin reglas → `Set.of()`, sin excepción.
  - `alcanceReportesPersonalSinGestionDeniega`: rol `noc` → lanza `AccesoDenegadoException`.
- [ ] **Step 2: Correr y ver que falla.**
  - Run: `./gradlew test --tests '*AlcanceServiceTest*'` (con el env de BD).
  - Expected: FAIL de compilación, porque `AlcanceService` no existe.
- [ ] **Step 3: Implementar `AlcanceService`** con las firmas de arriba. Normalizar los roles con `toLowerCase()`. Constructor con inyección por constructor.
- [ ] **Step 4: Correr `AlcanceServiceTest`.** Expected: PASS.
- [ ] **Step 5: Escribir `AlcanceSemillaTest`** (`@SpringBootTest`, `@Autowired AlcanceService`). Dentro del test va una copia literal de las reglas antiguas como `legacyPuedeAdministrar(editor, objetivo)` y `legacyRolesVisibles(rol)`, con el cuerpo actual de `Roles.puedeAdministrar` y de `ReporteAsistenciaService.rolesVisibles`.
  - `gestionaIgualQueAntes`: para todo par `editor`, `objetivo` en `PERSONAL ∪ {admin}`, `assertEquals(legacyPuedeAdministrar(e, o), alcance.gestiona(e, null, o), e + "→" + o)`.
  - `reportesIgualQueAntes`: para cada rol de `PERSONAL`, el alcance es igual a `legacyRolesVisibles`, o ambos lanzan `AccesoDenegadoException`. Para el supervisor el resultado esperado es `{tecnico, hd, noc, bo}`, que coincide con la cadena (los operativos no gestionan a nadie).
- [ ] **Step 6: Correr `AlcanceSemillaTest`.** Expected: PASS. Si falla, se corrige la semilla V25, nunca el test.
- [ ] **Step 7: Commit**
  - `git add` del servicio y los dos tests.
  - Commit (como Nva-15): `feat: AlcanceService con reglas por rol y excepciones por persona`

---

### Task 3: Usar AlcanceService en lugar de las reglas fijas, y `GET /api/alcance/mio`

**Files:**
- Modify: `controller/EmpleadoController.java` (líneas ~108, 245, 249, 253)
- Modify: `service/EmpleadoService.java:244`
- Modify: `controller/SaldoController.java:90`
- Modify: `controller/ImageController.java:67`
- Modify: `controller/FacialController.java:133`
- Modify: `service/ReporteAsistenciaService.java` (`rolesVisibles` delega y `condicionAlcance` maneja el conjunto vacío)
- Modify: `security/Roles.java` (se elimina `puedeAdministrar`)
- Modify: `src/test/java/com/example/ControlNGR/security/RolesTest.java` (se quitan los casos de `puedeAdministrar`; ya los cubre `AlcanceSemillaTest`)
- Create: `controller/AlcanceController.java`
- Test: `src/test/java/com/example/ControlNGR/controller/AlcanceControllerTest.java`
- Test: añadir el caso a `src/test/java/com/example/ControlNGR/service/AlertaAsistenciaTest.java`, o crear `ReporteAlcanceVacioTest.java`

**Interfaces:**
- Consumes: `AlcanceService.gestiona(Usuario, String)`, `rolesQueGestiona(Usuario)` y `alcanceReportes(Usuario)` (Tarea 2).
- Produces:
  - `GET /api/alcance/mio` → `{"gestiona": ["tecnico", ...]}`, ordenado alfabéticamente. Para cualquier autenticado: gestión, personal o admin. El personal recibe `[]`.
  - `ReporteAsistenciaService.condicionAlcance(Set.of(), p)` → `" AND 1=0"`.

- [ ] **Step 1: Escribir los tests que fallan.**
  - `AlcanceControllerTest.supervisorRecibeSuAlcance`: `AlcanceService` mockeado devuelve `{noc, tecnico}` → body `gestiona == ["noc", "tecnico"]`.
  - `AlcanceControllerTest.adminSinEmpleadoNoFalla`: usuario admin con `empleado == null` → 200.
  - `condicionAlcanceVacioNoDevuelveNada`: `condicionAlcance(Set.of(), new MapSqlParameterSource())` devuelve `" AND 1=0"`.
- [ ] **Step 2: Correrlos.** Expected: FAIL (clase y comportamiento inexistentes).
- [ ] **Step 3: Implementar.**
  - Inyectar `AlcanceService` en los 5 archivos y cambiar cada `Roles.puedeAdministrar(u.getRol(), x.getRol())` por `alcanceService.gestiona(u, x.getRol())`.
  - En `EmpleadoService.buscarPagina`: `rolesDni = new ArrayList<>(alcanceService.rolesQueGestiona(lector))`.
  - `rolesVisibles(u)` pasa a `return alcanceService.alcanceReportes(u);` (mismo nombre, así `AlertaAsistenciaService` no cambia).
  - Agregar en `condicionAlcance` el caso del conjunto vacío.
  - Borrar `Roles.puedeAdministrar` y sus casos en `RolesTest`.
  - Crear `AlcanceController` (`@RestController @RequestMapping("/api/alcance")`).
- [ ] **Step 4: Correr toda la suite.**
  - Run: `./gradlew test` (con el env de BD).
  - Expected: todo verde (eran 132 tests, más los nuevos).
- [ ] **Step 5: Commit**
  - `git add` de los archivos tocados.
  - Commit (como Nva-15): `refactor: permisos de gestión desde la tabla de alcance`

---

### Task 4: API admin para reglas y excepciones

**Files:**
- Create: `service/AlcanceAdminService.java`
- Modify: `controller/AdminController.java` (junto a "Roles y reglas de aprobacion"; ya protegido por `/api/admin/** → ADMIN`)
- Test: `src/test/java/com/example/ControlNGR/service/AlcanceAdminServiceTest.java` (Mockito)

**Interfaces:**
- Consumes: repos de la Tarea 1, `TipoUsuarioRepository`, `EmpleadoRepository`, `UsuarioActual`, `AlcanceService.permitidoPorLimite`.
- Produces:
  - `GET /api/admin/reglas-alcance?permiso=GESTIONA` → `[{id, responsableId, responsable, aCargoId, aCargo, permiso}]`.
  - `POST /api/admin/reglas-alcance` con body `{responsableId, aCargoId, permiso}` → 201 con la lista actualizada del mismo permiso.
  - `DELETE /api/admin/reglas-alcance/{id}`.
  - `GET /api/admin/alcance-empleados` → `[{id, empleadoId, empleado, rolEmpleado, tipoUsuarioId, rol, permiso, efecto}]`. En `empleado` va el nombre completo.
  - `POST /api/admin/alcance-empleados` con body `{empleadoId, tipoUsuarioId, permiso, efecto}` → 201 con la lista.
  - `DELETE /api/admin/alcance-empleados/{id}`.
- Validaciones (`IllegalArgumentException`, que se responde como 400, igual que `crearRegla`):
  - Rol de sistema → `"El administrador no participa en el alcance"`.
  - GESTIONA con un responsable que no es de gestión → `"Solo los roles de gestión pueden tener personal a cargo"`.
  - GESTIONA que no pasa `permitidoPorLimite` (regla o AGREGA) → `"Ese rol no puede quedar a cargo de <responsable>"`.
  - Duplicado → `"La regla ya existe"` o `"La excepción ya existe"`.
  - Empleado inexistente → `"Empleado no encontrado"`.

- [ ] **Step 1: Escribir `AlcanceAdminServiceTest`.** Un caso por cada validación, más `creaReglaValida` (`supervisor → asistente` GESTIONA, se guarda) y `creaExcepcionGuardaAutor` (guarda el `creadoPorUsuarioId` del `UsuarioActual`).
- [ ] **Step 2: Correr.** Expected: FAIL (no existe).
- [ ] **Step 3: Implementar** el servicio y los 6 endpoints en `AdminController`.
- [ ] **Step 4: Correr `./gradlew test`.** Expected: todo verde.
- [ ] **Step 5: Commit** (como Nva-15): `feat: administrar reglas de alcance y excepciones por persona`

---

### Task 5: Frontend — Panel maestro y empleados

**Files (en `/home/user/controlngr_frontend-v2`):**
- Modify: `src/app/interfaces/admin.ts` (agrega `ReglaAlcance` y `AlcanceEmpleado`, con los campos de la Tarea 4)
- Modify: `src/app/services/admin.ts` (`reglasAlcance(permiso)`, `crearReglaAlcance(...)`, `eliminarReglaAlcance(id)`, `alcanceEmpleados()`, `crearAlcanceEmpleado(...)`, `eliminarAlcanceEmpleado(id)`)
- Create: `src/app/services/alcance.ts` (`AlcanceService.mio(): Observable<{gestiona: string[]}>`, cacheado con `shareReplay(1)` y limpiado en logout)
- Modify: `src/app/components/admin/secciones/roles.ts`
- Modify: `src/app/components/empleados/empleados.ts` (líneas 164 y 168)
- Modify: `src/app/services/auth.ts` (se quita `puedeEditarEmpleado` y el import de `puedeAdministrar`)
- Modify: `src/app/utils/roles.ts` (se borra `puedeAdministrar`)

**Interfaces:**
- Consumes: endpoints de las Tareas 3 y 4.

- [ ] **Step 1: Sección "¿Quién gestiona a quién?" en `roles.ts`.** Va debajo de "¿Quién aprueba a quién?" y copia su patrón (dos `select` y `+`, lista con flecha y botón quitar con confirmación). Rótulos:
  - Primer select: `"Responsable"`. Segundo: `"Tiene a cargo"`.
  - Ayuda: `"Define a quién puede editar, ver en reportes y administrar cada rol. Nadie gestiona a su propio rol ni a un rango superior."`
  - El primer select solo lista roles de gestión (`esGestion`).
  - La lista se agrupa por responsable.
- [ ] **Step 2: Sección "Excepciones por persona" en `roles.ts`.**
  - Controles: select de empleado activo (usar el listado de empleados ya existente en el frontend; si no hay uno ligero, `GET /api/empleados` con paginado y búsqueda), select `"Agrega" | "Quita"` y select de rol. Solo permiso GESTIONA en esta etapa.
  - Lista: `"<Empleado> (<rol>) · Agrega/Quita · <rol>"` con botón quitar.
  - Ayuda: `"Ajusta el alcance de una persona sin cambiar su rol."`
- [ ] **Step 3: Empleados.** `empleados.ts` carga `alcance.mio()` en `ngOnInit`:
  - `puedeEditar(e)` = es propio, o `gestiona.includes(e.rol)`.
  - `puedeAdministrar(e)` = no es propio y `gestiona.includes(e.rol)`.
  - Borrar `puedeAdministrar` de `utils/roles.ts` y `auth.puedeEditarEmpleado`, y corregir los imports.
- [ ] **Step 4: Compilar.**
  - Run: `ln -s /home/user/nva-15/controlngr_frontend-v2/node_modules node_modules && npx ng build`
  - Expected: build sin errores.
- [ ] **Step 5: Probar la interfaz con Playwright** (skill webapp-testing). Backend con BD de prueba y `ng serve --port 4300 --proxy-config /tmp/claude-0/s/015636929801/scratchpad/proxy.json`.
  - Admin: agrega y quita una regla, agrega y quita una excepción. Ver los toasts y que la lista se actualiza.
  - Joel (72636913): en Empleados ve el botón editar en técnicos y NOC.
  - Joel con la excepción QUITA `noc`: ya no ve el botón editar en empleados NOC.
  - Sin errores en consola.
- [ ] **Step 6: Commit** (quitar antes el enlace `node_modules`; como Nva-15): `feat: alcance configurable en Roles y aprobaciones`

---

### Task 6: Verificación de punta a punta y entrega

**Files:**
- Create: `/tmp/claude-0/s/015636929801/scratchpad/qa/alcance_e2e.py` (usa `qa/lib.py`; no se commitea)

- [ ] **Step 1: Escribir y correr el e2e** contra el backend con la BD de prueba:
  1. Sin cambios: Joel edita a Eli (técnico, emp 8) → 200. El dashboard de Joel lista solo operativos. `/api/alcance/mio` de Joel es `[bo, hd, noc, tecnico]`.
  2. El admin crea QUITA `tecnico` para Joel. Joel editando a Eli → 403. El dashboard de Joel ya no incluye técnicos. Ver la ficha de asistencia de Eli → 403.
  3. El admin borra la excepción → todo vuelve a funcionar.
  4. El admin borra todas las reglas GESTIONA del supervisor. El dashboard de Joel → 200 con 0 colaboradores (Review Focus 1). Luego se restauran.
  5. POST con AGREGA `gerente` para Joel → 400 con el mensaje de límite (Review Focus 2).
  6. Crear un empleado temporal, darle una excepción y eliminarlo → 200 sin error de FK (Review Focus 5).
  7. Un usuario NOC llama al dashboard → 403, como antes.
  - Expected: todos los checks OK.
- [ ] **Step 2: Suite completa una vez más.** `./gradlew test` → verde.
- [ ] **Step 3: Restaurar la BD de prueba, detener los servidores y quitar el enlace simbólico.**
  - `docker exec -i ngr-test-db mysql -uroot -ptest controlngr < /tmp/claude-0/s/015636929801/scratchpad/qa_db_antes.sql`
  - Ojo: tras restaurar, V25 se reaplica al arrancar.
- [ ] **Step 4: Push de ambos repos** (`git push origin main`) y comprobar `git status -sb` en sync.
- [ ] **Step 5: Pasos de actualización para el usuario**, en español y cada comando en su bloque:
  - respaldo de BD previo (hay migración V25),
  - `git pull --ff-only origin main`,
  - frontend `cd ../ControlNGR_Frontend-v2 && git pull --ff-only origin main && cd ../ControlNGR_Backend-v2`,
  - `sh scripts/iniciar.sh --construir`,
  - Ctrl+F5.
