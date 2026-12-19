package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.*;
import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class HorarioSemanalService {

    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(HorarioSemanalService.class);

    @Autowired
    private HorarioSemanalRepository horarioSemanalRepository;

    @Autowired
    private HorarioSemanalDetalleRepository detalleRepository;

    @Autowired
    private HorarioRepository horarioRepository;

    @Autowired
    private EmpleadoRepository empleadoRepository;

    @Autowired
    private SolicitudRepository solicitudRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private FuncionTurnoService funcionTurnoService;

    @Autowired
    private DiaFeriadoRepository diaFeriadoRepository;

    @Autowired
    private AprobacionAutomaticaRepository aprobacionAutomaticaRepository;

    @Autowired
    private org.springframework.context.ApplicationEventPublisher eventos;

    @Autowired
    private com.example.ControlNGR.security.UsuarioActual usuarioActual;

    @Autowired
    private AlcanceService alcanceService;

    @Autowired
    private ReglaAprobacionRepository reglaAprobacionRepository;

    @Autowired
    private AvisoEmpleadoService avisoEmpleadoService;

    private static final java.time.ZoneId LIMA = java.time.ZoneId.of("America/Lima");

    private static final DateTimeFormatter DDMM = DateTimeFormatter.ofPattern("dd/MM");

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    /** Día creado sin horario base (la persona aún no lo tenía): se completa al registrarlo. */
    public static final String ORIGEN_SIN_HORARIO_BASE = "sin_horario_base";

    /** Tipos de día que forman parte del patrón semanal y se copian a la semana siguiente;
     *  los demás (vacaciones, descanso médico, licencia, permiso, compensado) son puntuales. */
    private static final Set<String> TIPOS_DIA_COPIABLES = Set.of("normal", "descanso");

    // ==================== CREAR SEMANA ====================

    @Transactional
    public HorarioSemanalResponseDTO generarSemana(HorarioSemanalRequestDTO request) {
        logger.info("Iniciando generación de semana: {} a {}", request.getFechaInicio(), request.getFechaFin());

        validarFechas(request.getFechaInicio(), request.getFechaFin());
        logger.debug("Fechas validadas correctamente");

        // Verificar que no exista una semana con las mismas fechas
        Optional<HorarioSemanal> existente = horarioSemanalRepository
                .findByFechaInicioAndFechaFin(request.getFechaInicio(), request.getFechaFin());
        if (existente.isPresent()) {
            // Cada responsable arma su parte en la misma semana: si ya existe, se abre la existente
            HorarioSemanalResponseDTO dto = construirResponseDTO(existente.get());
            dto.setExistente(true);
            dto.getAvisos().add("La semana ya existía: se abrió la existente.");
            return dto;
        }
        logger.debug("No existe semana duplicada");

        // Verificar solapamiento con otras semanas
        List<HorarioSemanal> solapadas = horarioSemanalRepository
                .findSemanasSolapadas(request.getFechaInicio(), request.getFechaFin());
        if (!solapadas.isEmpty()) {
            throw new RuntimeException("Las fechas se solapan con otra semana existente: " +
                    solapadas.get(0).getNombre());
        }
        logger.debug("No hay solapamiento con otras semanas");

        // El creador es opcional: el administrador del sistema no es empleado
        Empleado creadoPor = request.getCreadoPorId() == null ? null
                : empleadoRepository.findById(request.getCreadoPorId())
                    .orElseThrow(() -> new RuntimeException("Empleado creador no encontrado con ID: " + request.getCreadoPorId()));

        // Crear la semana
        HorarioSemanal semana = new HorarioSemanal(request.getFechaInicio(), request.getFechaFin(), creadoPor);
        logger.debug("Objeto semana creado");

        // Si hay una semana de origen para copiar
        int agregados = 0;
        if (request.getCopiarDeId() != null) {
            logger.info("Copiando de semana origen ID: {}", request.getCopiarDeId());
            HorarioSemanal semanaOrigen = horarioSemanalRepository.findById(request.getCopiarDeId())
                    .orElseThrow(() -> new RuntimeException("Semana de origen no encontrada"));
            semana = horarioSemanalRepository.save(semana);
            logger.debug("Semana guardada con ID: {}", semana.getId());
            agregados = copiarDetallesDeSemana(semanaOrigen, semana);
        } else {
            logger.info("Generando desde horario base");
            semana = horarioSemanalRepository.save(semana);
            logger.debug("Semana guardada con ID: {}", semana.getId());
            generarDetallesDesdeHorarioBase(semana);
        }

        // Aplicar solicitudes aprobadas que caigan en este rango
        logger.debug("Aplicando solicitudes aprobadas...");
        aplicarSolicitudesAprobadas(semana);

        // Al confirmarse: se reservan, por orden de llegada, las compensaciones en espera de estas fechas
        eventos.publishEvent(new HorarioSemanalEvento(HorarioSemanalEvento.Tipo.CREADA, semana.getId(),
                semana.getFechaInicio(), semana.getFechaFin(), List.of()));

        logger.info("Construyendo response DTO...");
        HorarioSemanalResponseDTO response = construirResponseDTO(semana);
        response.setColaboradoresAgregados(agregados);
        logger.info("Semana generada exitosamente con ID: {}", response.getId());
        return response;
    }

    @Transactional
    public HorarioSemanalResponseDTO copiarSemana(Integer semanaOrigenId, LocalDate nuevaFechaInicio) {
        HorarioSemanal semanaOrigen = horarioSemanalRepository.findById(semanaOrigenId)
                .orElseThrow(() -> new RuntimeException("Semana de origen no encontrada"));

        // Calcular fecha fin (7 días después)
        LocalDate nuevaFechaFin = nuevaFechaInicio.plusDays(6);

        HorarioSemanalRequestDTO request = new HorarioSemanalRequestDTO();
        request.setFechaInicio(nuevaFechaInicio);
        request.setFechaFin(nuevaFechaFin);
        request.setCreadoPorId(semanaOrigen.getCreadoPor() != null ? semanaOrigen.getCreadoPor().getId() : null);
        request.setCopiarDeId(semanaOrigenId);

        return generarSemana(request);
    }

    // ==================== GENERAR DETALLES ====================

    private void generarDetallesDesdeHorarioBase(HorarioSemanal semana) {
        // Obtener empleados activos (sin admin)
        List<Empleado> empleados = empleadoRepository.findEmpleadosConHorario();

        if (empleados.isEmpty()) {
            throw new RuntimeException("No hay empleados activos para generar horarios. " +
                    "Asegúrese de que existan empleados con rol diferente a 'admin' y estado activo.");
        }

        LocalDate fecha = semana.getFechaInicio();
        while (!fecha.isAfter(semana.getFechaFin())) {
            for (Empleado empleado : empleados) {
                HorarioSemanalDetalle detalle = new HorarioSemanalDetalle(semana, empleado, fecha);

                completarDesdeHorarioBase(detalle);
                detalleRepository.save(detalle);
            }

            fecha = fecha.plusDays(1);
        }
    }

    /**
     * Copia los turnos de la semana origen al personal activo con horario. Se empareja por día de la
     * semana (lunes con lunes). Quien no estaba en la semana origen (ingreso nuevo, reactivado o que
     * cambió a un rol con horario) entra con su horario base, igual que los días puntuales del origen
     * (vacaciones, permisos...), que no se repiten. Devuelve cuántos colaboradores se agregaron así.
     */
    private int copiarDetallesDeSemana(HorarioSemanal origen, HorarioSemanal destino) {
        Map<Integer, Map<DayOfWeek, HorarioSemanalDetalle>> origenPorEmpleado = new HashMap<>();
        for (HorarioSemanalDetalle d : detalleRepository.findByHorarioSemanalIdOrdenado(origen.getId())) {
            origenPorEmpleado.computeIfAbsent(d.getEmpleado().getId(), k -> new EnumMap<>(DayOfWeek.class))
                    .put(d.getFecha().getDayOfWeek(), d);
        }

        int agregados = 0;
        for (Empleado empleado : empleadoRepository.findEmpleadosConHorario()) {
            Map<DayOfWeek, HorarioSemanalDetalle> turnos = origenPorEmpleado.getOrDefault(empleado.getId(), Map.of());
            if (turnos.isEmpty()) {
                agregados++;
            }
            for (LocalDate fecha = destino.getFechaInicio(); !fecha.isAfter(destino.getFechaFin()); fecha = fecha.plusDays(1)) {
                HorarioSemanalDetalle nuevoDetalle = new HorarioSemanalDetalle(destino, empleado, fecha);
                HorarioSemanalDetalle detalleOrigen = turnos.get(fecha.getDayOfWeek());
                if (esCopiable(detalleOrigen)) {
                    nuevoDetalle.setHoraEntrada(detalleOrigen.getHoraEntrada());
                    nuevoDetalle.setHoraSalida(detalleOrigen.getHoraSalida());
                    nuevoDetalle.setHoraAlmuerzoInicio(detalleOrigen.getHoraAlmuerzoInicio());
                    nuevoDetalle.setHoraAlmuerzoFin(detalleOrigen.getHoraAlmuerzoFin());
                    nuevoDetalle.setTipoDia(detalleOrigen.getTipoDia());
                    nuevoDetalle.setTurno(detalleOrigen.getTurno());
                    nuevoDetalle.setFunciones(detalleOrigen.getFunciones());
                    nuevoDetalle.setOrigenTipoDia("manual");
                } else {
                    completarDesdeHorarioBase(nuevoDetalle);
                }
                detalleRepository.save(nuevoDetalle);
            }
        }
        if (agregados > 0) {
            logger.info("{}: {} colaborador(es) que no estaban en la semana origen entraron con su horario base",
                    destino.getNombre(), agregados);
        }
        return agregados;
    }

    /** Un día del origen se copia si es parte del patrón semanal: ni de una solicitud ni pendiente de horario base. */
    static boolean esCopiable(HorarioSemanalDetalle detalle) {
        return detalle != null
                && !detalle.esDeSolicitud()
                && !ORIGEN_SIN_HORARIO_BASE.equals(detalle.getOrigenTipoDia())
                && TIPOS_DIA_COPIABLES.contains(detalle.getTipoDia() == null ? "normal" : detalle.getTipoDia());
    }

    /** Llena el día con el horario base de la persona; si aún no lo tiene, queda pendiente de completar. */
    private void completarDesdeHorarioBase(HorarioSemanalDetalle detalle) {
        Optional<Horario> base = horarioRepository.findByEmpleadoIdAndDiaSemana(
                detalle.getEmpleado().getId(), detalle.getDiaSemana()).filter(h -> h.vigenteEn(detalle.getFecha()));
        if (base.isPresent()) {
            detalle.copiarDesdeHorarioBase(base.get());
        } else {
            detalle.setTipoDia("normal");
            detalle.setOrigenTipoDia(ORIGEN_SIN_HORARIO_BASE);
        }
    }

    // ==================== INCORPORAR PERSONAL A SEMANAS YA CREADAS ====================

    /**
     * Agrega al empleado (ingreso nuevo, reactivado o con un rol que ahora tiene horario) a la semana
     * vigente y a las futuras, desde hoy y con su horario base. Los días pasados no se tocan.
     * Devuelve los días agregados.
     */
    @Transactional
    public int incorporarEmpleado(Empleado empleado) {
        if (empleado == null || !empleado.estaHabilitado() || !empleado.tieneHorario()) {
            return 0;
        }
        return incorporar(List.of(empleado), LocalDate.now());
    }

    /** Al reactivar un departamento: su personal con horario vuelve desde hoy a la semana vigente y las futuras.
     *  Devuelve cuántos colaboradores se agregaron. */
    @Transactional
    public int incorporarDepartamento(Integer departamentoId) {
        List<Empleado> personal = empleadoRepository.findEmpleadosConHorario().stream()
                .filter(e -> departamentoId.equals(e.getDepartamentoId())).toList();
        if (personal.isEmpty()) return 0;
        Set<Integer> agregados = new HashSet<>();
        int dias = incorporar(personal, LocalDate.now(), agregados);
        logger.info("Departamento {} reactivado: {} colaborador(es) y {} día(s) agregados a los horarios",
                departamentoId, agregados.size(), dias);
        return agregados.size();
    }

    /** Agrega a todo el personal activo con horario que falte en la semana vigente y las futuras. */
    @Transactional
    public int incorporarFaltantes() {
        return incorporar(empleadoRepository.findEmpleadosConHorario(), LocalDate.now());
    }

    int incorporar(List<Empleado> empleados, LocalDate hoy) {
        return incorporar(empleados, hoy, new HashSet<>());
    }

    /** Igual que incorporar; deja en {@code agregados} a quienes se sumó al menos un día. */
    int incorporar(List<Empleado> empleados, LocalDate hoy, Set<Integer> agregados) {
        int total = 0;
        for (HorarioSemanal semana : horarioSemanalRepository.findNoTerminadasDesde(hoy)) {
            LocalDate desde = semana.getFechaInicio().isAfter(hoy) ? semana.getFechaInicio() : hoy;
            Set<String> existentes = new HashSet<>();
            for (Object[] fila : detalleRepository.findEmpleadoYFechaDesde(semana.getId(), desde)) {
                existentes.add(fila[0] + "|" + fila[1]);
            }
            Set<Integer> incorporados = new HashSet<>();
            for (Empleado empleado : empleados) {
                for (LocalDate fecha = desde; !fecha.isAfter(semana.getFechaFin()); fecha = fecha.plusDays(1)) {
                    if (existentes.contains(empleado.getId() + "|" + fecha)) continue;
                    HorarioSemanalDetalle detalle = new HorarioSemanalDetalle(semana, empleado, fecha);
                    completarDesdeHorarioBase(detalle);
                    detalleRepository.save(detalle);
                    incorporados.add(empleado.getId());
                    total++;
                }
            }
            agregados.addAll(incorporados);
            if (!incorporados.isEmpty()) {
                // Solicitudes aprobadas que ya tuvieran en esas fechas (p. ej. al reactivar a alguien)
                for (Solicitud solicitud : solicitudRepository.findSolicitudesAprobadasEnRango(desde, semana.getFechaFin())) {
                    if (incorporados.contains(solicitud.getEmpleado().getId())) {
                        aplicarSolicitudASemana(solicitud, semana);
                    }
                }
                logger.info("{}: se agregaron {} colaborador(es) con su horario base desde {}",
                        semana.getNombre(), incorporados.size(), desde);
            }
        }
        return total;
    }

    /**
     * Cuando se registra o cambia el horario base de alguien, completa sus días de hoy en adelante
     * que se crearon sin horario base. Los días que el jefe ya editó no se tocan.
     */
    @Transactional
    public void completarDiasSinHorarioBase(Integer empleadoId) {
        List<HorarioSemanalDetalle> pendientes = detalleRepository
                .findByEmpleadoIdAndFechaGreaterThanEqualAndOrigenTipoDia(empleadoId, LocalDate.now(), ORIGEN_SIN_HORARIO_BASE);
        for (HorarioSemanalDetalle detalle : pendientes) {
            completarDesdeHorarioBase(detalle);
            detalleRepository.save(detalle);
        }
    }

    /** Al iniciar y cada día a las 00:20 (hora de Lima): nadie con horario queda fuera de las semanas creadas. */
    @EventListener(ApplicationReadyEvent.class)
    public void alIniciar() {
        sincronizarPersonal();
    }

    @Scheduled(cron = "0 20 0 * * *", zone = "America/Lima")
    public void programado() {
        sincronizarPersonal();
    }

    private void sincronizarPersonal() {
        try {
            // Llamada interna: se abre la transaccion explicitamente (el proxy de @Transactional no aplica)
            new TransactionTemplate(transactionManager).execute(status -> incorporarFaltantes());
        } catch (Exception e) {
            logger.error("Error al agregar personal a las semanas de horario: {}", e.getMessage(), e);
        }
    }

    // ==================== APLICAR SOLICITUDES ====================

    public void aplicarSolicitudesAprobadas(HorarioSemanal semana) {
        try {
            // Buscar solicitudes aprobadas que caigan en el rango de la semana
            List<Solicitud> solicitudes = solicitudRepository.findSolicitudesAprobadasEnRango(
                    semana.getFechaInicio(), semana.getFechaFin());

            if (solicitudes != null && !solicitudes.isEmpty()) {
                for (Solicitud solicitud : solicitudes) {
                    aplicarSolicitudASemana(solicitud, semana);
                }
            }
        } catch (Exception e) {
            // Log pero no falla - las solicitudes son opcionales
            logger.warn("Error aplicando solicitudes aprobadas: {}", e.getMessage());
        }
    }

    @Transactional
    public void aplicarSolicitudAprobada(Solicitud solicitud) {
        if (!"aprobado".equalsIgnoreCase(solicitud.getEstado())) {
            return;
        }

        // Buscar todas las semanas que se solapan con la solicitud
        List<HorarioSemanal> semanas = horarioSemanalRepository
                .findSemanasSolapadas(solicitud.getFechaInicio(), solicitud.getFechaFin());

        for (HorarioSemanal semana : semanas) {
            aplicarSolicitudASemana(solicitud, semana);
        }
    }

    private void aplicarSolicitudASemana(Solicitud solicitud, HorarioSemanal semana) {
        Integer empleadoId = solicitud.getEmpleado().getId();

        // Iterar por cada día de la solicitud dentro del rango de la semana
        LocalDate fecha = solicitud.getFechaInicio();
        while (!fecha.isAfter(solicitud.getFechaFin())) {
            // Solo si la fecha está dentro de la semana
            if (!fecha.isBefore(semana.getFechaInicio()) && !fecha.isAfter(semana.getFechaFin())) {
                Optional<HorarioSemanalDetalle> detalleOpt = detalleRepository
                        .findByEmpleadoIdAndFecha(empleadoId, fecha);

                if (detalleOpt.isPresent()) {
                    HorarioSemanalDetalle detalle = detalleOpt.get();
                    detalle.marcarPorSolicitud(solicitud);
                    detalleRepository.save(detalle);
                }
            }
            fecha = fecha.plusDays(1);
        }
    }

    @Transactional
    public void revertirSolicitud(Integer solicitudId) {
        List<HorarioSemanalDetalle> detalles = detalleRepository.findBySolicitudRefId(solicitudId);

        for (HorarioSemanalDetalle detalle : detalles) {
            // Restaurar desde horario base
            String diaSemana = detalle.getDiaSemana();
            Optional<Horario> horarioBase = horarioRepository
                    .findByEmpleadoIdAndDiaSemana(detalle.getEmpleado().getId(), diaSemana);

            detalle.revertirSolicitud();

            if (horarioBase.isPresent()) {
                detalle.copiarDesdeHorarioBase(horarioBase.get());
            }

            detalleRepository.save(detalle);
        }
    }

    // ==================== CONSULTAS ====================

    @Transactional(readOnly = true)
    public List<HorarioSemanalResponseDTO> obtenerTodas() {
        logger.info("Obteniendo todas las semanas de horarios");
        try {
            List<HorarioSemanal> semanas = horarioSemanalRepository.findAllByOrderByFechaInicioDesc();
            logger.info("Se encontraron {} semanas en la base de datos", semanas.size());

            if (semanas.isEmpty()) {
                return new ArrayList<>();
            }

            List<HorarioSemanalResponseDTO> result = new ArrayList<>();
            for (HorarioSemanal semana : semanas) {
                try {
                    result.add(construirResponseDTO(semana));
                } catch (Exception e) {
                    logger.error("Error al construir DTO para semana ID {}: {}", semana.getId(), e.getMessage());
                }
            }
            return result;
        } catch (Exception e) {
            logger.error("Error al obtener semanas: {}", e.getMessage(), e);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public HorarioSemanalResponseDTO obtenerPorId(Integer id) {
        HorarioSemanal semana = horarioSemanalRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Horario semanal no encontrado"));
        return construirResponseDTO(semana);
    }

    @Transactional(readOnly = true)
    public HorarioSemanalResponseDTO obtenerVigente() {
        LocalDate hoy = LocalDate.now();
        Optional<HorarioSemanal> semana = horarioSemanalRepository.findActivoByFechaContenida(hoy);

        if (semana.isPresent()) {
            return construirResponseDTO(semana.get());
        }

        // Si no hay activa, buscar cualquiera que contenga hoy
        semana = horarioSemanalRepository.findByFechaContenida(hoy);
        if (semana.isPresent()) {
            return construirResponseDTO(semana.get());
        }

        throw new RuntimeException("No hay horario semanal para la fecha actual");
    }

    @Transactional(readOnly = true)
    public HorarioSemanalResponseDTO obtenerPorFecha(LocalDate fecha) {
        Optional<HorarioSemanal> semana = horarioSemanalRepository.findByFechaContenida(fecha);
        if (semana.isPresent()) {
            return construirResponseDTO(semana.get());
        }
        throw new RuntimeException("No hay horario semanal para la fecha: " + fecha);
    }

    /**
     * Obtener el horario de un empleado desde la semana activa actual.
     * Retorna un HorarioSemanalDTO con las claves por día de semana (lunes, martes, etc.)
     * para ser compatible con el formato que usa el dashboard.
     */
    @Transactional(readOnly = true)
    public HorarioSemanalDTO obtenerMiHorarioVigente(Integer empleadoId) {
        LocalDate hoy = LocalDate.now();
        Optional<HorarioSemanal> semanaOpt = horarioSemanalRepository.findByFechaContenida(hoy);

        if (!semanaOpt.isPresent()) {
            return null;
        }

        // Solo los días ya publicados de la persona
        List<HorarioSemanalDetalle> detalles = detalleRepository
                .findByHorarioSemanalIdAndEmpleadoId(semanaOpt.get().getId(), empleadoId)
                .stream().filter(d -> Boolean.TRUE.equals(d.getPublicado())).toList();
        if (detalles.isEmpty()) {
            return null;
        }

        Empleado empleado = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> new RuntimeException("Empleado no encontrado"));

        HorarioSemanalDTO dto = new HorarioSemanalDTO(
                empleado.getId(), empleado.getNombre(), empleado.getRol(), empleado.getCargo());

        Map<String, HorarioSemanalDTO.HorarioDiaDTO> horariosSemana = new java.util.HashMap<>();
        for (String dia : java.util.Arrays.asList("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")) {
            horariosSemana.put(dia, null);
        }

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        for (HorarioSemanalDetalle det : detalles) {
            String dia = det.getDiaSemana() != null ? det.getDiaSemana().toLowerCase() : traducirDia(det.getFecha().getDayOfWeek().toString().toLowerCase());
            if (horariosSemana.containsKey(dia)) {
                horariosSemana.put(dia, new HorarioSemanalDTO.HorarioDiaDTO(
                        det.getId(),
                        det.getHoraEntrada() != null ? det.getHoraEntrada().format(fmt) : null,
                        det.getHoraSalida() != null ? det.getHoraSalida().format(fmt) : null,
                        det.getHoraAlmuerzoInicio() != null ? det.getHoraAlmuerzoInicio().format(fmt) : null,
                        det.getHoraAlmuerzoFin() != null ? det.getHoraAlmuerzoFin().format(fmt) : null,
                        det.getTipoDia(),
                        det.getTurno()
                ));
            }
        }

        dto.setHorariosSemana(horariosSemana);
        return dto;
    }

    // ==================== ACTUALIZAR ====================

    @Transactional
    public HorarioSemanalResponseDTO actualizarMultiplesDetalles(List<Integer> detalleIds, DetalleHorarioDiaDTO datos) {
        logger.info("Actualizando {} detalles con los mismos datos", detalleIds.size());

        HorarioSemanal semana = null;
        Set<Integer> empleados = new HashSet<>();
        List<String> omitidos = new ArrayList<>();
        // Quiénes tenían su descanso antes de editar (no pueden perderlo)
        Set<Integer> teniaDescanso = new HashSet<>();
        VistaHorario vista = vista();
        for (HorarioSemanalDetalle d : detalleRepository.findAllById(detalleIds)) {
            validarPuedeEditar(vista, d.getEmpleado());
            teniaDescanso.addAll(conDescanso(d.getHorarioSemanal().getId(), List.of(d.getEmpleado().getId())));
        }

        for (Integer detalleId : detalleIds) {
            HorarioSemanalDetalle detalle = detalleRepository.findById(detalleId)
                    .orElseThrow(() -> new RuntimeException("Detalle no encontrado con ID: " + detalleId));

            // Solo actualizar si no viene de una solicitud aprobada o reservada
            if (detalle.esDeSolicitud()) {
                logger.warn("Saltando detalle ID {} - viene de una solicitud ({})", detalleId, detalle.getOrigenTipoDia());
                if (detalle.esReserva()) omitidos.add(mensajeReserva(detalle));
                continue;
            }

            if (semana == null) {
                semana = detalle.getHorarioSemanal();
            }

            validarPuedeEditar(vista, detalle.getEmpleado());
            aplicarDatosADetalle(detalle, datos);
            validarDescansoFeriado(detalle);
            detalle.setOrigenTipoDia("manual");
            registrarCambio(detalle);
            detalleRepository.save(detalle);
            empleados.add(detalle.getEmpleado().getId());
        }

        if (semana == null) {
            throw new RuntimeException(omitidos.isEmpty() ? "No se pudo actualizar ningún día" : String.join(" ", omitidos));
        }

        validarDescansos(semana, empleados);
        List<String> sinDescanso = revisarFaltaDescanso(semana, empleados, teniaDescanso);
        HorarioSemanalResponseDTO dto = construirResponseDTO(semana);
        dto.getAvisos().addAll(omitidos);
        dto.getAvisos().addAll(sinDescanso);
        dto.getAvisos().addAll(avisosCobertura(semana, empleados));
        return dto;
    }

    /**
     * Arma la semana de una persona en un paso: cada día con su turno (o de descanso). Los días asignados por
     * una solicitud aprobada no se tocan. La semana no puede quedar con más de un día de descanso.
     */
    @Transactional
    public HorarioSemanalResponseDTO actualizarSemanaEmpleado(Integer semanaId, Integer empleadoId, TurnoSemanaDTO turnos) {
        HorarioSemanal semana = horarioSemanalRepository.findById(semanaId)
                .orElseThrow(() -> new RuntimeException("Horario semanal no encontrado"));
        Map<String, HorarioSemanalDetalle> porFecha = new HashMap<>();
        for (HorarioSemanalDetalle d : detalleRepository.findByHorarioSemanalIdAndEmpleadoId(semanaId, empleadoId)) {
            porFecha.put(d.getFecha().toString(), d);
        }
        // Solo quien edita el horario de la persona arma su semana
        if (!porFecha.isEmpty()) validarPuedeEditar(porFecha.values().iterator().next().getEmpleado());
        turnos.validar();
        int actualizados = 0;
        List<String> omitidos = new ArrayList<>();
        for (TurnoSemanaDTO.Dia dia : turnos.dias()) {
            HorarioSemanalDetalle detalle = porFecha.get(dia.clave());
            if (detalle == null) {
                throw new IllegalArgumentException("El día " + dia.clave() + " no pertenece a la semana de este colaborador");
            }
            if (detalle.esDeSolicitud()) {
                // Los días reservados se respetan: no se les asigna turno
                if (detalle.esReserva() && dia.esLaboral()) omitidos.add(mensajeReserva(detalle));
                continue;
            }
            aplicarTurno(detalle, dia);
            validarDescansoFeriado(detalle);
            registrarCambio(detalle);
            detalleRepository.save(detalle);
            actualizados++;
        }
        if (actualizados == 0) {
            throw new IllegalArgumentException("No hay días que se puedan modificar (los días por solicitud aprobada o reservada no se cambian)");
        }
        validarDescansos(porFecha.values());
        if (faltaDescanso(porFecha.values())) {
            throw new IllegalArgumentException(TurnoSemanaDTO.mensajeFaltaDescanso(porFecha.values().iterator().next().getEmpleado().getNombre()));
        }
        HorarioSemanalResponseDTO dto = construirResponseDTO(semana);
        dto.getAvisos().addAll(omitidos);
        dto.getAvisos().addAll(avisosCobertura(semana, List.of(empleadoId)));
        return dto;
    }

    private static String mensajeReserva(HorarioSemanalDetalle detalle) {
        Solicitud s = detalle.getSolicitudRef();
        return "El " + detalle.getFecha().format(DDMM) + " de " + detalle.getEmpleado().getNombre()
                + " está reservado para su compensación" + (s != null ? " (solicitud #" + s.getId() + ")" : "")
                + ": no se le asigna turno.";
    }

    private void aplicarTurno(HorarioSemanalDetalle detalle, TurnoSemanaDTO.Dia dia) {
        detalle.setTipoDia(dia.tipoDia());
        detalle.setOrigenTipoDia("manual");
        if (dia.esLaboral()) {
            detalle.setTurno(dia.turnoNormalizado());
            detalle.setHoraEntrada(dia.horaEntrada());
            detalle.setHoraSalida(dia.horaSalida());
            detalle.setHoraAlmuerzoInicio(dia.almuerzoInicio());
            detalle.setHoraAlmuerzoFin(dia.almuerzoFin());
            detalle.setFunciones(funcionTurnoService.normalizar(dia.funciones(), detalle.getFunciones()));
        } else {
            detalle.setTurno(null);
            detalle.setHoraEntrada(null);
            detalle.setHoraSalida(null);
            detalle.setHoraAlmuerzoInicio(null);
            detalle.setHoraAlmuerzoFin(null);
            detalle.setFunciones(null);
        }
    }

    /** "Descanso feriado" solo en una fecha registrada como feriado (Panel admin → Feriados). */
    private void validarDescansoFeriado(HorarioSemanalDetalle detalle) {
        if (TurnoSemanaDTO.DESCANSO_FERIADO.equals(detalle.getTipoDia())
                && diaFeriadoRepository.findByFechaAndActivoTrue(detalle.getFecha()).isEmpty()) {
            throw new IllegalArgumentException("El " + detalle.getFecha().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    + " no es feriado: \"Descanso feriado\" solo se usa en los feriados registrados (Panel admin → Feriados)."
                    + " Si descansa a cambio de un feriado trabajado, registre una solicitud de compensación.");
        }
    }

    /** Feriados activos dentro de la semana: fecha → descripción. */
    private Map<String, String> feriadosDe(HorarioSemanal semana) {
        Map<String, String> feriados = new LinkedHashMap<>();
        for (DiaFeriado f : diaFeriadoRepository.findByFechaBetweenAndActivoTrueOrderByFechaAsc(semana.getFechaInicio(), semana.getFechaFin())) {
            feriados.put(f.getFecha().toString(), f.getDescripcion());
        }
        return feriados;
    }

    /** Una persona no puede tener más de un día de descanso en la semana (vacaciones, permisos... no cuentan). */
    static void validarDescansos(Collection<HorarioSemanalDetalle> diasDeLaPersona) {
        long descansos = diasDeLaPersona.stream().filter(d -> TurnoSemanaDTO.DESCANSO.equals(d.getTipoDia())).count();
        if (descansos > TurnoSemanaDTO.MAX_DESCANSOS) {
            String nombre = diasDeLaPersona.iterator().next().getEmpleado().getNombre();
            throw new IllegalArgumentException(TurnoSemanaDTO.mensajeDescansos(nombre, descansos));
        }
    }

    /** Tras editar días sueltos: revisa los descansos de cada persona afectada en su semana. */
    private void validarDescansos(HorarioSemanal semana, Collection<Integer> empleadoIds) {
        for (Integer empleadoId : new HashSet<>(empleadoIds)) {
            validarDescansos(detalleRepository.findByHorarioSemanalIdAndEmpleadoId(semana.getId(), empleadoId));
        }
    }

    /** A la persona le falta su día de descanso en la semana (ver {@link TurnoSemanaDTO#faltaDescanso}). */
    static boolean faltaDescanso(Collection<HorarioSemanalDetalle> diasDeLaPersona) {
        return TurnoSemanaDTO.faltaDescanso(diasDeLaPersona.stream().map(HorarioSemanalDetalle::getTipoDia).toList());
    }

    /** Quiénes de estas personas tienen hoy su descanso (o están exentos) en la semana, antes de editar días sueltos. */
    private Set<Integer> conDescanso(Integer semanaId, Collection<Integer> empleadoIds) {
        Set<Integer> con = new HashSet<>();
        for (Integer empleadoId : new HashSet<>(empleadoIds)) {
            if (!faltaDescanso(detalleRepository.findByHorarioSemanalIdAndEmpleadoId(semanaId, empleadoId))) con.add(empleadoId);
        }
        return con;
    }

    /**
     * Tras editar días sueltos: nadie puede perder su día de descanso (se mueve en el editor de su semana, que
     * cambia todos sus días a la vez). A quien aún no lo tiene (semana recién creada) solo se le avisa.
     */
    private List<String> revisarFaltaDescanso(HorarioSemanal semana, Collection<Integer> empleadoIds, Set<Integer> teniaDescanso) {
        List<String> avisos = new ArrayList<>();
        for (Integer empleadoId : new HashSet<>(empleadoIds)) {
            List<HorarioSemanalDetalle> dias = detalleRepository.findByHorarioSemanalIdAndEmpleadoId(semana.getId(), empleadoId);
            if (!faltaDescanso(dias)) continue;
            String nombre = dias.get(0).getEmpleado().getNombre();
            if (teniaDescanso.contains(empleadoId)) {
                throw new IllegalArgumentException(nombre + " quedaría sin día de descanso esta semana. Para cambiarlo de día "
                        + "use \"Editar semana\" del colaborador, donde se cambian todos sus días a la vez.");
            }
            avisos.add(nombre + " aún no tiene día de descanso esta semana: elíjalo antes de publicar.");
        }
        return avisos;
    }

    /**
     * Días del rango que la persona tiene de descanso (semanal o por feriado): según la semana creada o, si esa
     * fecha aún no tiene semana, según su horario base.
     */
    public List<LocalDate> diasDeDescanso(Integer empleadoId, LocalDate inicio, LocalDate fin) {
        List<LocalDate> descansos = new ArrayList<>();
        for (LocalDate fecha = inicio; !fecha.isAfter(fin); fecha = fecha.plusDays(1)) {
            LocalDate dia = fecha;
            String tipo = detalleRepository.findByEmpleadoIdAndFecha(empleadoId, dia)
                    .map(HorarioSemanalDetalle::getTipoDia)
                    .orElseGet(() -> horarioRepository.findByEmpleadoIdAndDiaSemana(empleadoId,
                                    new HorarioSemanalDetalle(null, null, dia).getDiaSemana())
                            .filter(h -> h.vigenteEn(dia)).map(Horario::getTipoDia).orElse(null));
            if (TurnoSemanaDTO.DESCANSO.equals(tipo) || TurnoSemanaDTO.DESCANSO_FERIADO.equals(tipo)) {
                descansos.add(dia);
            }
        }
        return descansos;
    }

    /** Para publicar, todo día laboral debe tener su hora de entrada y de salida (si no, no puede marcar y sale falta). */
    private void validarHorasParaPublicar(HorarioSemanal semana, Set<Integer> empleadoIds) {
        Map<String, Integer> sinHoras = new java.util.TreeMap<>();
        for (HorarioSemanalDetalle d : detalleRepository.findByHorarioSemanalId(semana.getId())) {
            if (!empleadoIds.contains(d.getEmpleado().getId())) continue;
            if (TurnoSemanaDTO.LABORAL.equals(d.getTipoDia()) && (d.getHoraEntrada() == null || d.getHoraSalida() == null)) {
                sinHoras.merge(d.getEmpleado().getNombre(), 1, Integer::sum);
            }
        }
        if (!sinHoras.isEmpty()) {
            String detalle = sinHoras.entrySet().stream()
                    .map(e -> e.getKey() + " (" + e.getValue() + (e.getValue() == 1 ? " día)" : " días)"))
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new IllegalStateException("No se puede publicar: hay días laborales sin horario de " + detalle
                    + ". Asígneles su turno en \"Editar semana\" o márquelos como descanso.");
        }
    }

    /** Para publicar, cada persona con la semana completa debe tener su día de descanso. */
    private void validarDescansosParaPublicar(HorarioSemanal semana, Set<Integer> empleadoIds) {
        Map<Integer, List<HorarioSemanalDetalle>> porPersona = new LinkedHashMap<>();
        for (HorarioSemanalDetalle d : detalleRepository.findByHorarioSemanalId(semana.getId())) {
            if (!empleadoIds.contains(d.getEmpleado().getId())) continue;
            porPersona.computeIfAbsent(d.getEmpleado().getId(), k -> new ArrayList<>()).add(d);
        }
        List<String> faltan = porPersona.values().stream().filter(HorarioSemanalService::faltaDescanso)
                .map(dias -> dias.get(0).getEmpleado().getNombre()).sorted().toList();
        if (!faltan.isEmpty()) {
            throw new IllegalStateException("No se puede publicar: falta el día de descanso de " + String.join(", ", faltan)
                    + ". Elíjalo en \"Editar semana\" de cada colaborador.");
        }
    }

    private void aplicarDatosADetalle(HorarioSemanalDetalle detalle, DetalleHorarioDiaDTO datos) {
        if (datos.getHoraEntrada() != null) {
            detalle.setHoraEntrada(parseTime(datos.getHoraEntrada()));
        }
        if (datos.getHoraSalida() != null) {
            detalle.setHoraSalida(parseTime(datos.getHoraSalida()));
        }
        if (datos.getHoraAlmuerzoInicio() != null) {
            detalle.setHoraAlmuerzoInicio(parseTime(datos.getHoraAlmuerzoInicio()));
        }
        if (datos.getHoraAlmuerzoFin() != null) {
            detalle.setHoraAlmuerzoFin(parseTime(datos.getHoraAlmuerzoFin()));
        }
        if (datos.getTipoDia() != null) {
            detalle.setTipoDia(datos.getTipoDia().toLowerCase());
        }
        if (datos.getTurno() != null) {
            detalle.setTurno(datos.getTurno().toLowerCase());
            // Si es turno tarde, limpiar almuerzo
            if ("tarde".equalsIgnoreCase(datos.getTurno())) {
                detalle.setHoraAlmuerzoInicio(null);
                detalle.setHoraAlmuerzoFin(null);
            }
        }
        aplicarFunciones(detalle, datos.getFunciones());
        validarHoras(detalle);
    }

    /** Un día laboral con sus horas debe cumplir las reglas del turno (duración y refrigerio). */
    private static void validarHoras(HorarioSemanalDetalle d) {
        if (TurnoSemanaDTO.LABORAL.equals(d.getTipoDia()) && d.getHoraEntrada() != null && d.getHoraSalida() != null) {
            boolean tarde = "tarde".equalsIgnoreCase(d.getTurno());
            TurnoSemanaDTO.validarJornada(d.getHoraEntrada(), d.getHoraSalida(), tarde ? null : d.getHoraAlmuerzoInicio(),
                    tarde ? null : d.getHoraAlmuerzoFin(), d.getFecha() != null ? d.getFecha().toString() : null);
        }
    }

    /** Las funciones solo aplican a días laborales; si no se envían, se conservan. */
    private void aplicarFunciones(HorarioSemanalDetalle detalle, List<String> funciones) {
        if (!"normal".equals(detalle.getTipoDia())) {
            detalle.setFunciones(null);
        } else if (funciones != null) {
            detalle.setFunciones(funcionTurnoService.normalizar(funciones, detalle.getFunciones()));
        }
    }

    @Transactional
    public HorarioSemanalResponseDTO actualizarDetalle(Integer detalleId, DetalleHorarioDiaDTO request) {
        HorarioSemanalDetalle detalle = detalleRepository.findById(detalleId)
                .orElseThrow(() -> new RuntimeException("Detalle no encontrado"));
        validarPuedeEditar(detalle.getEmpleado());

        // Los días reservados para una compensación se respetan
        if (detalle.esReserva()) {
            throw new IllegalStateException(mensajeReserva(detalle)
                    + " Si corresponde, decida la solicitud en Solicitudes → Por aprobar.");
        }
        // Solo actualizar si no viene de una solicitud aprobada
        if (detalle.esDeSolicitud()) {
            throw new RuntimeException("No se puede modificar un día asignado por solicitud aprobada. " +
                    "Primero debe rechazar la solicitud.");
        }

        Set<Integer> teniaDescanso = conDescanso(detalle.getHorarioSemanal().getId(), List.of(detalle.getEmpleado().getId()));
        if (request.getHoraEntrada() != null) {
            detalle.setHoraEntrada(parseTime(request.getHoraEntrada()));
        }
        if (request.getHoraSalida() != null) {
            detalle.setHoraSalida(parseTime(request.getHoraSalida()));
        }
        if (request.getHoraAlmuerzoInicio() != null) {
            detalle.setHoraAlmuerzoInicio(parseTime(request.getHoraAlmuerzoInicio()));
        }
        if (request.getHoraAlmuerzoFin() != null) {
            detalle.setHoraAlmuerzoFin(parseTime(request.getHoraAlmuerzoFin()));
        }
        if (request.getTipoDia() != null) {
            detalle.setTipoDia(request.getTipoDia().toLowerCase());
        }
        if (request.getTurno() != null) {
            detalle.setTurno(request.getTurno().toLowerCase());
            // Si es turno tarde, limpiar almuerzo
            if ("tarde".equalsIgnoreCase(request.getTurno())) {
                detalle.setHoraAlmuerzoInicio(null);
                detalle.setHoraAlmuerzoFin(null);
            }
        }
        aplicarFunciones(detalle, request.getFunciones());
        validarHoras(detalle);
        validarDescansoFeriado(detalle);

        detalle.setOrigenTipoDia("manual");
        registrarCambio(detalle);
        detalleRepository.save(detalle);
        validarDescansos(detalle.getHorarioSemanal(), List.of(detalle.getEmpleado().getId()));
        List<String> sinDescanso = revisarFaltaDescanso(detalle.getHorarioSemanal(), List.of(detalle.getEmpleado().getId()), teniaDescanso);
        HorarioSemanalResponseDTO dto = construirResponseDTO(detalle.getHorarioSemanal());
        dto.getAvisos().addAll(sinDescanso);
        dto.getAvisos().addAll(avisosCobertura(detalle.getHorarioSemanal(), List.of(detalle.getEmpleado().getId())));
        return dto;
    }

    @Transactional
    public HorarioSemanalResponseDTO cambiarEstado(Integer id, String nuevoEstado) {
        if (!esGerenciaOSistema()) {
            throw new com.example.ControlNGR.security.AccesoDenegadoException(
                    "Solo la gerencia cambia el estado de toda la semana: use Publicar mi área");
        }
        HorarioSemanal semana = horarioSemanalRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Horario semanal no encontrado"));

        List<String> estadosValidos = Arrays.asList("borrador", "activo", "historico");
        if (!estadosValidos.contains(nuevoEstado.toLowerCase())) {
            throw new RuntimeException("Estado inválido: " + nuevoEstado +
                    ". Estados válidos: " + String.join(", ", estadosValidos));
        }

        String anterior = semana.getEstado();
        List<HorarioSemanalDetalle> filas = detalleRepository.findByHorarioSemanalId(semana.getId());
        if ("activo".equalsIgnoreCase(nuevoEstado)) {
            if (!"activo".equals(anterior)) {
                Set<Integer> todos = new HashSet<>();
                filas.forEach(d -> todos.add(d.getEmpleado().getId()));
                validarDescansosParaPublicar(semana, todos);
                validarHorasParaPublicar(semana, todos);
            }
            // Publicar toda la semana: se publican todas las filas que faltaban
            Usuario quien = usuarioActual.obtener().orElse(null);
            LocalDateTime ahora = LocalDateTime.now();
            List<HorarioSemanalDetalle> nuevas = filas.stream().filter(d -> !Boolean.TRUE.equals(d.getPublicado())).toList();
            nuevas.forEach(d -> d.publicar(quien, ahora));
            if (!nuevas.isEmpty()) detalleRepository.saveAll(nuevas);
        } else if ("borrador".equalsIgnoreCase(nuevoEstado)) {
            List<HorarioSemanalDetalle> publicadas = filas.stream().filter(d -> Boolean.TRUE.equals(d.getPublicado())).toList();
            publicadas.forEach(HorarioSemanalDetalle::despublicar);
            if (!publicadas.isEmpty()) detalleRepository.saveAll(publicadas);
        }
        semana.setEstado(nuevoEstado.toLowerCase());
        horarioSemanalRepository.save(semana);
        if ("activo".equals(semana.getEstado()) && !"activo".equals(anterior)) {
            // Al confirmarse: se aprueban las reservas y se revisan las compensaciones en espera
            eventos.publishEvent(new HorarioSemanalEvento(HorarioSemanalEvento.Tipo.PUBLICADA, semana.getId(),
                    semana.getFechaInicio(), semana.getFechaFin(), List.of()));
        }
        return construirResponseDTO(semana);
    }

    // ==================== PUBLICAR POR ÁREA ====================

    /**
     * Publica las filas de la gente a cargo del usuario que aún no están publicadas. Valida descansos y horas
     * solo de esas personas: el resto de la semana puede seguir en borrador.
     */
    @Transactional
    public HorarioSemanalResponseDTO publicarArea(Integer semanaId) {
        HorarioSemanal semana = horarioSemanalRepository.findById(semanaId)
                .orElseThrow(() -> new RuntimeException("Horario semanal no encontrado"));
        Usuario quien = usuarioActual.requerido();
        VistaHorario vista = alcanceService.vistaHorario(quien);
        List<HorarioSemanalDetalle> nuevas = detalleRepository.findByHorarioSemanalId(semanaId).stream()
                .filter(d -> !Boolean.TRUE.equals(d.getPublicado()) && vista.edita(d.getEmpleado())).toList();
        if (nuevas.isEmpty()) {
            throw new IllegalStateException("No hay horarios de su área por publicar en esta semana");
        }
        Set<Integer> personas = new LinkedHashSet<>();
        nuevas.forEach(d -> personas.add(d.getEmpleado().getId()));
        validarDescansosParaPublicar(semana, personas);
        validarHorasParaPublicar(semana, personas);

        LocalDateTime ahora = LocalDateTime.now();
        nuevas.forEach(d -> d.publicar(quien, ahora));
        detalleRepository.saveAll(nuevas);
        actualizarEstadoDerivado(semana);
        // Al confirmarse: se aprueban las reservas de los días ya publicados y se revisan las compensaciones en espera
        eventos.publishEvent(new HorarioSemanalEvento(HorarioSemanalEvento.Tipo.PUBLICADA, semana.getId(),
                semana.getFechaInicio(), semana.getFechaFin(), List.of()));
        avisarPublicacionPropioRol(quien, vista, semana, nuevas);
        return construirResponseDTO(semana);
    }

    /** Despublica, desde hoy, las filas de la gente a cargo del usuario. Los días pasados quedan publicados. */
    @Transactional
    public HorarioSemanalResponseDTO despublicarArea(Integer semanaId) {
        HorarioSemanal semana = horarioSemanalRepository.findById(semanaId)
                .orElseThrow(() -> new RuntimeException("Horario semanal no encontrado"));
        VistaHorario vista = alcanceService.vistaHorario(usuarioActual.requerido());
        LocalDate hoy = LocalDate.now(LIMA);
        List<HorarioSemanalDetalle> filas = detalleRepository.findByHorarioSemanalId(semanaId).stream()
                .filter(d -> Boolean.TRUE.equals(d.getPublicado()) && !d.getFecha().isBefore(hoy)
                        && vista.edita(d.getEmpleado())).toList();
        if (filas.isEmpty()) {
            throw new IllegalStateException("No hay horarios de su área publicados desde hoy en esta semana");
        }
        filas.forEach(HorarioSemanalDetalle::despublicar);
        detalleRepository.saveAll(filas);
        actualizarEstadoDerivado(semana);
        return construirResponseDTO(semana);
    }

    /**
     * Quien arma el horario de su propio rol (casilla del administrador) avisa a los responsables de ese rol
     * cuando publica filas de sus pares.
     */
    private void avisarPublicacionPropioRol(Usuario quien, VistaHorario vista, HorarioSemanal semana,
                                            List<HorarioSemanalDetalle> publicadas) {
        if (!vista.propioRol() || vista.rol() == null || vista.gestiona().contains(vista.rol())) return;
        boolean dePares = publicadas.stream().anyMatch(d -> vista.rol().equalsIgnoreCase(d.getEmpleado().getRol()));
        if (!dePares) return;
        try {
            String nombre = quien.getEmpleado() != null ? quien.getEmpleado().getNombre() : quien.getUsername();
            String rolNombre = quien.getTipoUsuario() != null && quien.getTipoUsuario().getNombre() != null
                    ? quien.getTipoUsuario().getNombre() : vista.rol();
            String mensaje = nombre + " publicó el horario de " + rolNombre + " para la semana " + semana.getNombre() + ".";
            List<String> responsables = reglaAprobacionRepository.rolesAprobadores(vista.rol());
            if (responsables.isEmpty()) return;
            for (Empleado responsable : empleadoRepository.findActivosPorRoles(responsables)) {
                if (Objects.equals(responsable.getId(), vista.empleadoId())) continue;
                avisoEmpleadoService.avisar(responsable, null, "Horario publicado", mensaje);
            }
        } catch (Exception e) {
            logger.warn("No se pudo avisar la publicación del horario {}: {}", semana.getId(), e.getMessage());
        }
    }

    // ==================== PERMISOS ====================

    private VistaHorario vista() {
        return usuarioActual.obtener().map(u -> alcanceService.vistaHorario(u)).orElse(VistaHorario.sistema());
    }

    /** Solo quien edita el horario de la persona puede cambiarlo (ver {@link VistaHorario#edita}). */
    public void validarPuedeEditar(Empleado empleado) {
        validarPuedeEditar(vista(), empleado);
    }

    private static void validarPuedeEditar(VistaHorario vista, Empleado empleado) {
        if (!vista.edita(empleado)) {
            throw new com.example.ControlNGR.security.AccesoDenegadoException(
                    "No puede modificar el horario de " + empleado.getNombre() + ": no está a su cargo");
        }
    }

    /** Dirección, gerencia, admin o un proceso interno (sin usuario). */
    private boolean esGerenciaOSistema() {
        return usuarioActual.obtener().map(u -> com.example.ControlNGR.security.Roles.esAdmin(u.getRol())
                || com.example.ControlNGR.security.Roles.esGerencia(u.getRol())).orElse(true);
    }

    private void registrarCambio(HorarioSemanalDetalle detalle) {
        detalle.registrarCambio(usuarioActual.obtener().orElse(null), LocalDateTime.now());
    }

    /**
     * El estado de la semana se deriva de sus filas: "activo" si tiene al menos una publicada y "borrador" si no.
     * Una semana histórica no cambia.
     */
    void actualizarEstadoDerivado(HorarioSemanal semana) {
        if ("historico".equals(semana.getEstado())) return;
        semana.setEstado(detalleRepository.countByHorarioSemanalIdAndPublicadoTrue(semana.getId()) > 0 ? "activo" : "borrador");
        horarioSemanalRepository.save(semana);
    }

    @Transactional
    public void eliminarSemana(Integer id) {
        HorarioSemanal semana = horarioSemanalRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Horario semanal no encontrado"));

        if (!esGerenciaOSistema()) {
            throw new com.example.ControlNGR.security.AccesoDenegadoException("Solo la gerencia elimina la semana completa");
        }
        if (detalleRepository.countByHorarioSemanalIdAndPublicadoTrue(id) > 0) {
            throw new IllegalStateException("No se puede eliminar: hay horarios publicados en esta semana. Despublíquelos primero.");
        }

        // Las compensaciones reservadas en esta semana vuelven a la sala de espera (al confirmarse)
        List<Integer> reservadas = detalleRepository.findByHorarioSemanalIdAndOrigenTipoDia(id, HorarioSemanalDetalle.ORIGEN_RESERVA)
                .stream().map(HorarioSemanalDetalle::getSolicitudRef).filter(Objects::nonNull)
                .map(Solicitud::getId).distinct().toList();
        horarioSemanalRepository.delete(semana);
        eventos.publishEvent(new HorarioSemanalEvento(HorarioSemanalEvento.Tipo.ELIMINADA, id,
                semana.getFechaInicio(), semana.getFechaFin(), reservadas));
    }

    // ==================== RESERVAS DE COMPENSACIÓN ====================

    /** Marca como reservados los días de la compensación que ya tienen horario creado. */
    @Transactional
    public void marcarReserva(Solicitud solicitud) {
        for (LocalDate f = solicitud.getFechaInicio(); !f.isAfter(solicitud.getFechaFin()); f = f.plusDays(1)) {
            detalleRepository.findByEmpleadoIdAndFecha(solicitud.getEmpleado().getId(), f).ifPresent(d -> {
                if (!"historico".equals(d.getHorarioSemanal().getEstado())) {
                    d.marcarPorReserva(solicitud);
                    detalleRepository.save(d);
                }
            });
        }
    }

    /** Libera los días reservados por la solicitud: vuelven al horario base de la persona. */
    @Transactional
    public void liberarReserva(Integer solicitudId) {
        for (HorarioSemanalDetalle d : detalleRepository.findBySolicitudRefId(solicitudId)) {
            if (!d.esReserva()) continue;
            d.revertirSolicitud();
            completarDesdeHorarioBase(d);
            detalleRepository.save(d);
        }
    }

    /** Ids de las compensaciones con días reservados en la semana. */
    @Transactional(readOnly = true)
    public List<Integer> reservasDeSemana(Integer semanaId) {
        return detalleRepository.findByHorarioSemanalIdAndOrigenTipoDia(semanaId, HorarioSemanalDetalle.ORIGEN_RESERVA)
                .stream().map(HorarioSemanalDetalle::getSolicitudRef).filter(Objects::nonNull)
                .map(Solicitud::getId).distinct().toList();
    }

    /** True si todos los días de la solicitud ya están publicados (fila por fila). */
    @Transactional(readOnly = true)
    public boolean todosLosDiasPublicados(Solicitud solicitud) {
        for (LocalDate f = solicitud.getFechaInicio(); !f.isAfter(solicitud.getFechaFin()); f = f.plusDays(1)) {
            Optional<HorarioSemanalDetalle> d = detalleRepository.findByEmpleadoIdAndFecha(solicitud.getEmpleado().getId(), f);
            if (d.isEmpty() || !Boolean.TRUE.equals(d.get().getPublicado())) return false;
        }
        return true;
    }

    /**
     * Tras editar la semana: avisa (sin impedir el cambio) los días que quedan bajo la cobertura mínima
     * del equipo cuando ese día hay compensaciones aprobadas o reservadas. Solo equipos con aprobación
     * automática activa y solo los equipos de las personas editadas.
     */
    List<String> avisosCobertura(HorarioSemanal semana, Collection<Integer> empleadoIds) {
        List<String> avisos = new ArrayList<>();
        try {
            Set<Integer> deptos = new TreeSet<>();
            for (Integer id : empleadoIds) {
                empleadoRepository.findById(id).map(Empleado::getDepartamentoId).ifPresent(deptos::add);
            }
            List<HorarioSemanalDetalle> detalles = detalleRepository.findByHorarioSemanalIdOrdenado(semana.getId());
            for (Integer depto : deptos) {
                Optional<AprobacionAutomatica> cfg = aprobacionAutomaticaRepository.findByDepartamentoId(depto)
                        .filter(c -> Boolean.TRUE.equals(c.getActivo()));
                if (cfg.isEmpty()) continue;
                Map<LocalDate, List<HorarioSemanalDetalle>> porFecha = detalles.stream()
                        .filter(d -> depto.equals(d.getEmpleado().getDepartamentoId()) && Boolean.TRUE.equals(d.getEmpleado().getActivo()))
                        .collect(Collectors.groupingBy(HorarioSemanalDetalle::getFecha, TreeMap::new, Collectors.toList()));
                for (Map.Entry<LocalDate, List<HorarioSemanalDetalle>> e : porFecha.entrySet()) {
                    boolean hayCompensacion = e.getValue().stream().anyMatch(d -> d.esDeSolicitud() && d.getSolicitudRef() != null
                            && AprobacionAutomaticaService.TIPO_COMPENSACION.equals(d.getSolicitudRef().getTipo()));
                    if (!hayCompensacion) continue;
                    long enTurno = e.getValue().stream().filter(AprobacionAutomaticaService::esLaboral).count();
                    if (enTurno < cfg.get().getMinimoEnTurno()) {
                        avisos.add("Cobertura: el " + e.getKey().format(DDMM) + " " + cfg.get().getDepartamento().getNombre()
                                + " queda con " + enTurno + " en turno (mínimo " + cfg.get().getMinimoEnTurno()
                                + ") con las compensaciones de ese día.");
                    }
                }
            }
        } catch (Exception e) {
            logger.warn("No se pudo revisar la cobertura de la semana {}: {}", semana.getId(), e.getMessage());
        }
        return avisos;
    }

    // ==================== HELPERS ====================

    private HorarioSemanalResponseDTO construirResponseDTO(HorarioSemanal semana) {
        HorarioSemanalResponseDTO dto = new HorarioSemanalResponseDTO(semana);

        // Obtener todos los detalles ordenados
        List<HorarioSemanalDetalle> detalles = detalleRepository.findByHorarioSemanalIdOrdenado(semana.getId());

        // Agrupar por empleado
        Map<Integer, List<HorarioSemanalDetalle>> porEmpleado = detalles.stream()
                .collect(Collectors.groupingBy(d -> d.getEmpleado().getId()));

        // Lo que ve quien consulta: su gente (también en borrador), su propia fila y los roles que ve (publicados)
        VistaHorario vista = vista();
        int porPublicar = 0;
        for (Map.Entry<Integer, List<HorarioSemanalDetalle>> entry : porEmpleado.entrySet()) {
            List<HorarioSemanalDetalle> detallesEmpleado = entry.getValue();
            if (detallesEmpleado.isEmpty()) continue;

            Empleado empleado = detallesEmpleado.get(0).getEmpleado();

            // Excluir empleados inactivos y roles sin horario (configurable en el panel admin)
            if (!empleado.estaHabilitado() || !empleado.tieneHorario()) continue;
            if (!vista.veBorrador(empleado)) {
                if (!vista.vePublicado(empleado)) continue;
                detallesEmpleado = detallesEmpleado.stream().filter(d -> Boolean.TRUE.equals(d.getPublicado())).toList();
                if (detallesEmpleado.isEmpty()) continue;
            }
            boolean editable = vista.edita(empleado);
            boolean publicado = detallesEmpleado.stream().allMatch(d -> Boolean.TRUE.equals(d.getPublicado()));
            if (editable && !publicado) porPublicar++;
            EmpleadoHorarioSemanalDTO empDTO = new EmpleadoHorarioSemanalDTO(
                    empleado.getId(),
                    empleado.getNombre(),
                    empleado.getRol(),
                    empleado.getCargo()
            );
            empDTO.setEmpleadoDepartamento(empleado.getDepartamentoNombre());

            empDTO.setEditable(editable);
            empDTO.setPublicado(publicado);
            for (HorarioSemanalDetalle det : detallesEmpleado) {
                String fechaKey = det.getFecha().format(DateTimeFormatter.ISO_LOCAL_DATE);
                empDTO.agregarDia(fechaKey, new DetalleHorarioDiaDTO(det));
            }

            dto.agregarEmpleado(empDTO);
        }

        // Ordenar empleados por nombre
        dto.getEmpleados().sort((a, b) -> a.getEmpleadoNombre().compareToIgnoreCase(b.getEmpleadoNombre()));

        dto.calcularEstadisticas();
        dto.setFeriados(feriadosDe(semana));
        boolean gerencia = vista.admin() || vista.gerencia();
        dto.setPorPublicar(porPublicar);
        dto.setPuedeCambiarEstado(gerencia);
        dto.setPuedeEliminar(gerencia && detalleRepository.countByHorarioSemanalIdAndPublicadoTrue(semana.getId()) == 0);
        return dto;
    }

    private void validarFechas(LocalDate fechaInicio, LocalDate fechaFin) {
        if (fechaInicio == null || fechaFin == null) {
            throw new RuntimeException("Las fechas de inicio y fin son requeridas");
        }
        if (fechaInicio.isAfter(fechaFin)) {
            throw new RuntimeException("La fecha de inicio no puede ser posterior a la fecha de fin");
        }
        // Una semana de horarios va de lunes a domingo (la regla del descanso cuenta 7 días)
        if (fechaInicio.getDayOfWeek() != java.time.DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("La semana debe empezar un lunes (el " + fechaInicio.format(
                    java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " no lo es)");
        }
        if (!fechaFin.equals(fechaInicio.plusDays(6))) {
            throw new IllegalArgumentException("La semana debe terminar el domingo " + fechaInicio.plusDays(6).format(
                    java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        }
    }

    private String traducirDia(String diaIngles) {
        switch (diaIngles) {
            case "monday": return "lunes";
            case "tuesday": return "martes";
            case "wednesday": return "miercoles";
            case "thursday": return "jueves";
            case "friday": return "viernes";
            case "saturday": return "sabado";
            case "sunday": return "domingo";
            default: return diaIngles;
        }
    }

    private LocalTime parseTime(String timeStr) {
        if (timeStr == null || timeStr.trim().isEmpty()) {
            return null;
        }
        return LocalTime.parse(timeStr, TIME_FORMATTER);
    }
}
