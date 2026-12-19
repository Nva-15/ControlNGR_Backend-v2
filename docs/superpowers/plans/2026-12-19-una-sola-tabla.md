# Una sola tabla "¿Quién está a cargo de quién?" — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task (el usuario no usa subagentes). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que la tabla de aprobación sea la única definición de "a cargo": aprueba la línea directa y gestiona la línea completa. Jefe y Gestor quedan como pares (nivel 80), cada uno con su línea.

**Architecture:**
- `AlcanceService` deja de leer las filas GESTIONA de `reglas_alcance`. Calcula la cadena sobre `reglas_aprobacion`: `rolesQueAprueba` aplicado recursivamente.
- El límite fijo pasa a usar `tipos_usuario.nivel_jerarquia`.
- `Roles.GERENCIA` queda en {director, gerente}.
- Asignar rol, crear empleados y ver solicitudes pasan a depender del alcance.
- Migración V26: borra las filas GESTIONA y sube el Gestor a nivel 80.

**Tech Stack:** Spring Boot 3.5 / Java 21 / Flyway / JUnit 5 + Mockito; Angular 20.

**Spec:** `docs/superpowers/specs/2026-12-19-alcance-responsabilidad-design.md`, sección "Anexo: una sola tabla".

## Global Constraints

- Se trabaja en `main` y se hacen commits **solo** como Nva-15, sin trailers: `git -c user.name=Nva-15 -c user.email=157530865+Nva-15@users.noreply.github.com commit -m "..."`.
- Las pruebas necesitan la BD: `sh /tmp/claude-0/s/015636929801/scratchpad/db_up.sh`, luego `DB_HOST=127.0.0.1 DB_PORT=3307 DB_USER=root DB_PASSWORD=test JWT_SECRET=$(openssl rand -hex 32) ./gradlew test`.
- La migración es `V26__una_sola_tabla_alcance.sql`.
- Alcance esperado con los datos sembrados:

  | Rol | Gestiona |
  |---|---|
  | director | gerente, jefe, gestor, supervisor, tecnico, hd, noc, bo, asistente |
  | gerente | jefe, gestor, supervisor, tecnico, hd, noc, bo, asistente |
  | jefe | supervisor, tecnico, hd, noc, bo |
  | gestor | asistente |
  | supervisor | tecnico, hd, noc, bo |
  | resto | ∅ |
  | admin | todos |

- Límite: `permitido(editor, objetivo)` = el objetivo no es admin y `nivel(objetivo) < nivel(editor)`.
- Reportes: `null` (ven a todos) solo para director y gerente. Jefe y Gestor ven su cadena.
- Las aprobaciones (`puedeAprobar`, `rolesQueAprueba`, `notificarAprobadores`, `rolesACargo`) **no cambian**.
- Accesos (usuario y contraseña): admin, director, gerente, jefe y gestor. Siguen limitados por `gestiona(objetivo)` porque editar ya lo exige.
- El color del rol Jefe en la interfaz no cambia.

## Review Focus

1. **Ciclo en la tabla de aprobación** (por ejemplo, alguien agrega "Gerente → Jefe" además de "Jefe → Gerente"). La cadena no debe entrar en bucle infinito. → Tarea 1 (`cadenaConCicloTermina`).
2. **Rol con nivel editado en el panel** (por ejemplo, Supervisor puesto en 90). El límite usa el nivel guardado, no uno fijo. → Tarea 1 (`limiteUsaNivelDeLaBD`).
3. **El Jefe crea un empleado con puesto de Asistente** (fuera de su línea) → 403. El Gestor, con puesto de Asistente → permitido. → Tarea 2.
4. **El Jefe abre una solicitud de un técnico** (su línea, pero no la aprueba): la ve. Abrir una de un asistente: 403. → Tarea 2.
5. **Panel:** al borrar una regla, la cadena se recalcula de inmediato. Si se quita "Supervisor → Jefe", el Jefe pierde también a los técnicos. → Tarea 4 (e2e).

---

### Task 1: AlcanceService sobre la tabla de aprobación y límite por nivel

**Files:**
- Create: `src/main/resources/db/migration/V26__una_sola_tabla_alcance.sql`:
  - `DELETE FROM reglas_alcance WHERE permiso='GESTIONA';`
  - `UPDATE tipos_usuario SET nivel_jerarquia = 80 WHERE codigo='gestor';`
- Modify: `service/AlcanceService.java`
- Modify: `repository/TipoUsuarioRepository.java` (si hace falta, un `findByCodigoIgnoreCase`)
- Modify: `security/Roles.java`: `GERENCIA = Set.of(DIRECTOR, GERENTE)` y nuevo `JEFATURAS = Set.of(DIRECTOR, GERENTE, JEFE, GESTOR)` con `esJefatura(rol)`.
- Test: `src/test/java/com/example/ControlNGR/service/AlcanceServiceTest.java` (se reescribe con repos mockeados `ReglaAprobacionRepository`, `AlcanceEmpleadoRepository` y `TipoUsuarioRepository`)
- Test: `src/test/java/com/example/ControlNGR/service/AlcanceSemillaTest.java` (se reemplaza la copia legacy por la tabla esperada de Global Constraints)

**Interfaces:**
- Consumes: `ReglaAprobacionRepository.rolesQueAprueba(String rolAprobador)` (ya existe).
- Produces (mismas firmas que antes, así los llamadores no cambian):
  - `rolesQueGestiona(String, Integer)`, `rolesQueGestiona(Usuario)`
  - `gestiona(String, Integer, String)`, `gestiona(Usuario, String)`
  - `alcanceReportes(Usuario)`
- Cambia: `permitidoPorLimite` deja de ser `static` y lee los niveles de la BD. Se cargan una vez por llamada con `findAll()`, en un mapa código → nivel.

- [ ] **Step 1: Escribir los tests que fallan** en `AlcanceServiceTest`:
  - `jefeGestionaSuCadena`: aprobación `supervisor→jefe` y `tecnico, hd, noc, bo→supervisor` → `rolesQueGestiona("jefe", null) == {supervisor, tecnico, hd, noc, bo}`.
  - `gestorSoloAsistente`: `{asistente}`.
  - `jefeNoGestionaAlmacen`: `gestiona("jefe", null, "asistente") == false`.
  - `cadenaConCicloTermina`: aprobación `jefe→gerente` y `gerente→jefe` → termina, y no incluye a sí mismo ni a un nivel ≥.
  - `limiteUsaNivelDeLaBD`: con supervisor en nivel 90, `gestiona("jefe", null, "supervisor") == false`.
  - `excepcionSeAplicaDespuesDeLaCadena`: jefe emp 2 con QUITA `noc` → sin noc pero con tecnico.
  - `reportesJefeEsSuCadena`: `alcanceReportes(jefe) == {supervisor, tecnico, hd, noc, bo}`.
  - `reportesGerenteEsNull`.
  - Se conservan: admin gestiona a todos (incluido admin), objetivo nulo → false, personal sin gestión → `AccesoDenegadoException` en reportes.
  - `AlcanceSemillaTest.gestionaSegunTablaEsperada`: con la BD tras V26, recorrer todos los pares contra la tabla de Global Constraints.
- [ ] **Step 2: Correr** `./gradlew test --tests '*Alcance*Test*'`. Expected: FAIL.
- [ ] **Step 3: Implementar** la migración V26, el cambio en Roles y el AlcanceService nuevo (cadena con `Deque` y un `Set` de visitados). Se quita la dependencia de `ReglaAlcanceRepository` en `AlcanceService`.
- [ ] **Step 4: Correr la suite completa.** Expected: verde. Ajustar los tests que asumían que el Jefe era gerencia (`ResumenAsistenciaTest`, `RolesTest`), pero solo en lo que el spec cambió.
- [ ] **Step 5: Commit** `feat: alcance desde la tabla de aprobación con cadena y nivel`.

### Task 2: Poderes derivados del alcance

**Files:**
- Modify: `controller/EmpleadoController.java`:
  - crear empleado: `Roles.puedeCrearEmpleados` → `!alcanceService.rolesQueGestiona(editor).isEmpty()`;
  - asignar rol (líneas ~202 y ~231): `Roles.puedeAsignarRol` → `alcanceService.gestiona(editor, puesto.getRol())`;
  - `puedeGestionarAcceso` → `esAdmin || Roles.esJefatura`.
- Modify: `service/PuestoService.java:65`: filtrar los puestos con `alcanceService.gestiona(rolEditor, empleadoId, p.getRol())`. Se ajusta la firma del método para recibir el `Usuario`.
- Modify: `service/SolicitudService.java:770` (`validarPuedeVer`): además, `|| alcanceService.gestiona(usuario, solicitud.getEmpleado().getRol())`.
- Modify: `security/Roles.java`: se borran `puedeAsignarRol`, `puedeCrearEmpleados` y `rango` si quedan sin uso. Se actualizan `RolesTest` y `PerfilDepartamentoTest`.
- Modify: `controller/AlcanceController.java`: `mio` devuelve además `"accesos": esAdmin || esJefatura`.
- Test: `src/test/java/com/example/ControlNGR/service/PoderesAlcanceTest.java`

- [ ] **Step 1: Tests que fallan:**
  - `jefeNoAsignaPuestoDeAsistente` y `gestorSiAsignaPuestoDeAsistente` (vía `PuestoService`, la lista de puestos asignables).
  - `gestorPuedeCrearEmpleados` y `tecnicoNo`.
  - `jefeVeSolicitudDeTecnico` y `jefeNoVeSolicitudDeAsistente`.
  - `gestorGestionaAccesos`.
- [ ] **Step 2: Correr.** Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Suite completa.** Expected: verde.
- [ ] **Step 5: Commit** `feat: crear, asignar rol y ver solicitudes según el alcance`.

### Task 3: Frontend

**Files:** `src/app/components/admin/secciones/roles.ts`, `src/app/services/auth.ts`, `src/app/utils/roles.ts`, `src/app/components/empleados/empleados.ts`, `src/app/services/admin.ts`, `src/app/interfaces/admin.ts`, `src/app/services/alcance.ts`

- [ ] **Step 1: Roles y aprobaciones.**
  - Se elimina la sección "¿Quién gestiona a quién?" (y `reglasAlcance`, `crearReglaAlcance` y `eliminarReglaAlcance` del servicio y la interfaz).
  - "¿Quién aprueba a quién?" pasa a **"¿Quién está a cargo de quién?"**, con los rótulos `"Personal de"` y `"A cargo de"`.
  - Ayuda: `"Cada responsable aprueba las solicitudes de su línea directa y gestiona (edita, ve reportes y saldos) a toda la línea que depende de ella. Nadie gestiona a alguien de su mismo nivel o superior."`
- [ ] **Step 2: utils/roles.ts.**
  - `GERENCIA = [DIRECTOR, GERENTE]`.
  - `rolBadge` mantiene `badge-vino` para el Jefe.
  - Se borran `puedeAsignarRol` y `rango` si quedan sin uso.
- [ ] **Step 3: auth.ts y empleados.ts.**
  - `puedeGestionarAcceso()` = admin o rol en {director, gerente, jefe, gestor}.
  - `puedeCrearEmpleados()` = admin o `gestiona.length > 0`, usando `alcance.mio()` en `empleados.ts`.
  - La lista de puestos asignables ya viene filtrada del backend; verificarlo.
- [ ] **Step 4: Build.** `npx ng build` sin errores.
- [ ] **Step 5: Commit** `feat: una sola tabla de responsables en el panel`.

### Task 4: Verificación de punta a punta y entrega

- [ ] **Step 1: Reescribir** `/tmp/claude-0/s/015636929801/scratchpad/qa/alcance_e2e.py` para el modelo nuevo:
  - `/alcance/mio` de Joel = `[bo, hd, noc, tecnico]`;
  - el Jefe (emp 2, Jose Carlos) gestiona a la cadena de Soporte y no a Almacén;
  - el dashboard del Jefe tiene `alcanceRoles` = su cadena;
  - el Gerente ve a todos (`alcanceRoles` null);
  - quitar "supervisor → jefe" deja al Jefe sin técnicos (Review Focus 5), y luego se restaura;
  - ciclo `jefe→gerente` + `gerente→jefe`: el dashboard del Jefe sigue respondiendo (Review Focus 1);
  - el Jefe crea un empleado con puesto de Asistente → 403, y con puesto de Técnico → 201 (se borra después).
  - Si en la BD de prueba no hay un empleado Gestor con usuario, crear uno temporal con puesto de rol gestor y borrarlo al final.
- [ ] **Step 2: UI con Playwright.** El panel muestra una sola tabla y la sección de excepciones. Joel sigue viendo editar en Eli.
- [ ] **Step 3:** Suite completa, restaurar la BD de prueba, detener los servidores, quitar el enlace `node_modules` y hacer push de ambos repos.
- [ ] **Step 4:** Pasos de actualización en español (respaldo por V26, los dos pull, `sh scripts/iniciar.sh --construir`, Ctrl+F5).
