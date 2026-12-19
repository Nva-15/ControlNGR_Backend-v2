package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.TurnoSemanaDTO;

import com.example.ControlNGR.dto.SolicitudRequestDTO;
import com.example.ControlNGR.dto.SolicitudResponseDTO;
import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.entity.MovimientoSaldo.Origen;
import com.example.ControlNGR.entity.MovimientoSaldo.TipoMovimiento;
import com.example.ControlNGR.repository.*;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Solicitudes de vacaciones, compensacion por feriado, descanso medico y licencias.
 * <ul>
 *   <li>Al crear: se valida que haya saldo disponible (saldo - pendientes) y la evidencia si el tipo la exige.</li>
 *   <li>Al aprobar: se descuenta el saldo (movimiento CARGO).</li>
 *   <li>Al corregir de aprobado a rechazado: se devuelven los dias (movimiento REVERSION).</li>
 *   <li>Quien aprueba a quien se define en la tabla reglas_aprobacion.</li>
 * </ul>
 */
@Service
public class SolicitudService {

    private static final Logger logger = LoggerFactory.getLogger(SolicitudService.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final SolicitudRepository solicitudRepository;
    private final EmpleadoRepository empleadoRepository;
    private final TipoSolicitudRepository tipoSolicitudRepository;
    private final MotivoLicenciaRepository motivoLicenciaRepository;
    private final SolicitudEvidenciaRepository evidenciaRepository;
    private final SolicitudHistorialRepository historialRepository;
    private final ReglaAprobacionRepository reglaRepository;
    private final HorarioSemanalService horarioSemanalService;
    private final SaldoService saldoService;
    private final EvidenciaService evidenciaService;
    private final EmailService emailService;
    private final UsuarioActual usuarioActual;
    private final AprobacionAutomaticaService aprobacionAutomatica;
    private final AvisoEmpleadoService avisoEmpleado;
    private final TransactionTemplate nuevaTransaccion;
    @org.springframework.beans.factory.annotation.Autowired
    private AlcanceService alcanceService;
    private static final DateTimeFormatter DDMM = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter DDMM_HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    public SolicitudService(SolicitudRepository solicitudRepository,
                            EmpleadoRepository empleadoRepository,
                            TipoSolicitudRepository tipoSolicitudRepository,
                            MotivoLicenciaRepository motivoLicenciaRepository,
                            SolicitudEvidenciaRepository evidenciaRepository,
                            SolicitudHistorialRepository historialRepository,
                            ReglaAprobacionRepository reglaRepository,
                            HorarioSemanalService horarioSemanalService,
                            SaldoService saldoService,
                            EvidenciaService evidenciaService,
                            EmailService emailService,
                            UsuarioActual usuarioActual,
                            AprobacionAutomaticaService aprobacionAutomatica,
                            AvisoEmpleadoService avisoEmpleado,
                            PlatformTransactionManager transactionManager) {
        this.solicitudRepository = solicitudRepository;
        this.empleadoRepository = empleadoRepository;
        this.tipoSolicitudRepository = tipoSolicitudRepository;
        this.motivoLicenciaRepository = motivoLicenciaRepository;
        this.evidenciaRepository = evidenciaRepository;
        this.historialRepository = historialRepository;
        this.reglaRepository = reglaRepository;
        this.horarioSemanalService = horarioSemanalService;
        this.saldoService = saldoService;
        this.evidenciaService = evidenciaService;
        this.emailService = emailService;
        this.usuarioActual = usuarioActual;
        this.aprobacionAutomatica = aprobacionAutomatica;
        this.avisoEmpleado = avisoEmpleado;
        this.nuevaTransaccion = new TransactionTemplate(transactionManager);
        this.nuevaTransaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // ==================== PERMISOS ====================

    /** Si el empleado aprobador puede aprobar/rechazar solicitudes del solicitante (segun reglas_aprobacion). */
    public boolean puedeAprobar(Empleado aprobador, Empleado solicitante) {
        if (aprobador == null || solicitante == null || aprobador.getId().equals(solicitante.getId())) {
            return false;
        }
        String rolAprobador = aprobador.getRol();
        String rolSolicitante = solicitante.getRol();
        return rolAprobador != null && rolSolicitante != null
                && Boolean.TRUE.equals(aprobador.getUsuario().getActivo())
                && reglaRepository.puedeAprobar(rolSolicitante, rolAprobador);
    }

    /** Verifica si el empleado puede editar la solicitud (propia y pendiente). */
    public boolean puedeEditarSolicitud(Integer solicitudId, Integer empleadoId, String rolEmpleado) {
        return solicitudRepository.findById(solicitudId)
                .map(s -> s.getEmpleado().getId().equals(empleadoId) && Solicitud.PENDIENTE.equals(s.getEstado()))
                .orElse(false);
    }

    /** Verifica si el empleado puede gestionar (aprobar/rechazar) la solicitud. */
    public boolean puedeGestionarSolicitud(Integer solicitudId, Integer empleadoId, String rolEmpleado, String accion) {
        Optional<Solicitud> s = solicitudRepository.findById(solicitudId);
        Optional<Empleado> e = empleadoRepository.findById(empleadoId);
        return s.isPresent() && e.isPresent() && puedeAprobar(e.get(), s.get().getEmpleado());
    }

    // ==================== CREAR ====================

    @Transactional
    public SolicitudResponseDTO crearSolicitud(SolicitudRequestDTO request, MultipartFile archivo) {
        Empleado empleado = usuarioActual.empleadoRequerido();
        if (request.getEmpleadoId() != null && !request.getEmpleadoId().equals(empleado.getId())) {
            throw new AccesoDenegadoException("Solo puede registrar solicitudes a su nombre");
        }
        if (!Boolean.TRUE.equals(empleado.getUsuario().getTipoUsuario().getPuedeSolicitar())) {
            throw new AccesoDenegadoException("Su rol no registra solicitudes");
        }

        TipoSolicitud tipo = obtenerTipo(request.getTipo());
        validarFechas(request.getFechaInicio(), request.getFechaFin());
        validarDesdeHoy(request.getFechaInicio(), request.getFechaFin());
        BigDecimal dias = calcularDias(request.getFechaInicio(), request.getFechaFin());

        MotivoLicencia motivoLicencia = null;
        if (Boolean.TRUE.equals(tipo.getRequiereMotivoLicencia())) {
            if (request.getMotivoLicenciaId() == null) {
                throw new IllegalArgumentException("Debe indicar el motivo de la licencia");
            }
            motivoLicencia = motivoLicenciaRepository.findById(request.getMotivoLicenciaId())
                    .filter(m -> Boolean.TRUE.equals(m.getActivo()))
                    .orElseThrow(() -> new IllegalArgumentException("Motivo de licencia no valido"));
        }
        if (Boolean.TRUE.equals(tipo.getRequiereEvidencia()) && (archivo == null || archivo.isEmpty())) {
            throw new IllegalArgumentException("Para " + tipo.getNombre().toLowerCase()
                    + " debe adjuntar la evidencia (foto o PDF)");
        }

        boolean urgente = Boolean.TRUE.equals(request.getUrgente()) && AprobacionAutomaticaService.TIPO_COMPENSACION.equals(tipo.getCodigo());
        String motivoUrgencia = request.getMotivoUrgencia() == null ? "" : request.getMotivoUrgencia().trim();
        if (urgente && motivoUrgencia.length() < 5) {
            throw new IllegalArgumentException("Indique el motivo de la urgencia");
        }
        if (motivoUrgencia.length() > 500) {
            throw new IllegalArgumentException("El motivo de la urgencia admite hasta 500 caracteres");
        }

        validarSinSolapamiento(empleado.getId(), request.getFechaInicio(), request.getFechaFin(), null);
        validarNoCaeEnDescanso(empleado, tipo, request.getFechaInicio(), request.getFechaFin());
        validarSaldoDisponible(empleado, tipo, dias, null);

        Solicitud solicitud = new Solicitud();
        solicitud.setEmpleado(empleado);
        solicitud.setTipoSolicitud(tipo);
        solicitud.setMotivoLicencia(motivoLicencia);
        solicitud.setFechaInicio(request.getFechaInicio());
        solicitud.setFechaFin(request.getFechaFin());
        solicitud.setDiasSolicitados(dias);
        solicitud.setMotivo(agregarNotaConflictos(empleado, request));
        solicitud.setEstado(Solicitud.PENDIENTE);
        solicitud.setUrgente(urgente);
        solicitud.setMotivoUrgencia(urgente ? motivoUrgencia : null);
        solicitud = solicitudRepository.save(solicitud);

        if (archivo != null && !archivo.isEmpty()) {
            SolicitudEvidencia evidencia = evidenciaService.guardar(archivo, solicitud);
            limpiarArchivoSiFalla(evidencia.getNombreArchivo());
            solicitud.getEvidencias().add(evidenciaRepository.save(evidencia));
        }

        historialRepository.save(new SolicitudHistorial(solicitud, null, Solicitud.PENDIENTE,
                empleado.getUsuario(), "Solicitud registrada"));

        // Compensaciones de equipos con aprobación automática: se aprueban solas o pasan a la sala de espera
        if (!aplicarReglasAutomaticas(solicitud)) {
            notificarNuevaSolicitud(empleado, solicitud);
        }
        return conPosicion(new SolicitudResponseDTO(solicitud), solicitud);
    }

    // ==================== GESTIONAR ====================

    /** Aprueba o rechaza (tambien corrige una decision previa). El aprobador es el usuario autenticado. */
    @Transactional
    public SolicitudResponseDTO gestionarSolicitud(Integer id, String estado, String comentarios) {
        Empleado aprobador = usuarioActual.empleadoRequerido();
        Solicitud solicitud = solicitudRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitud no encontrada"));

        if (solicitud.getEmpleado().getId().equals(aprobador.getId())) {
            throw new AccesoDenegadoException("No puede aprobar/rechazar su propia solicitud");
        }
        if (!puedeAprobar(aprobador, solicitud.getEmpleado())) {
            throw new AccesoDenegadoException("No tiene permisos para gestionar las solicitudes de este colaborador");
        }

        String nuevo = estado == null ? "" : estado.trim().toLowerCase();
        if (!Solicitud.APROBADO.equals(nuevo) && !Solicitud.RECHAZADO.equals(nuevo)) {
            throw new IllegalArgumentException("Estado inválido. Solo se permite 'aprobado' o 'rechazado'");
        }
        String anterior = solicitud.getEstado();
        if (nuevo.equals(anterior)) {
            throw new IllegalStateException("La solicitud ya se encuentra en estado " + nuevo);
        }
        boolean eraReservada = solicitud.estaReservada();
        if (Solicitud.APROBADO.equals(nuevo)) {
            // El horario pudo cambiar desde que se pidió (p. ej. se movió el descanso a ese día)
            validarNoCaeEnDescanso(solicitud);
        }

        String comentarioHistorial = comentarios;
        if (Solicitud.APROBADO.equals(nuevo) && Solicitud.PENDIENTE.equals(anterior) && solicitud.getMotivoEspera() != null) {
            comentarioHistorial = "Aprobada como excepción (" + solicitud.getMotivoEspera() + ")"
                    + (comentarios != null && !comentarios.isBlank() ? ". " + comentarios.trim() : "");
        }
        Solicitud guardada = aplicarCambioEstado(solicitud, nuevo, aprobador, aprobador.getUsuario(), comentarios, comentarioHistorial);

        // Si se rechaza una compensación ya aprobada o reservada, su cupo puede pasar a la primera en espera
        if ((Solicitud.APROBADO.equals(anterior) || eraReservada) && Solicitud.RECHAZADO.equals(nuevo)
                && AprobacionAutomaticaService.esCompensacion(guardada)) {
            promoverEspera(guardada.getEmpleado());
        }

        notificarGestionSolicitud(guardada, aprobador, comentarios);
        return new SolicitudResponseDTO(guardada);
    }

    /**
     * Cambia el estado de la solicitud: mueve el saldo, guarda el historial y, al confirmar la
     * transacción, actualiza el horario semanal. aprobador y usuario son null si lo hace el sistema.
     */
    private Solicitud aplicarCambioEstado(Solicitud solicitud, String nuevo, Empleado aprobador, Usuario usuario,
                                          String comentarios, String comentarioHistorial) {
        String anterior = solicitud.getEstado();
        TipoSaldo tipoSaldo = solicitud.getTipoSolicitud().getTipoSaldo();
        if (tipoSaldo != null) {
            if (Solicitud.APROBADO.equals(nuevo)) {
                saldoService.registrar(solicitud.getEmpleado(), tipoSaldo, TipoMovimiento.CARGO,
                        solicitud.getDiasSolicitados().negate(), Origen.SOLICITUD,
                        "Solicitud #" + solicitud.getId() + " aprobada (" + rango(solicitud) + ")",
                        usuario, solicitud, null, null, false);
            } else if (Solicitud.APROBADO.equals(anterior)) {
                saldoService.registrar(solicitud.getEmpleado(), tipoSaldo, TipoMovimiento.REVERSION,
                        solicitud.getDiasSolicitados(), Origen.SOLICITUD,
                        "Solicitud #" + solicitud.getId() + " cambiada de aprobada a rechazada",
                        usuario, solicitud, null, null, true);
            }
        }

        // Una reserva deja de serlo al decidirse; si se rechaza, sus días vuelven al horario base
        if (solicitud.estaReservada()) {
            solicitud.setReservada(false);
            if (!Solicitud.APROBADO.equals(nuevo)) {
                horarioSemanalService.liberarReserva(solicitud.getId());
            }
        }
        solicitud.setEstado(nuevo);
        solicitud.setAprobadoPor(aprobador);
        solicitud.setFechaAprobacion(LocalDateTime.now());
        if (comentarios != null && !comentarios.isBlank()) {
            solicitud.setComentarioGestion(comentarios.trim());
        }
        Solicitud guardada = solicitudRepository.save(solicitud);
        historialRepository.save(new SolicitudHistorial(guardada, anterior, nuevo, usuario, comentarioHistorial));

        // El horario semanal se actualiza cuando la transaccion se confirma
        Integer solicitudId = guardada.getId();
        boolean aplicar = Solicitud.APROBADO.equals(nuevo);
        boolean revertir = Solicitud.APROBADO.equals(anterior);
        despuesDeConfirmar(() -> {
            try {
                nuevaTransaccion.executeWithoutResult(status -> {
                    if (aplicar) {
                        solicitudRepository.findById(solicitudId).ifPresent(horarioSemanalService::aplicarSolicitudAprobada);
                    } else if (revertir) {
                        horarioSemanalService.revertirSolicitud(solicitudId);
                    }
                });
            } catch (Exception e) {
                logger.error("Error al actualizar horarios semanales: {}", e.getMessage());
            }
        });
        return guardada;
    }

    // ==================== APROBACIÓN AUTOMÁTICA ====================

    /**
     * Aplica las reglas del equipo a una compensación pendiente. Devuelve true si el equipo tiene
     * aprobación automática (la solicitud quedó aprobada, en espera o rechazada) y false si sigue
     * el flujo de siempre (la decide el supervisor).
     */
    private boolean aplicarReglasAutomaticas(Solicitud solicitud) {
        if (!AprobacionAutomaticaService.esCompensacion(solicitud) || !Solicitud.PENDIENTE.equals(solicitud.getEstado())) {
            return false;
        }
        Optional<AprobacionAutomatica> cfg = aprobacionAutomatica.bloquearConfiguracionActiva(solicitud.getEmpleado());
        if (cfg.isEmpty()) return false;
        AprobacionAutomaticaService.Resultado r = aprobacionAutomatica.evaluar(solicitud, cfg.get());
        switch (r.accion()) {
            case APROBAR -> aprobarOReservar(solicitud, r.motivo());
            case RECHAZAR -> rechazarAutomaticamente(solicitud, r.motivo());
            case ESPERA -> {
                boolean nueva = solicitud.getMotivoEspera() == null;
                solicitud.setMotivoEspera(recortar(r.motivo(), 300));
                Solicitud guardada = solicitudRepository.save(solicitud);
                if (nueva) {
                    historialRepository.save(new SolicitudHistorial(guardada, Solicitud.PENDIENTE, Solicitud.PENDIENTE,
                            null, "En sala de espera: " + r.motivo()));
                    notificarEspera(guardada, cfg.get());
                }
            }
        }
        return true;
    }

    private void rechazarAutomaticamente(Solicitud solicitud, String motivo) {
        solicitud.setMotivoEspera(null);
        Solicitud guardada = aplicarCambioEstado(solicitud, Solicitud.RECHAZADO, null, null, motivo,
                "Rechazada automáticamente: " + motivo);
        notificarGestionSolicitud(guardada, null, motivo);
    }

    /**
     * La compensación cumple las reglas: si todos sus días están en horarios publicados se aprueba;
     * si alguno está en un horario en borrador, queda reservada (ocupa cupo y bloquea el día) y se
     * aprueba al publicarse el horario o al vencer el plazo de respuesta.
     */
    private void aprobarOReservar(Solicitud solicitud, String motivo) {
        if (horarioSemanalService.todosLosDiasPublicados(solicitud)) {
            aprobarAutomaticamente(solicitud, motivo);
        } else {
            reservar(solicitud, motivo);
        }
    }

    private void reservar(Solicitud solicitud, String motivo) {
        solicitud.setReservada(true);
        solicitud.setMotivoEspera(null);
        Solicitud guardada = solicitudRepository.save(solicitud);
        String detalle = motivo == null ? "" : motivo.replace("Aprobada automáticamente", "Cumple las reglas del equipo");
        historialRepository.save(new SolicitudHistorial(guardada, Solicitud.PENDIENTE, Solicitud.PENDIENTE, null,
                "Reservada en el horario en borrador: se aprobará al publicarse. " + detalle));
        horarioSemanalService.marcarReserva(guardada);

        String plazo = aprobacionAutomatica.configuracionActiva(guardada.getEmpleado().getDepartamentoId())
                .map(c -> " (a más tardar el " + AprobacionAutomaticaService.plazoRespuesta(c, guardada.getFechaSolicitud(),
                        guardada.getFechaInicio()).format(DDMM_HORA) + ")")
                .orElse("");
        avisarColaborador(guardada, "Compensación reservada",
                "Tu compensación del " + rangoCorto(guardada) + " está reservada en el horario. Se aprobará automáticamente al "
                        + "publicarse el horario" + plazo + ". La verás en tu horario cuando se publique la semana.");
        notificarAprobadores(guardada, "Compensación reservada",
                guardada.getEmpleado().getNombre() + " tiene una compensación reservada para el " + rango(guardada)
                        + ". El día figura como reservado en el horario en borrador y se aprobará al publicarlo.");
    }

    /** La reserva se pierde (se eliminó el horario en borrador): vuelve a la sala de espera con su orden de llegada. */
    private void devolverAEspera(Solicitud solicitud) {
        solicitud.setReservada(false);
        horarioSemanalService.liberarReserva(solicitud.getId());
        solicitud.setMotivoEspera(recortar(AprobacionAutomaticaService.MOTIVO_SIN_HORARIO + " para el "
                + solicitud.getFechaInicio().format(DDMM), 300));
        Solicitud guardada = solicitudRepository.save(solicitud);
        historialRepository.save(new SolicitudHistorial(guardada, Solicitud.PENDIENTE, Solicitud.PENDIENTE, null,
                "Vuelve a la sala de espera: se eliminó el horario en borrador donde estaba reservada"));
        avisarColaborador(guardada, "Compensación en espera",
                "Se eliminó el horario en borrador donde estaba reservada tu compensación del " + rangoCorto(guardada)
                        + ". Vuelve a la sala de espera con su mismo orden de llegada y se revisará al crearse el horario.");
    }

    private void aprobarAutomaticamente(Solicitud solicitud, String motivo) {
        solicitud.setMotivoEspera(null);
        solicitud.setAprobacionAutomatica(true);
        Solicitud guardada = aplicarCambioEstado(solicitud, Solicitud.APROBADO, null, null, motivo, motivo);
        notificarGestionSolicitud(guardada, null, motivo);
        notificarAprobadores(guardada, "Compensación aprobada automáticamente",
                guardada.getEmpleado().getNombre() + " tiene una compensación aprobada automáticamente para el "
                        + rango(guardada) + ".");
    }

    /** Al liberarse un cupo, aprueba en orden de llegada las solicitudes en espera que ahora cumplen las reglas. */
    private void promoverEspera(Empleado empleado) {
        Optional<AprobacionAutomatica> cfg = aprobacionAutomatica.bloquearConfiguracionActiva(empleado);
        if (cfg.isEmpty() || !Boolean.TRUE.equals(cfg.get().getPromoverEspera())) return;
        LocalDate hoy = LocalDate.now(AprobacionAutomaticaService.LIMA);
        for (Solicitud s : solicitudRepository.findEnEsperaDeEquipo(empleado.getDepartamentoId())) {
            if (Boolean.TRUE.equals(s.getUrgente()) || !AprobacionAutomaticaService.esCompensacion(s)
                    || s.getFechaInicio().isBefore(hoy)) continue;
            TipoSaldo tipoSaldo = s.getTipoSolicitud().getTipoSaldo();
            if (tipoSaldo != null && saldoService.disponible(s.getEmpleado().getId(), tipoSaldo, s.getId())
                    .compareTo(s.getDiasSolicitados()) < 0) continue;
            AprobacionAutomaticaService.Resultado r = aprobacionAutomatica.evaluar(s, cfg.get());
            if (r.accion() == AprobacionAutomaticaService.Accion.APROBAR) {
                aprobarOReservar(s, "Aprobada automáticamente al liberarse un cupo del equipo");
            }
        }
    }

    /** Cupos de compensación del equipo del usuario para la semana de la fecha. */
    @Transactional(readOnly = true)
    public Map<String, Object> cuposCompensacion(LocalDate fecha) {
        return aprobacionAutomatica.cupos(usuarioActual.empleadoRequerido(), fecha);
    }

    // ==================== HORARIO CREADO, PUBLICADO O ELIMINADO ====================

    /**
     * Al confirmarse un cambio en una semana de horario:
     * <ul>
     *   <li>Creada (borrador): las compensaciones en espera de esas fechas se evalúan por orden de llegada;
     *       las que cumplen quedan reservadas.</li>
     *   <li>Publicada: las reservas se aprueban y las que siguen en espera se vuelven a evaluar.</li>
     *   <li>Eliminada: las reservas vuelven a la sala de espera con su orden de llegada.</li>
     * </ul>
     * Cada solicitud o equipo va en su propia transacción: si una falla, las demás siguen.
     */
    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    public void alCambiarHorarioSemanal(HorarioSemanalEvento evento) {
        try {
            switch (evento.tipo()) {
                case CREADA -> reevaluarEspera(evento.inicio(), evento.fin());
                case PUBLICADA -> {
                    List<Integer> reservas = nuevaTransaccion.execute(st -> horarioSemanalService.reservasDeSemana(evento.semanaId()));
                    for (Integer id : reservas == null ? List.<Integer>of() : reservas) {
                        enTransaccion("confirmar la reserva " + id, () -> solicitudRepository.findById(id)
                                .filter(Solicitud::estaReservada)
                                .filter(sol -> sol.getEmpleado().departamentoActivo())
                                .filter(horarioSemanalService::todosLosDiasPublicados)
                                .ifPresent(sol -> aprobarAutomaticamente(sol, "Aprobada automáticamente al publicarse el horario")));
                    }
                    reevaluarEspera(evento.inicio(), evento.fin());
                }
                case ELIMINADA -> {
                    for (Integer id : evento.reservadas()) {
                        enTransaccion("devolver a espera la reserva " + id, () -> solicitudRepository.findById(id)
                                .filter(Solicitud::estaReservada).ifPresent(this::devolverAEspera));
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Error al procesar el horario {} ({}): {}", evento.semanaId(), evento.tipo(), e.getMessage(), e);
        }
    }

    /**
     * Evalúa por orden de llegada las compensaciones en espera que se cruzan con las fechas, equipo por
     * equipo (no depende de "promover espera"): las que cumplen se aprueban o reservan, las que el equipo
     * rechaza con el cupo lleno se rechazan y las demás actualizan su motivo de espera.
     */
    private void reevaluarEspera(LocalDate inicio, LocalDate fin) {
        LocalDate hoy = LocalDate.now(AprobacionAutomaticaService.LIMA);
        List<Integer> deptos = nuevaTransaccion.execute(st -> solicitudRepository.findEnEspera().stream()
                .filter(sol -> reevaluable(sol, inicio, fin, hoy))
                .map(sol -> sol.getEmpleado().getDepartamentoId()).filter(Objects::nonNull).distinct().toList());
        for (Integer depto : deptos == null ? List.<Integer>of() : deptos) {
            enTransaccion("revisar la sala de espera del equipo " + depto, () -> {
                List<Solicitud> enEspera = solicitudRepository.findEnEsperaDeEquipo(depto).stream()
                        .filter(sol -> reevaluable(sol, inicio, fin, hoy)).toList();
                if (enEspera.isEmpty()) return;
                Optional<AprobacionAutomatica> cfg = aprobacionAutomatica.bloquearConfiguracionActiva(enEspera.get(0).getEmpleado());
                if (cfg.isEmpty()) return;
                for (Solicitud sol : enEspera) {
                    if (!Solicitud.PENDIENTE.equals(sol.getEstado()) || sol.getMotivoEspera() == null) continue;
                    TipoSaldo tipoSaldo = sol.getTipoSolicitud().getTipoSaldo();
                    if (tipoSaldo != null && saldoService.disponible(sol.getEmpleado().getId(), tipoSaldo, sol.getId())
                            .compareTo(sol.getDiasSolicitados()) < 0) continue;
                    AprobacionAutomaticaService.Resultado r = aprobacionAutomatica.evaluar(sol, cfg.get());
                    switch (r.accion()) {
                        case APROBAR -> aprobarOReservar(sol, r.motivo());
                        case RECHAZAR -> rechazarAutomaticamente(sol, r.motivo());
                        case ESPERA -> actualizarMotivoEspera(sol, r.motivo());
                    }
                }
            });
        }
    }

    private static boolean reevaluable(Solicitud s, LocalDate inicio, LocalDate fin, LocalDate hoy) {
        return AprobacionAutomaticaService.esCompensacion(s) && !Boolean.TRUE.equals(s.getUrgente())
                && s.getEmpleado().departamentoActivo()
                && !s.getFechaInicio().isBefore(hoy)
                && !s.getFechaInicio().isAfter(fin) && !s.getFechaFin().isBefore(inicio);
    }

    /** Sigue en espera: si la razón cambió, se actualiza (sin volver a avisar a nadie). */
    private void actualizarMotivoEspera(Solicitud solicitud, String motivo) {
        String nuevo = recortar(motivo, 300);
        if (Objects.equals(nuevo, solicitud.getMotivoEspera())) return;
        solicitud.setMotivoEspera(nuevo);
        Solicitud guardada = solicitudRepository.save(solicitud);
        historialRepository.save(new SolicitudHistorial(guardada, Solicitud.PENDIENTE, Solicitud.PENDIENTE, null,
                "Sigue en sala de espera: " + motivo));
    }

    private void enTransaccion(String descripcion, Runnable accion) {
        try {
            nuevaTransaccion.executeWithoutResult(st -> accion.run());
        } catch (Exception e) {
            logger.error("No se pudo {}: {}", descripcion, e.getMessage(), e);
        }
    }

    // ==================== PLAZO DE RESPUESTA ====================

    /**
     * Cada hora (minuto 20, hora de Lima):
     * <ul>
     *   <li>Equipos con aprobación automática: al vencer el plazo de respuesta las reservadas se aprueban
     *       y las que siguen en espera se rechazan; antes, a la hora configurada, se recuerda al supervisor.</li>
     *   <li>Sin aprobación automática (como antes): lo que quedó en espera y cuya fecha ya pasó se rechaza.</li>
     * </ul>
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 20 * * * *", zone = "America/Lima")
    public void seguimientoPlazos() {
        LocalDateTime ahora = LocalDateTime.now(AprobacionAutomaticaService.LIMA);
        List<Integer> ids = nuevaTransaccion.execute(st -> solicitudRepository.findPendientesConSeguimiento().stream()
                .map(Solicitud::getId).toList());
        for (Integer id : ids == null ? List.<Integer>of() : ids) {
            enTransaccion("revisar el plazo de la solicitud " + id, () -> solicitudRepository.findById(id)
                    .filter(sol -> Solicitud.PENDIENTE.equals(sol.getEstado()))
                    .ifPresent(sol -> revisarPlazo(sol, ahora)));
        }
    }

    void revisarPlazo(Solicitud s, LocalDateTime ahora) {
        // Departamento desactivado: sus solicitudes quedan como están hasta que se reactive
        if (!s.getEmpleado().departamentoActivo()) return;
        Optional<AprobacionAutomatica> cfg = AprobacionAutomaticaService.esCompensacion(s)
                ? aprobacionAutomatica.bloquearConfiguracionActiva(s.getEmpleado()) : Optional.empty();
        LocalDate hoy = ahora.toLocalDate();
        if (cfg.isEmpty()) {
            if (s.estaReservada() && !s.getFechaInicio().isAfter(hoy)) {
                aprobarAutomaticamente(s, "Aprobada automáticamente al llegar la fecha de la reserva");
            } else if ((s.getMotivoEspera() != null || Boolean.TRUE.equals(s.getUrgente())) && s.getFechaInicio().isBefore(hoy)) {
                String motivo = "No atendida antes de la fecha de inicio";
                logger.info("Sala de espera: solicitud {} vencida sin decisión", s.getId());
                rechazarAutomaticamente(s, motivo);
            }
            return;
        }
        LocalDateTime plazo = AprobacionAutomaticaService.plazoRespuesta(cfg.get(), s.getFechaSolicitud(), s.getFechaInicio());
        if (!ahora.isBefore(plazo)) {
            if (s.estaReservada()) {
                logger.info("Plazo de respuesta: reserva {} aprobada", s.getId());
                aprobarAutomaticamente(s, "Aprobada automáticamente al vencer el plazo de respuesta");
            } else if (s.getMotivoEspera() != null || Boolean.TRUE.equals(s.getUrgente())) {
                logger.info("Plazo de respuesta: solicitud {} rechazada sin decisión", s.getId());
                rechazarAutomaticamente(s, "Sin decisión dentro del plazo de respuesta");
            }
            return;
        }
        if (Boolean.TRUE.equals(s.getRecordatorioEnviado())) return;
        Optional<LocalDateTime> momento = AprobacionAutomaticaService.momentoRecordatorio(cfg.get(), s.getFechaInicio());
        if (momento.isEmpty() || ahora.isBefore(momento.get())) return;
        s.setRecordatorioEnviado(true);
        solicitudRepository.save(s);
        if (s.estaReservada()) {
            notificarAprobadores(s, "Horario sin publicar",
                    s.getEmpleado().getNombre() + " tiene una compensación reservada para el " + rango(s)
                            + " y la semana sigue sin publicarse. Se aprobará sola el " + plazo.format(DDMM_HORA) + ".");
        } else {
            notificarAprobadores(s, "Solicitud por decidir",
                    s.getEmpleado().getNombre() + " tiene una solicitud de " + s.getTipoSolicitud().getNombre().toLowerCase()
                            + " en espera para el " + rango(s) + " (" + s.getMotivoEspera() + "). Debe decidirse antes del "
                            + plazo.format(DDMM_HORA) + "; si no, se rechazará sola.");
        }
    }

    /** Todos los días a las 08:00: recuerda a los aprobadores las solicitudes en espera que empiezan mañana. */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 8 * * *", zone = "America/Lima")
    public void recordarSalaDeEspera() {
        LocalDate manana = LocalDate.now(AprobacionAutomaticaService.LIMA).plusDays(1);
        try {
            nuevaTransaccion.executeWithoutResult(status -> {
                for (Solicitud s : solicitudRepository.findEsperaHasta(manana)) {
                    if (!s.getFechaInicio().equals(manana) || !s.getEmpleado().departamentoActivo()) continue;
                    // Los equipos con aprobación automática usan su propio recordatorio (seguimientoPlazos)
                    if (AprobacionAutomaticaService.esCompensacion(s)
                            && aprobacionAutomatica.configuracionActiva(s.getEmpleado().getDepartamentoId()).isPresent()) continue;
                    logger.info("Sala de espera: recordatorio a los aprobadores de la solicitud {}", s.getId());
                    notificarAprobadores(s, "Solicitud en espera para mañana",
                            s.getEmpleado().getNombre() + " tiene una solicitud de " + s.getTipoSolicitud().getNombre().toLowerCase()
                                    + " en espera para el " + rango(s) + " (" + s.getMotivoEspera() + "). Si no se decide, se rechazará sola.");
                }
            });
        } catch (Exception e) {
            logger.error("Error al recordar la sala de espera: {}", e.getMessage());
        }
    }

    /** Turno en la fila por cupo de su equipo y semana (por orden de llegada); las demás esperas no tienen número. */
    private List<SolicitudResponseDTO> conPosiciones(List<Solicitud> solicitudes) {
        Map<Integer, Integer> posiciones = posicionesEspera();
        Map<Integer, Optional<AprobacionAutomatica>> configs = new HashMap<>();
        return solicitudes.stream().map(s -> {
            SolicitudResponseDTO dto = new SolicitudResponseDTO(s);
            dto.setPosicionEspera(posiciones.get(s.getId()));
            conPlazo(dto, s, configs);
            return dto;
        }).collect(Collectors.toList());
    }

    private SolicitudResponseDTO conPosicion(SolicitudResponseDTO dto, Solicitud s) {
        if (AprobacionAutomaticaService.esperaCupo(s) && Solicitud.PENDIENTE.equals(s.getEstado())) {
            dto.setPosicionEspera(posicionesEspera().get(s.getId()));
        }
        conPlazo(dto, s, new HashMap<>());
        return dto;
    }

    /** Hasta cuándo se decide: compensaciones pendientes de equipos con aprobación automática. */
    private void conPlazo(SolicitudResponseDTO dto, Solicitud s, Map<Integer, Optional<AprobacionAutomatica>> configs) {
        if (!Solicitud.PENDIENTE.equals(s.getEstado()) || !AprobacionAutomaticaService.esCompensacion(s)) return;
        Integer depto = s.getEmpleado().getDepartamentoId();
        if (depto == null) return;
        configs.computeIfAbsent(depto, aprobacionAutomatica::configuracionActiva).ifPresent(c ->
                dto.setPlazoRespuesta(AprobacionAutomaticaService.plazoRespuesta(c, s.getFechaSolicitud(), s.getFechaInicio())));
    }

    private Map<Integer, Integer> posicionesEspera() {
        Map<String, Integer> contador = new HashMap<>();
        Map<Integer, Integer> posiciones = new HashMap<>();
        for (Solicitud s : solicitudRepository.findEnEspera()) {
            if (!AprobacionAutomaticaService.esperaCupo(s)) continue;
            String clave = s.getEmpleado().getDepartamentoId() + "|" + AprobacionAutomaticaService.lunes(s.getFechaInicio());
            posiciones.put(s.getId(), contador.merge(clave, 1, Integer::sum));
        }
        return posiciones;
    }

    private static String recortar(String texto, int max) {
        return texto == null || texto.length() <= max ? texto : texto.substring(0, max);
    }

    // ==================== EDITAR / ELIMINAR ====================

    /** Edita fechas o motivo de una solicitud propia y pendiente. */
    @Transactional
    public SolicitudResponseDTO editarSolicitud(Integer id, Map<String, Object> payload) {
        Empleado editor = usuarioActual.empleadoRequerido();
        Solicitud solicitud = solicitudRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitud no encontrada"));
        if (!solicitud.getEmpleado().getId().equals(editor.getId()) || !Solicitud.PENDIENTE.equals(solicitud.getEstado())) {
            throw new AccesoDenegadoException("Solo puede editar sus solicitudes pendientes");
        }
        if (payload.containsKey("tipo") && payload.get("tipo") != null
                && !String.valueOf(payload.get("tipo")).equalsIgnoreCase(solicitud.getTipo())) {
            throw new IllegalArgumentException("No se puede cambiar el tipo. Elimine la solicitud y registre una nueva");
        }

        LocalDate inicio = payload.containsKey("fechaInicio")
                ? LocalDate.parse(String.valueOf(payload.get("fechaInicio"))) : solicitud.getFechaInicio();
        LocalDate fin = payload.containsKey("fechaFin")
                ? LocalDate.parse(String.valueOf(payload.get("fechaFin"))) : solicitud.getFechaFin();
        validarFechas(inicio, fin);
        validarDesdeHoy(inicio, fin);
        BigDecimal dias = calcularDias(inicio, fin);
        validarSinSolapamiento(editor.getId(), inicio, fin, solicitud.getId());
        validarNoCaeEnDescanso(editor, solicitud.getTipoSolicitud(), inicio, fin);
        validarSaldoDisponible(editor, solicitud.getTipoSolicitud(), dias, solicitud.getId());

        // Reservada con fechas nuevas: pierde la reserva (sus días vuelven al horario) y se evalúa de nuevo
        boolean cambianFechas = !inicio.equals(solicitud.getFechaInicio()) || !fin.equals(solicitud.getFechaFin());
        boolean liberada = solicitud.estaReservada() && cambianFechas;
        if (liberada) {
            solicitud.setReservada(false);
            horarioSemanalService.liberarReserva(solicitud.getId());
        }

        solicitud.setFechaInicio(inicio);
        solicitud.setFechaFin(fin);
        solicitud.setDiasSolicitados(dias);
        if (payload.containsKey("motivo")) {
            solicitud.setMotivo(payload.get("motivo") != null ? String.valueOf(payload.get("motivo")) : null);
        }
        Solicitud guardada = solicitudRepository.save(solicitud);
        historialRepository.save(new SolicitudHistorial(guardada, Solicitud.PENDIENTE, Solicitud.PENDIENTE,
                editor.getUsuario(), "Solicitud editada"));
        // Si estaba en la sala de espera o reservada, se vuelven a revisar las reglas con las fechas nuevas
        if (guardada.getMotivoEspera() != null || liberada) {
            aplicarReglasAutomaticas(guardada);
        }
        // El cupo que dejó libre la reserva puede pasar a la primera en espera
        if (liberada) {
            promoverEspera(guardada.getEmpleado());
        }
        return conPosicion(new SolicitudResponseDTO(guardada), guardada);
    }

    /** Elimina una solicitud propia y pendiente (con sus archivos). */
    @Transactional
    public void eliminarSolicitud(Integer id) {
        Empleado empleado = usuarioActual.empleadoRequerido();
        Solicitud solicitud = solicitudRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Solicitud no encontrada"));
        if (!solicitud.getEmpleado().getId().equals(empleado.getId())) {
            throw new AccesoDenegadoException("No tiene permisos para eliminar esta solicitud");
        }
        if (!Solicitud.PENDIENTE.equals(solicitud.getEstado())) {
            throw new IllegalStateException("Solo se pueden eliminar solicitudes pendientes");
        }
        // Si estaba reservada, sus días vuelven al horario y el cupo puede pasar a la primera en espera
        boolean eraReservada = solicitud.estaReservada();
        if (eraReservada) {
            horarioSemanalService.liberarReserva(solicitud.getId());
        }
        List<String> archivos = solicitud.getEvidencias().stream().map(SolicitudEvidencia::getNombreArchivo).toList();
        solicitudRepository.delete(solicitud);
        despuesDeConfirmar(() -> archivos.forEach(evidenciaService::eliminarArchivo));
        if (eraReservada) {
            solicitudRepository.flush();
            promoverEspera(empleado);
        }
        logger.info("Solicitud {} eliminada por empleado {}", id, empleado.getId());
    }

    // ==================== EVIDENCIAS E HISTORIAL ====================

    /** Evidencia visible para el solicitante, sus aprobadores, gerencia y admin. */
    @Transactional(readOnly = true)
    public Map.Entry<SolicitudEvidencia, Resource> obtenerEvidencia(Integer solicitudId, Integer evidenciaId) {
        Solicitud solicitud = solicitudRepository.findById(solicitudId)
                .orElseThrow(() -> new IllegalArgumentException("Solicitud no encontrada"));
        validarPuedeVer(solicitud);
        SolicitudEvidencia ev = evidenciaRepository.findByIdAndSolicitudId(evidenciaId, solicitudId)
                .orElseThrow(() -> new IllegalArgumentException("Evidencia no encontrada"));
        return Map.entry(ev, evidenciaService.cargar(ev));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> historial(Integer solicitudId) {
        Solicitud solicitud = solicitudRepository.findById(solicitudId)
                .orElseThrow(() -> new IllegalArgumentException("Solicitud no encontrada"));
        validarPuedeVer(solicitud);
        return historialRepository.findBySolicitudIdOrderByFechaAsc(solicitudId).stream().map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fecha", h.getFecha());
            m.put("estadoAnterior", h.getEstadoAnterior());
            m.put("estadoNuevo", h.getEstadoNuevo());
            m.put("usuario", h.getUsuario() == null ? null
                    : h.getUsuario().getEmpleado() != null ? h.getUsuario().getEmpleado().getNombre() : h.getUsuario().getUsername());
            m.put("comentario", h.getComentario());
            return m;
        }).toList();
    }

    private void validarPuedeVer(Solicitud solicitud) {
        Usuario usuario = usuarioActual.requerido();
        if (Roles.esAdmin(usuario.getRol()) || Roles.esGerencia(usuario.getRol())) return;
        Empleado actual = usuario.getEmpleado();
        if (actual != null && (actual.getId().equals(solicitud.getEmpleado().getId())
                || puedeAprobar(actual, solicitud.getEmpleado())
                || alcanceService.gestiona(usuario, solicitud.getEmpleado().getRol()))) return;
        throw new AccesoDenegadoException("No tiene permisos para ver esta solicitud");
    }

    // ==================== CATALOGOS Y CONSULTAS ====================

    @Transactional(readOnly = true)
    public List<TipoSolicitud> tiposActivos() {
        return tipoSolicitudRepository.findByActivoTrue();
    }

    @Transactional(readOnly = true)
    public List<MotivoLicencia> motivosLicencia() {
        return motivoLicenciaRepository.findByActivoTrueOrderByNombreAsc();
    }

    /** Roles cuyas solicitudes aprueba el usuario autenticado (segun reglas_aprobacion). */
    @Transactional(readOnly = true)
    public List<String> rolesACargo() {
        return reglaRepository.rolesQueAprueba(usuarioActual.empleadoRequerido().getRol());
    }

    /** Pendientes que el usuario autenticado puede aprobar. */
    @Transactional(readOnly = true)
    public List<SolicitudResponseDTO> obtenerPendientesPorAprobar() {
        Empleado aprobador = usuarioActual.empleadoRequerido();
        List<String> roles = reglaRepository.rolesQueAprueba(aprobador.getRol());
        if (roles.isEmpty()) return List.of();
        return conPosiciones(solicitudRepository.findPendientesDeRoles(roles).stream()
                .filter(s -> !s.getEmpleado().getId().equals(aprobador.getId()))
                .toList());
    }

    /** Verifica conflictos de fecha para un empleado. */
    public List<Solicitud> verificarConflictosFecha(Integer empleadoId, LocalDate fechaInicio, LocalDate fechaFin) {
        validarFechas(fechaInicio, fechaFin);
        return solicitudRepository.findConflictosPorRangoFechas(empleadoId, fechaInicio, fechaFin);
    }

    /** Verifica conflictos de fecha por rol. */
    public List<Solicitud> verificarConflictosPorRolYFechas(Integer empleadoId, String rolEmpleado, LocalDate fechaInicio, LocalDate fechaFin) {
        validarFechas(fechaInicio, fechaFin);
        return solicitudRepository.findConflictosPorRolYRangoFechas(empleadoId, rolEmpleado, fechaInicio, fechaFin);
    }

    @Transactional(readOnly = true)
    public List<SolicitudResponseDTO> obtenerMisSolicitudes(Integer empleadoId) {
        return conPosiciones(solicitudRepository.findByEmpleadoIdOrderByFechaSolicitudDesc(empleadoId));
    }

    @Transactional(readOnly = true)
    public List<SolicitudResponseDTO> obtenerPendientes() {
        return solicitudRepository.findSolicitudesPendientes()
                .stream().map(SolicitudResponseDTO::new).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<SolicitudResponseDTO> obtenerTodas() {
        return solicitudRepository.findAll()
                .stream().map(SolicitudResponseDTO::new).collect(Collectors.toList());
    }

    /** Exporta solicitudes según el tipo de reporte. */
    @Transactional(readOnly = true)
    public Map<String, Object> exportarSolicitudes(String tipoReporte, Integer empleadoId) {
        Map<String, Object> reporte = new HashMap<>();
        List<SolicitudResponseDTO> solicitudes;
        if ("mis-solicitudes".equals(tipoReporte) && empleadoId != null) {
            solicitudes = obtenerMisSolicitudes(empleadoId);
            reporte.put("titulo", "Mis Solicitudes");
        } else if ("pendientes".equals(tipoReporte)) {
            solicitudes = obtenerPendientes();
            reporte.put("titulo", "Solicitudes Pendientes");
        } else if ("historial".equals(tipoReporte)) {
            solicitudes = obtenerTodas().stream().filter(s -> !Solicitud.PENDIENTE.equals(s.getEstado())).toList();
            reporte.put("titulo", "Historial de Solicitudes");
        } else {
            solicitudes = obtenerTodas();
            reporte.put("titulo", "Todas las Solicitudes");
        }
        reporte.put("total", solicitudes.size());
        reporte.put("solicitudes", solicitudes);
        reporte.put("fecha_generacion", LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
        return reporte;
    }

    // ==================== VALIDACIONES ====================

    private TipoSolicitud obtenerTipo(String codigo) {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El tipo de solicitud es requerido");
        }
        return tipoSolicitudRepository.findByCodigo(codigo.trim().toLowerCase())
                .filter(t -> Boolean.TRUE.equals(t.getActivo()))
                .orElseThrow(() -> new IllegalArgumentException("Tipo de solicitud no valido: " + codigo + ". Use uno de: "
                        + tipoSolicitudRepository.findByActivoTrue().stream().map(TipoSolicitud::getCodigo)
                                .collect(Collectors.joining(", "))));
    }

    private void validarFechas(LocalDate inicio, LocalDate fin) {
        if (inicio == null || fin == null) {
            throw new IllegalArgumentException("Fechas requeridas");
        }
        if (inicio.isAfter(fin)) {
            throw new IllegalArgumentException("La fecha de inicio no puede ser posterior a la fecha de fin");
        }
    }

    /** La fecha de inicio y la de fin deben ser hoy o posteriores (hora de Lima). */
    static void validarDesdeHoy(LocalDate inicio, LocalDate fin) {
        LocalDate hoy = LocalDate.now(java.time.ZoneId.of("America/Lima"));
        if (inicio.isBefore(hoy)) {
            throw new IllegalArgumentException("La fecha de inicio debe ser hoy o una fecha posterior");
        }
        if (fin.isBefore(hoy)) {
            throw new IllegalArgumentException("La fecha de fin debe ser hoy o una fecha posterior");
        }
    }

    /**
     * Una solicitud que no exime del descanso semanal (compensación, permiso) no puede caer en un día de descanso:
     * la semana quedaría sin su descanso obligatorio y se gastaría saldo en un día que ya era libre.
     */
    static void validarNoCaeEnDescanso(String tipoDiaHorario, List<LocalDate> descansos) {
        if (descansos.isEmpty() || TurnoSemanaDTO.EXIMEN_DESCANSO.contains(tipoDiaHorario)) {
            return;
        }
        String fechas = descansos.stream().map(f -> f.format(DDMM)).collect(Collectors.joining(", "));
        throw new IllegalArgumentException((descansos.size() == 1 ? "El " + fechas + " es su día de descanso"
                : "Los días " + fechas + " son de descanso") + ": elija días laborables.");
    }

    private void validarNoCaeEnDescanso(Solicitud solicitud) {
        validarNoCaeEnDescanso(solicitud.getEmpleado(), solicitud.getTipoSolicitud(),
                solicitud.getFechaInicio(), solicitud.getFechaFin());
    }

    private void validarNoCaeEnDescanso(Empleado empleado, TipoSolicitud tipo, LocalDate inicio, LocalDate fin) {
        validarNoCaeEnDescanso(tipo.getTipoDiaHorario(), horarioSemanalService.diasDeDescanso(empleado.getId(), inicio, fin));
    }

    /** Dias calendario entre ambas fechas, incluidas. */
    public static BigDecimal calcularDias(LocalDate inicio, LocalDate fin) {
        return BigDecimal.valueOf(ChronoUnit.DAYS.between(inicio, fin) + 1);
    }

    private void validarSinSolapamiento(Integer empleadoId, LocalDate inicio, LocalDate fin, Integer excluirId) {
        List<Solicitud> propias = solicitudRepository.findConflictosPorRangoFechas(empleadoId, inicio, fin).stream()
                .filter(s -> excluirId == null || !s.getId().equals(excluirId))
                .toList();
        if (!propias.isEmpty()) {
            Solicitud s = propias.get(0);
            throw new IllegalStateException("Ya tiene una solicitud " + s.getEstado() + " de "
                    + s.getTipoSolicitud().getNombre().toLowerCase() + " que se cruza con esas fechas (" + rango(s) + ")");
        }
    }

    /** Bloquea la solicitud si no hay dias suficientes (saldo menos lo pendiente). */
    private void validarSaldoDisponible(Empleado empleado, TipoSolicitud tipo, BigDecimal dias, Integer excluirId) {
        TipoSaldo tipoSaldo = tipo.getTipoSaldo();
        if (tipoSaldo == null) return;
        BigDecimal disponible = saldoService.disponible(empleado.getId(), tipoSaldo, excluirId);
        if (disponible.compareTo(dias) < 0) {
            throw new IllegalStateException("No tiene " + SaldoService.nombre(tipoSaldo) + " suficientes. Disponible: "
                    + disponible.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString()
                    + " dia(s), solicitados: " + dias.stripTrailingZeros().toPlainString() + " dia(s).");
        }
    }

    private String agregarNotaConflictos(Empleado empleado, SolicitudRequestDTO request) {
        String motivo = request.getMotivo();
        if (motivo != null && motivo.contains("CONFLICTO DE FECHAS:")) {
            motivo = motivo.split("CONFLICTO DE FECHAS:")[0].trim();
        }
        List<Solicitud> conflictos = verificarConflictosPorRolYFechas(
                empleado.getId(), empleado.getRol(), request.getFechaInicio(), request.getFechaFin());
        if (conflictos.isEmpty()) return motivo;

        StringBuilder sb = new StringBuilder(motivo == null ? "" : motivo);
        sb.append("\n\nCONFLICTO DE FECHAS: Existe(n) ").append(conflictos.size())
          .append(" solicitud(es) de compañeros del mismo rol en este período:\n");
        for (Solicitud c : conflictos) {
            sb.append("- ").append(c.getEmpleado().getNombre()).append(" (").append(c.getTipo()).append(": ")
              .append(rango(c)).append(")\n");
        }
        return sb.toString();
    }

    private static String rango(Solicitud s) {
        return s.getFechaInicio().format(DATE_FORMATTER) + " - " + s.getFechaFin().format(DATE_FORMATTER);
    }

    /** "16/01" o "16/01 al 17/01". */
    private static String rangoCorto(Solicitud s) {
        return s.getFechaInicio().equals(s.getFechaFin()) ? s.getFechaInicio().format(DDMM)
                : s.getFechaInicio().format(DDMM) + " al " + s.getFechaFin().format(DDMM);
    }

    /** Aviso al colaborador: dentro del sistema (campana) y por correo. */
    private void avisarColaborador(Solicitud solicitud, String titulo, String mensaje) {
        Empleado empleado = solicitud.getEmpleado();
        avisoEmpleado.avisar(empleado, solicitud.getId(), titulo, mensaje);
        try {
            if (empleado.getEmail() != null && !empleado.getEmail().isEmpty()) {
                emailService.enviarAvisoColaborador(empleado.getEmail(), empleado.getNombre(), titulo, mensaje);
            }
        } catch (Exception e) {
            logger.error("Error enviando aviso al colaborador: {}", e.getMessage());
        }
    }

    private void despuesDeConfirmar(Runnable accion) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accion.run();
                }
            });
        } else {
            accion.run();
        }
    }

    /** Si la transaccion no se confirma, borra el archivo ya escrito en disco. */
    private void limpiarArchivoSiFalla(String nombreArchivo) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        evidenciaService.eliminarArchivo(nombreArchivo);
                    }
                }
            });
        }
    }

    // ==================== NOTIFICACIONES ====================

    private void notificarNuevaSolicitud(Empleado empleado, Solicitud solicitud) {
        try {
            List<String> rolesAprobadores = reglaRepository.rolesAprobadores(empleado.getRol());
            if (rolesAprobadores.isEmpty()) return;
            String inicio = solicitud.getFechaInicio().format(DATE_FORMATTER);
            String fin = solicitud.getFechaFin().format(DATE_FORMATTER);
            for (Empleado aprobador : empleadoRepository.findActivosPorRoles(rolesAprobadores)) {
                if (aprobador.getEmail() != null && !aprobador.getEmail().isEmpty()) {
                    emailService.enviarNotificacionNuevaSolicitud(aprobador.getEmail(), aprobador.getNombre(),
                            empleado.getNombre(), solicitud.getTipo(), inicio, fin);
                }
            }
        } catch (Exception e) {
            logger.error("Error enviando notificaciones de nueva solicitud: {}", e.getMessage());
        }
    }

    /**
     * Sala de espera de un equipo con aprobación automática: si la solicitud llegó con poca anticipación
     * (o ya pasó el momento del recordatorio) el aviso dice hasta cuándo decidir y cuenta como recordatorio.
     */
    private void notificarEspera(Solicitud solicitud, AprobacionAutomatica cfg) {
        LocalDateTime ahora = LocalDateTime.now(AprobacionAutomaticaService.LIMA);
        LocalDateTime plazo = AprobacionAutomaticaService.plazoRespuesta(cfg, solicitud.getFechaSolicitud(), solicitud.getFechaInicio());
        boolean pocaAnticipacion = AprobacionAutomaticaService.conPocaAnticipacion(cfg, solicitud.getFechaSolicitud(), solicitud.getFechaInicio());
        boolean yaEsHora = AprobacionAutomaticaService.momentoRecordatorio(cfg, solicitud.getFechaInicio())
                .map(m -> !ahora.isBefore(m)).orElse(false);
        if (!pocaAnticipacion && !yaEsHora) {
            notificarEspera(solicitud);
            return;
        }
        solicitud.setRecordatorioEnviado(true);
        solicitudRepository.save(solicitud);
        String urgencia = Boolean.TRUE.equals(solicitud.getUrgente()) ? " (urgencia: " + solicitud.getMotivoUrgencia() + ")" : "";
        notificarAprobadores(solicitud, pocaAnticipacion ? "Solicitud con poca anticipación: decidir hoy" : "Solicitud por decidir",
                solicitud.getEmpleado().getNombre() + " pide una compensación para el " + rango(solicitud) + urgencia
                        + ". Debe decidirse antes del " + plazo.format(DDMM_HORA) + "; si no, se rechazará sola.");
    }

    /** Sala de espera: aviso a los aprobadores (las urgencias, destacadas). */
    private void notificarEspera(Solicitud solicitud) {
        if (Boolean.TRUE.equals(solicitud.getUrgente())) {
            notificarAprobadores(solicitud, "Solicitud urgente por revisar",
                    solicitud.getEmpleado().getNombre() + " pide una compensación urgente para el " + rango(solicitud)
                            + ". Motivo: " + solicitud.getMotivoUrgencia());
        } else {
            notificarNuevaSolicitud(solicitud.getEmpleado(), solicitud);
        }
    }

    private void notificarAprobadores(Solicitud solicitud, String titulo, String mensaje) {
        try {
            List<String> roles = reglaRepository.rolesAprobadores(solicitud.getEmpleado().getRol());
            if (roles.isEmpty()) return;
            for (Empleado aprobador : empleadoRepository.findActivosPorRoles(roles)) {
                if (aprobador.getEmail() != null && !aprobador.getEmail().isEmpty()) {
                    emailService.enviarAvisoSolicitud(aprobador.getEmail(), aprobador.getNombre(), titulo, mensaje);
                }
            }
        } catch (Exception e) {
            logger.error("Error enviando aviso a los aprobadores: {}", e.getMessage());
        }
    }

    private void notificarGestionSolicitud(Solicitud solicitud, Empleado aprobador, String comentarios) {
        boolean aprobada = Solicitud.APROBADO.equals(solicitud.getEstado());
        String tipo = solicitud.getTipoSolicitud().getNombre().toLowerCase();
        avisoEmpleado.avisar(solicitud.getEmpleado(), solicitud.getId(),
                aprobada ? "Solicitud aprobada" : "Solicitud rechazada",
                "Tu solicitud de " + tipo + " del " + rangoCorto(solicitud) + " fue " + (aprobada ? "aprobada" : "rechazada")
                        + (aprobador != null ? " por " + aprobador.getNombre() : " automáticamente")
                        + (comentarios != null && !comentarios.isBlank() ? ". " + comentarios.trim() : "."));
        try {
            Empleado empleado = solicitud.getEmpleado();
            if (empleado.getEmail() != null && !empleado.getEmail().isEmpty()) {
                emailService.enviarNotificacionSolicitud(empleado.getEmail(), empleado.getNombre(),
                        solicitud.getTipo(), solicitud.getEstado(), comentarios,
                        solicitud.getFechaInicio().format(DATE_FORMATTER), solicitud.getFechaFin().format(DATE_FORMATTER),
                        aprobador != null ? aprobador.getNombre() : "Aprobación automática (sistema)");
            }
        } catch (Exception e) {
            logger.error("Error enviando notificación de gestión: {}", e.getMessage());
        }
    }
}
