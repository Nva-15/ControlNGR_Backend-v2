# Horario semanal publicado por partes — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task (el usuario no usa subagentes). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cada responsable arma, edita y publica solo el horario de su línea dentro de la misma semana. Cada persona ve su fila y las de los roles con los que trabaja. La asistencia y las solicitudes cuentan solo las filas publicadas.

**Architecture:**
- La publicación pasa de la semana (`horarios_semanales.estado`) a cada fila (`horarios_semanales_detalle.publicado`).
- El estado de la semana se mantiene, pero se **deriva**: `activo` si tiene al menos una fila publicada y `borrador` si no tiene ninguna. `historico` lo pone a mano la gerencia o el admin.
- Quién edita, quién ve borradores y quién ve lo publicado se calcula **una vez por petición**, en un objeto `VistaHorario` que entrega `AlcanceService`. Así no hay consultas por fila.
- Migración V27.

**Tech Stack:** Spring Boot 3.5 / Java 21 / Flyway / JUnit 5 + Mockito; Angular 20.

**Spec:** `docs/superpowers/specs/2026-12-19-alcance-responsabilidad-design.md`, secciones 3.1, 4.2, 5.1, 5.2 y 7, con el anexo "una sola tabla".

**Decisiones confirmadas por el usuario (2026-12-19):**
- Despublicar afecta solo desde hoy.
- Eliminar la semana: gerencia y admin, sin filas publicadas.
- Si la semana ya existe, se abre la existente.
- Soporte, HD, NOC y Back Office ven el horario publicado entre sí.
- La casilla "propio rol" va en el Panel maestro.
- "Solo ve el horario" se configura en la misma tabla "¿Quién está a cargo de quién?", con la columna Relación; no hay una sección aparte.

## Global Constraints

- Se trabaja en `main` y se hacen commits **solo** como Nva-15, sin trailers: `git -c user.name=Nva-15 -c user.email=157530865+Nva-15@users.noreply.github.com commit -m "..."`.
- Las pruebas necesitan la BD: `sh /tmp/claude-0/s/015636929801/scratchpad/db_up.sh`, luego `DB_HOST=127.0.0.1 DB_PORT=3307 DB_USER=root DB_PASSWORD=test JWT_SECRET=$(openssl rand -hex 32) ./gradlew test`.
- La migración es `V27__horario_publicado_por_partes.sql`. Las filas de semanas `activo` o `historico` quedan con `publicado = 1`; las de `borrador`, con `publicado = 0`.
- Reglas VE iniciales: `tecnico`, `hd`, `noc` y `bo` ven a {tecnico, hd, noc, bo}; `asistente` ve a `asistente`.
- "Gestiona" sale de `AlcanceService` (cadena de "¿Quién está a cargo de quién?" más excepciones y límite por nivel). **No** se crea otra regla de "a cargo".
- Reglas fijas:
  - **Edita** una fila: admin; quien gestiona el rol de esa persona; o quien tiene la casilla "propio rol" y la persona es de su mismo rol (él incluido).
  - **Ve en borrador:** quien la edita, más el director, el gerente y el admin.
  - **Ve publicada:** quien la ve en borrador, la propia persona, y quien tiene ese rol en su lista "Ve" (reglas VE más excepciones VE).
- La casilla "propio rol" **no** da permiso para aprobar solicitudes ni para editar la ficha del empleado: solo el horario.
- **Publicar mi área** publica las filas que el usuario edita y que aún no están publicadas. Las validaciones de descanso y de horas se aplican **solo a esas personas**.
- **Despublicar mi área** despublica las filas que el usuario edita **desde hoy** (America/Lima). Los días pasados quedan publicados para no cambiar la asistencia ya registrada.
- **Eliminar la semana:** solo director, gerente y admin, y solo si no tiene ninguna fila publicada.
- **Cambiar el estado** de toda la semana (`PUT /{id}/estado`): solo director, gerente y admin. `activo` publica todas las filas, `borrador` despublica todas e `historico` funciona como hoy.
- Textos exactos:
  - Al editar sin permiso: `"No puede modificar el horario de <nombre>: no está a su cargo"` → 403.
  - Al publicar sin filas: `"No hay horarios de su área por publicar en esta semana"` → 400.
  - Al despublicar sin filas: `"No hay horarios de su área publicados desde hoy en esta semana"` → 400.
  - Al eliminar con filas publicadas: `"No se puede eliminar: hay horarios publicados en esta semana. Despublíquelos primero."` → 400.
  - Si la semana ya existía: aviso `"La semana ya existía: se abrió la existente."`, con respuesta 200.
  - Aviso por la casilla "propio rol" (título `"Horario publicado"`): `"<nombre> publicó el horario de <Rol> para la semana <nombre semana>."`

## Inventario: lugares que preguntan si un horario "cuenta" (riesgo 7.3 del spec)

| Lugar | Hoy | Después | Tarea |
|---|---|---|---|
| `AsistenciaService.obtenerEntradaProgramada` y el cálculo diario (`findHorarioActivoEmpleadoEnFecha`) | semana `activo` | `d.publicado = true` | 1 |
| `ResumenAsistenciaService.calcular` (`findPublicadosEntre`) | semana `activo`/`historico` | `d.publicado = true` | 1 |
| `HorarioSemanalService.todosLosDiasPublicados` (reservas de compensación) | semana `activo` | fila publicada | 1 |
| `obtenerMiHorarioVigente` (dashboard) | semana activa | semana que contiene hoy, solo filas publicadas | 1 |
| `ReporteAsistenciaService.semanasBorrador` (aviso "turnos que no cuentan") | semanas `borrador` | semanas con alguna fila sin publicar | 1 |
| `SolicitudService.alCambiarHorarioSemanal` (PUBLICADA) | al publicar la semana | en cada "Publicar mi área" (mismo evento) | 3 |
| `diasDeDescanso` (validar solicitudes), `findConHorarioDeEquipoEnFecha` (cobertura) y `marcarReserva` | cualquier fila no histórica | **sin cambio**: los borradores siguen contando para validar y reservar | — |

## Review Focus

1. **Supervisor publica con el horario de otra área incompleto** (otro técnico de NOC sin descanso, pero NOC no es suyo). Debe publicar igual: solo valida a su gente. → Tarea 3 (`publicarValidaSoloSuArea`).
2. **Despublicar una semana en curso.** Los días ya pasados siguen publicados y la asistencia del lunes no se recalcula como "sin horario". → Tarea 3 (`despublicarSoloDesdeHoy`).
3. **Técnico abre la semana:** ve su fila y las de NOC, HD y Back Office publicadas. No ve los borradores ni las filas de Asistente de Almacén. → Tarea 4 (`tecnicoVeSuFilaYLasQueVe`).
4. **Supervisor con la casilla "propio rol"** edita la fila de otro supervisor y la suya, y al publicar le llega un aviso al Jefe. Sin la casilla → 403. → Tarea 3 (`propioRolEditaYAvisa`).
5. **Reserva de compensación en una semana publicada por partes.** La reserva se aprueba cuando la fila de esa persona se publica, aunque el resto de la semana siga en borrador. → Tarea 1 (`todosLosDiasPublicadosMiraLaFila`) y Tarea 7 (e2e).

---

### Task 1: Publicación por fila (migración, entidad, consultas)

Se despliega por sí sola sin cambios visibles: el menú "Estado" actual sigue funcionando y publica o despublica todas las filas.

**Files:**
- Create: `src/main/resources/db/migration/V27__horario_publicado_por_partes.sql`
  - En `horarios_semanales_detalle`: `publicado TINYINT(1) NOT NULL DEFAULT 0`, `publicado_por_id INT NULL`, `publicado_en DATETIME NULL`, `modificado_por_id INT NULL`, `modificado_en DATETIME NULL`. FK de `publicado_por_id` y `modificado_por_id` a `usuarios(id)` con `ON DELETE SET NULL` (el admin no es empleado). Índice `idx_detalle_fecha_publicado (fecha, publicado)`.
  - `UPDATE horarios_semanales_detalle d JOIN horarios_semanales s ON s.id = d.horario_semanal_id SET d.publicado = 1 WHERE s.estado IN ('activo','historico');`
  - En `empleados`: `gestiona_propio_rol TINYINT(1) NOT NULL DEFAULT 0`.
  - Reglas VE (decisión del usuario, 2026-12-19): Soporte (`tecnico`), `hd`, `noc` y `bo` trabajan en conjunto, así que cada uno ve el horario publicado de los cuatro. `INSERT IGNORE INTO reglas_alcance (tipo_usuario_responsable_id, tipo_usuario_a_cargo_id, permiso)` con todos los pares de {tecnico, hd, noc, bo} × {tecnico, hd, noc, bo} y permiso `'VE'` (la restricción única evita duplicados). `asistente → asistente` se queda como está.
- Modify: `entity/HorarioSemanalDetalle.java`
  - Campos `Boolean publicado = false`, `Usuario publicadoPor` (LAZY), `LocalDateTime publicadoEn`, `Usuario modificadoPor` (LAZY), `LocalDateTime modificadoEn`.
  - Métodos `void publicar(Usuario por, LocalDateTime en)`, `void despublicar()` y `void registrarCambio(Usuario por, LocalDateTime en)`.
- Modify: `entity/Empleado.java`: `Boolean gestionaPropioRol = false`, con getter y setter.
- Modify: `repository/HorarioSemanalDetalleRepository.java`
  - `findPublicadosEntre`: `AND d.publicado = true`.
  - `findHorarioActivoEmpleadoEnFecha`: `AND d.publicado = true`.
  - Nuevo: `long countByHorarioSemanalIdAndPublicadoTrue(Integer semanaId)`.
- Modify: `service/HorarioSemanalService.java`
  - `todosLosDiasPublicados` mira `d.getPublicado()`.
  - `obtenerMiHorarioVigente` usa `findByFechaContenida(hoy)` y solo filas publicadas. Devuelve `null` si no hay ninguna.
  - `cambiarEstado`: `activo` → valida (como hoy) y publica todas las filas no publicadas con el usuario actual. `borrador` → despublica todas.
  - Nuevo `private void actualizarEstadoDerivado(HorarioSemanal s)`: si no es `historico`, el estado queda `activo` cuando hay filas publicadas y `borrador` cuando no.
  - Inyectar `UsuarioActual`. Las filas nuevas (generar o copiar) nacen con `publicado = false`.
- Modify: `service/ReporteAsistenciaService.java` `semanasBorrador`: `WHERE s.fecha_fin >= :desde AND s.fecha_inicio <= :hasta AND EXISTS (SELECT 1 FROM horarios_semanales_detalle d WHERE d.horario_semanal_id = s.id AND d.publicado = 0)`.
- Test: `src/test/java/com/example/ControlNGR/service/HorarioPublicadoPorFilaTest.java` (unitario con mocks, con el mismo armado que `HorarioReglasPublicarTest`).
- Test: `src/test/java/com/example/ControlNGR/repository/HorarioPublicadoRepositorioTest.java` (`@SpringBootTest @Transactional`, con los empleados 3 y 8 de la BD de prueba).
- Modify tests: `HorarioReglasPublicarTest`, `HorarioSemanalPersonalTest` (mock de `UsuarioActual` y nuevo campo).

**Interfaces:**
- Produces:
  - `HorarioSemanalDetalle.publicar(Usuario, LocalDateTime)`, `despublicar()`, `registrarCambio(Usuario, LocalDateTime)` y `getPublicado()`.
  - `Empleado.getGestionaPropioRol()`.
  - `detalleRepository.countByHorarioSemanalIdAndPublicadoTrue(Integer)`.
  - `HorarioSemanalService.actualizarEstadoDerivado(HorarioSemanal)` (paquete-privado).

- [ ] **Step 1: Pruebas que fallan**
  - `todosLosDiasPublicadosMiraLaFila`: semana `borrador` con las filas de la solicitud `publicado=true` → `true`. Semana `activo` con una fila `publicado=false` → `false`.
  - `cambiarEstadoActivoPublicaTodasLasFilas`: tras `cambiarEstado(5,"activo")`, todas las filas quedan con `getPublicado() == true` y `getPublicadoPor() == usuario`.
  - `cambiarEstadoBorradorDespublicaTodas`.
  - `estadoDerivado`: una fila publicada → `activo`; ninguna → `borrador`; `historico` no cambia.
  - `miHorarioSoloFilasPublicadas`: la semana de hoy tiene 7 filas del empleado y solo 3 publicadas → el DTO trae 3 días no nulos.
  - Repositorio: con una semana nueva y dos filas del empleado 8 en fechas distintas, una publicada, `findPublicadosEntre` devuelve 1 y `findHorarioActivoEmpleadoEnFecha` solo encuentra la publicada.
- [ ] **Step 2:** Correr `./gradlew test --tests '*HorarioPublicado*'` → FALLA (compilación).
- [ ] **Step 3:** Implementar la migración, la entidad, el repositorio, el servicio y el reporte según la sección Files.
- [ ] **Step 4:** Correr `./gradlew test` completo → PASA, incluidos `contextLoads` y la migración V27.
- [ ] **Step 5: Commit** `feat: publicación del horario por fila (V27)`

### Task 2: VistaHorario en AlcanceService

**Files:**
- Modify: `service/AlcanceService.java`
  - Inyectar `ReglaAlcanceRepository` (cambia el constructor).
  - Nuevos `Set<String> rolesQueVe(String rol, Integer empleadoId)` (reglas VE del rol + excepciones VE AGREGA − QUITA) y `VistaHorario vistaHorario(Usuario u)`.
- Create: `service/VistaHorario.java`: `record VistaHorario(boolean admin, boolean gerencia, Integer empleadoId, String rol, boolean propioRol, Set<String> gestiona, Set<String> ve)` con:
  - `boolean edita(Empleado e)` = admin ∨ gestiona∋rol(e) ∨ (propioRol ∧ rol(e)=rol).
  - `boolean veBorrador(Empleado e)` = edita(e) ∨ admin ∨ gerencia.
  - `boolean vePublicado(Empleado e)` = veBorrador(e) ∨ e.id = empleadoId ∨ ve∋rol(e).
  - `boolean editaAlguno()` = admin ∨ !gestiona.isEmpty() ∨ propioRol.
  - `static VistaHorario sistema()`: todo permitido (procesos internos sin usuario).
- Modify tests: `AlcanceServiceTest`, `ResumenAsistenciaTest` y cualquier otra prueba que construya `AlcanceService` (constructor nuevo).
- Test: `src/test/java/com/example/ControlNGR/service/VistaHorarioTest.java`.

**Interfaces:**
- Consumes: `AlcanceService.rolesQueGestiona(Usuario)` y `Empleado.getGestionaPropioRol()` (Tarea 1).
- Produces: `AlcanceService.vistaHorario(Usuario)`, `AlcanceService.rolesQueVe(String, Integer)` y el record `VistaHorario` con los métodos de arriba.

- [ ] **Step 1: Pruebas que fallan**
  - `tecnicoVeSuAreaNoAlmacen`: reglas VE `tecnico→{tecnico,hd,noc,bo}`. Entonces `vePublicado(bo)` es true, `vePublicado(asistente)` es false, `veBorrador(noc)` es false y `edita(propio)` es false.
  - `excepcionVeAgregaYQuita`: con reglas `tecnico→{tecnico,hd,noc,bo}`, AGREGA `asistente` y QUITA `hd` → ve = {tecnico, noc, bo, asistente}.
  - `supervisorEditaTecnicoNoSupervisor`.
  - `propioRolEditaSuRolYASiMismo`: supervisor con `gestionaPropioRol=true` → `edita(otroSupervisor)` y `edita(siMismo)` son true, y `edita(jefe)` es false.
  - `gerenteVeTodoEnBorradorPeroNoEditaDirector`.
  - `adminEditaTodo`.
- [ ] **Step 2:** `./gradlew test --tests '*VistaHorario*' --tests '*AlcanceServiceTest*'` → FALLA.
- [ ] **Step 3:** Implementar. `vistaHorario` consulta la BD una sola vez por llamada.
- [ ] **Step 4:** `./gradlew test` → PASA.
- [ ] **Step 5: Commit** `feat: vista del horario según alcance (edita, ve borrador, ve publicado)`

### Task 3: Escribir y publicar por partes (backend)

**Files:**
- Modify: `service/HorarioSemanalService.java`
  - `HorarioSemanalResponseDTO publicarArea(Integer semanaId)` y `HorarioSemanalResponseDTO despublicarArea(Integer semanaId)` (usuario de `UsuarioActual`).
  - `validarDescansosParaPublicar` y `validarHorasParaPublicar` reciben `Set<Integer> empleadoIds`. `cambiarEstado` les pasa todos.
  - `publicarArea` hace, en orden:
    1. Marcar las filas.
    2. Llamar a `actualizarEstadoDerivado`.
    3. Publicar el evento `PUBLICADA` (igual que hoy).
    4. Si alguna persona publicada se editó solo gracias a la casilla "propio rol" (es de su mismo rol y su rol no está en `gestiona`): avisar con `AvisoEmpleadoService.avisar(emp, null, "Horario publicado", ...)` a los empleados activos de los roles de `reglaAprobacionRepository.rolesAprobadores(rol)`.
  - `actualizarDetalle`, `actualizarMultiplesDetalles` y `actualizarSemanaEmpleado` hacen dos cosas:
    - Validan `vista.edita(empleado)` de cada fila antes de cambiarla; si no, lanzan `AccesoDenegadoException` con el texto fijado.
    - Llaman a `registrarCambio(usuario, ahora)`.
  - `cambiarEstado` y `eliminarSemana`: solo `Roles.esAdmin ∨ Roles.esGerencia`; si no, `AccesoDenegadoException("Solo la gerencia cambia el estado de toda la semana: use Publicar mi área")`. `eliminarSemana` exige `countByHorarioSemanalIdAndPublicadoTrue == 0` (reemplaza la regla "solo borrador").
  - `generarSemana`: si ya existe una semana con esas fechas exactas, devuelve su DTO con `existente = true` y el aviso fijado, en lugar de lanzar el error. Con solapamiento parcial sigue el error de hoy.
- Modify: `dto/HorarioSemanalResponseDTO.java`: `boolean existente`.
- Modify: `controller/HorarioSemanalController.java`:
  - `POST /{id}/publicar` y `POST /{id}/despublicar`.
  - `generar` responde 200 si `existente` y 201 si no.
  - En cada `catch (RuntimeException)` se relanza `AccesoDenegadoException` para que `GlobalExceptionHandler` responda 403.
- Modify: `service/HorarioService.java` y `controller/HorarioController.java`: las escrituras del horario base con `empleadoId` validan `vista.edita(empleado)`. Esas rutas son `PUT /empleado/{id}/base`, `POST`, `PUT /empleado/{id}/dia/{d}`, `PUT /empleado/{id}/dias-multiples`, `POST /semana/{id}`, `PUT /{id}`, `DELETE /{id}` y `DELETE /empleado/{id}`; las que reciben el id del horario resuelven el empleado. Lo hacen con un método común `void validarPuedeEditar(Empleado e)` en `HorarioSemanalService`.
- Test: `src/test/java/com/example/ControlNGR/service/HorarioPublicarAreaTest.java`.
- Test: `HorarioSemanalBorradorTest` se adapta (controlador).

**Interfaces:**
- Consumes: `VistaHorario` (Tarea 2); `publicar`, `despublicar`, `registrarCambio` y `actualizarEstadoDerivado` (Tarea 1).
- Produces: `publicarArea(Integer)`, `despublicarArea(Integer)`, `validarPuedeEditar(Empleado)` y `HorarioSemanalResponseDTO.isExistente()`; endpoints `POST /api/horarios-semanales/{id}/publicar` y `/despublicar`.

- [ ] **Step 1: Pruebas que fallan**
  - `supervisorPublicaSoloSusFilas`: semana con técnico (8) y supervisor (3); el supervisor publica → la fila del técnico queda publicada y la del supervisor no.
  - `publicarValidaSoloSuArea`: un NOC fuera del alcance sin descanso no bloquea. Un técnico propio sin descanso → `IllegalStateException` con "falta el día de descanso de <técnico>".
  - `publicarSinFilasPropias` → el mensaje fijado.
  - `publicarDisparaEventoPublicada` (verifica `eventos.publishEvent` con tipo PUBLICADA).
  - `despublicarSoloDesdeHoy`: semana lunes a domingo con hoy = miércoles → lunes y martes siguen publicados y de miércoles a domingo no.
  - `editarFilaAjenaDa403`: el supervisor edita la fila del Jefe → `AccesoDenegadoException` con "No puede modificar el horario de …: no está a su cargo".
  - `editarRegistraQuienYCuando`: `modificadoPor == usuario` y `modificadoEn != null`.
  - `propioRolEditaYAvisa`: supervisor con casilla publica la fila de otro supervisor → `avisoEmpleado.avisar` se llama para el Jefe con el texto fijado. Sin casilla → 403.
  - `eliminarConFilasPublicadasFalla` y `eliminarSoloGerencia` (supervisor → 403).
  - `cambiarEstadoSoloGerencia`.
  - `generarSemanaExistenteDevuelveLaMisma`: `existente == true` y el aviso fijado.
  - `baseAjenaDa403`: `HorarioService.guardarHorarioBase` para un empleado fuera de alcance → `AccesoDenegadoException`.
- [ ] **Step 2:** `./gradlew test --tests '*HorarioPublicarArea*'` → FALLA.
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** `./gradlew test` → PASA.
- [ ] **Step 5: Commit** `feat: cada responsable edita y publica solo su área del horario`

### Task 4: Qué ve cada uno (backend)

**Files:**
- Modify: `service/HorarioSemanalService.java` `construirResponseDTO`
  - Calcula la `VistaHorario` una vez: con usuario actual, `alcanceService.vistaHorario(u)`; sin usuario, `VistaHorario.sistema()`.
  - Por persona: si `veBorrador`, entran todos sus días; si no, y si `vePublicado`, entran solo sus días publicados (si no tiene ninguno, no entra); en otro caso no entra.
  - Las estadísticas se calculan sobre lo visible.
- Modify: `dto/EmpleadoHorarioSemanalDTO.java`: `boolean editable` y `boolean publicado` (todos sus días visibles publicados).
- Modify: `dto/DetalleHorarioDiaDTO.java`: `Boolean publicado`.
- Modify: `dto/HorarioSemanalResponseDTO.java`:
  - `int porPublicar`: personas editables con algún día sin publicar.
  - `boolean puedeCambiarEstado`: admin o gerencia.
  - `boolean puedeEliminar`: admin o gerencia, y ninguna fila publicada.
- Modify: `controller/HorarioSemanalController.java`
  - `veBorradores()` pasa a `vista.editaAlguno() ∨ admin ∨ gerencia`. Con eso: quien no edita a nadie no ve semanas sin ninguna fila publicada (404 o filtradas de la lista, como hoy).
- Test: `src/test/java/com/example/ControlNGR/service/HorarioLecturaTest.java`.

**Interfaces:**
- Consumes: `AlcanceService.vistaHorario(Usuario)`, `VistaHorario.sistema()` y `editaAlguno()` (Tarea 2).
- Produces: los campos de DTO `editable`, `publicado` (empleado), `publicado` (día), `porPublicar`, `puedeCambiarEstado` y `puedeEliminar`. La Tarea 6 los lee con esos nombres.

- [ ] **Step 1: Pruebas que fallan**
  - `tecnicoVeSuFilaYLasQueVe`: semana con técnico propio (publicado), NOC (publicado), NOC2 (borrador), BO (publicado) y asistente (publicado). El técnico recibe [propio, NOC, BO], con `editable = false`.
  - `supervisorVeBorradoresDeSuLinea`: recibe los técnicos en borrador con `editable = true`. No recibe a otro supervisor.
  - `gerenteVeTodo`: recibe todas las filas, incluido el director.
  - `porPublicarCuentaSoloEditables`.
  - `sinUsuarioVeTodo` (procesos internos).
- [ ] **Step 2:** `./gradlew test --tests '*HorarioLectura*'` → FALLA.
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** `./gradlew test` → PASA.
- [ ] **Step 5: Commit** `feat: cada uno ve en el horario su fila y las de los roles con que trabaja`

### Task 5: Panel maestro (reglas "Ve", excepciones "Ve" y casilla "propio rol")

**Files:**
- Modify: `service/AlcanceAdminService.java`
  - `List<Map<String,Object>> propioRol()`: devuelve `{empleadoId, nombre, rol}` de los empleados activos con la casilla.
  - `void marcarPropioRol(Integer empleadoId, boolean valor)`: rechaza un empleado sin usuario o con rol admin, con `IllegalArgumentException("Solo un empleado con rol puede armar el horario de su propio rol")`.
- Modify: `controller/AdminController.java` (ya está bajo `/api/admin/**`, solo admin): `GET /api/admin/propio-rol` y `PUT /api/admin/propio-rol/{empleadoId}` con body `{valor: boolean}`.
- Frontend `src/app/services/admin.ts` e `interfaces/admin.ts`:
  - Volver a agregar `reglasAlcance('VE')`, `crearReglaAlcance(responsableId, aCargoId, 'VE')` y `eliminarReglaAlcance(id)` (endpoints existentes `/admin/reglas-alcance`).
  - `crearAlcanceEmpleado(..., permiso, efecto)` recibe `permiso`.
  - Agregar `propioRol()` y `marcarPropioRol(id, valor)`.
- Frontend `src/app/components/admin/secciones/roles.ts`:
  - **No se agrega otra sección** (decisión del usuario): la tabla "¿Quién está a cargo de quién?" pasa a tener la columna **Relación**, con las opciones "A cargo (aprueba y gestiona)" y "Solo ve el horario".
    - Al agregar: se eligen "Personal de", "Relación" y "Con". Con "A cargo" se llama al endpoint de `reglas-aprobacion` (como hoy); con "Solo ve el horario", a `reglas-alcance` con `'VE'`.
    - La lista une las dos fuentes, ordenadas por "Personal de". Cada fila muestra su relación con una insignia y se quita con el endpoint que le corresponde.
    - Ayuda agregada al texto actual: "Solo ve el horario: mira los turnos publicados, sin saldos, asistencia ni datos personales. Quien tiene a alguien a cargo ya ve su horario; cada uno ve siempre el suyo."
    - En el almacenamiento no cambia nada: las relaciones "A cargo" siguen en `reglas_aprobacion` y las de "Solo ve" en `reglas_alcance` (VE), para no tocar la lógica de aprobaciones.
  - En "Excepciones por persona", el mismo selector **Relación**: "A cargo" (`GESTIONA`) / "Solo ve el horario" (`VE`).
  - Sección **"Arman el horario de su propio rol"**: lista con quitar, más un selector de empleado y "Agregar". Ayuda: "Puede editar y publicar el horario de todos los de su mismo rol, incluido el suyo. No le permite aprobar solicitudes. Al publicar se avisa a su responsable."
- Test: `AlcanceAdminServiceTest`, con `marcarPropioRolGuarda` y `marcarPropioRolAdminFalla`.

**Interfaces:**
- Consumes: `Empleado.setGestionaPropioRol(Boolean)` (Tarea 1).
- Produces: `GET/PUT /api/admin/propio-rol`.

- [ ] **Step 1:** Pruebas de backend que fallan.
- [ ] **Step 2:** `./gradlew test --tests '*AlcanceAdminServiceTest*'` → FALLA.
- [ ] **Step 3:** Implementar el backend y el frontend.
- [ ] **Step 4:** `./gradlew test` → PASA; `npx ng build` → sin errores.
- [ ] **Step 5: Commit** en los dos repos: `feat: panel con reglas Ve y casilla de horario del propio rol`

### Task 6: Pantalla de Horarios por partes (frontend)

**Files:**
- Modify: `src/app/interfaces/` (horario): los campos de la Tarea 4 y `existente`.
- Modify: `src/app/services/horarios.ts`: `publicarArea(id)` y `despublicarArea(id)`.
- Modify: `src/app/components/horarios/horarios.ts` y `horarios.html`:
  - Quien `tienePermiso()` ve los botones **"Publicar mi área"** (primario, con el contador `porPublicar` cuando es mayor que 0) y **"Despublicar mi área"** en lugar del menú "Estado".
  - El menú "Estado" y el botón eliminar quedan solo si `puedeCambiarEstado`. Eliminar se habilita con `puedeEliminar`.
  - El aviso amarillo pasa a: "Tiene N colaborador(es) de su área sin publicar: el personal aún no ve esos turnos." (cuando `porPublicar > 0`).
  - En cada persona con `publicado = false`, la insignia "Sin publicar" junto al nombre.
  - Las celdas solo son clicables si `empleado.editable`; si no, se ven igual que hoy para el personal.
  - Se quita el filtro `esRolBasico` (ahora filtra el servidor).
  - Al crear o copiar, si `existente`, se avisa con `notification.info` y se selecciona esa semana.
- Prueba de interfaz con Playwright en la Tarea 7.

**Interfaces:**
- Consumes: `POST /{id}/publicar` y `/despublicar` (Tarea 3); los campos de DTO de la Tarea 4.

- [ ] **Step 1:** Implementar.
- [ ] **Step 2:** `npx ng build` → sin errores.
- [ ] **Step 3: Commit** (frontend) `feat: horarios publicados por área`

### Task 7: Verificación de punta a punta y despliegue

**Files:**
- Create: `/tmp/claude-0/s/015636929801/scratchpad/qa/horario_partes_e2e.py` y `horario_partes_ui.py`. Usan `lib.py`; para los datos se crea una semana futura en la BD de prueba.

- [ ] **Step 1: e2e (API)**
  - Migración: las filas de semanas activas quedaron con `publicado=1` (conteo por SQL antes y después de V27).
  - Joel (supervisor) publica su área: Eli queda publicada y la fila del Jefe no. Editar la fila del Jefe → 403.
  - Reglas VE sembradas: `tecnico`, `hd`, `noc` y `bo` ven a los cuatro (consulta SQL).
  - Eli (técnico) solo ve las filas publicadas de técnico, HD, NOC y BO, más la suya; no ve asistentes.
  - El Jefe ve en borrador a Joel y a Eli. El Gerente ve todo.
  - Supervisor con la casilla (activada por el panel): edita y publica a otro supervisor, y aparece un aviso para el Jefe en `avisos_empleado`.
  - Reserva de compensación: queda aprobada al publicar la fila de esa persona.
  - Despublicar en una semana en curso: los días pasados siguen con `publicado=1`.
  - Eliminar: el supervisor → 403; el admin con filas publicadas → 400; el admin sin filas publicadas → 200.
  - Asistencia: marcar con fila publicada usa el turno semanal; con la fila en borrador usa el horario base.
- [ ] **Step 2: UI.**
  - El supervisor ve "Publicar mi área (N)" y la insignia "Sin publicar".
  - El técnico no ve el menú "Estado" ni filas de asistentes, pero sí las de BO publicadas.
  - En la tabla "¿Quién está a cargo de quién?" se agrega y se quita una fila "Solo ve el horario", y se ve la sección "Arman el horario de su propio rol".
  - No hay errores JS.
- [ ] **Step 3:**
  - Suite completa y `npx ng build`.
  - Restaurar la BD de prueba (`qa_db_antes.sql` + `DROP TABLE IF EXISTS alcance_empleado, reglas_alcance; DELETE FROM flyway_schema_history WHERE version IN ('25','26','27');`).
  - Quitar el symlink de `node_modules`.
  - Hacer push de los dos repos.
- [ ] **Step 4:** Pasos de actualización para el usuario, con respaldo previo por V27.
