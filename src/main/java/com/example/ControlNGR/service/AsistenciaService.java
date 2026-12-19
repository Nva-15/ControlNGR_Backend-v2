package com.example.ControlNGR.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.ControlNGR.dto.AsistenciaRequestDTO;
import com.example.ControlNGR.dto.AsistenciaResponseDTO;
import com.example.ControlNGR.dto.ReporteAsistenciaDTO;
import com.example.ControlNGR.entity.Asistencia;
import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.FeriadoLaborado;
import com.example.ControlNGR.security.AccesoDenegadoException;
import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import com.example.ControlNGR.entity.Horario;
import com.example.ControlNGR.entity.HorarioSemanalDetalle;
import com.example.ControlNGR.repository.AsistenciaRepository;
import com.example.ControlNGR.repository.EmpleadoRepository;
import com.example.ControlNGR.repository.HorarioRepository;
import com.example.ControlNGR.repository.HorarioSemanalDetalleRepository;
import java.time.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AsistenciaService {
    
    @Autowired
    private FacialService facialService;

    @Autowired
    private AsistenciaRepository asistenciaRepository;
    
    @Autowired
    private EmpleadoRepository empleadoRepository;
    
    @Autowired
    private HorarioRepository horarioRepository;

    @Autowired
    private HorarioSemanalDetalleRepository horarioSemanalDetalleRepository;

    @Autowired
    private UsuarioActual usuarioActual;

    @Autowired
    private RedService redService;

    @Autowired
    private ParametroService parametroService;

    @Autowired
    private FeriadoLaboradoService feriadoLaboradoService;

    /**
     * Registrar entrada o salida del usuario autenticado.
     * <ul>
     *   <li>La fecha y hora las pone el servidor (no el cliente).</li>
     *   <li>Solo se permite desde los segmentos de red registrados en el panel admin.</li>
     *   <li>La entrada solo se permite si el dia esta programado como laboral en su horario.</li>
     *   <li>Si el dia es feriado, se abonan automaticamente los dias de compensacion.</li>
     * </ul>
     */
    /** Minutos mínimos entre la entrada y la salida (evita marcar la salida por un doble toque). */
    static final int MINUTOS_MINIMOS_SALIDA = 1;

    static void validarSalida(LocalDateTime entrada, LocalDateTime ahora) {
        if (ahora.isBefore(entrada.plusMinutes(MINUTOS_MINIMOS_SALIDA))) {
            throw new IllegalStateException("Acaba de registrar su entrada (" + entrada.toLocalTime().withNano(0)
                    + "). Para marcar la salida espere al menos " + MINUTOS_MINIMOS_SALIDA + " minuto.");
        }
    }

    @Transactional
    public AsistenciaResponseDTO registrarAsistencia(AsistenciaRequestDTO request, String ipCliente) {
        Empleado empleado = usuarioActual.empleadoRequerido();
        if (request.getEmpleadoId() != null && !request.getEmpleadoId().equals(empleado.getId())) {
            throw new AccesoDenegadoException("Solo puede marcar su propia asistencia");
        }
        if (!Boolean.TRUE.equals(empleado.getUsuario().getTipoUsuario().getMarcaAsistencia())) {
            throw new AccesoDenegadoException("Su rol no registra asistencia");
        }
        if (!empleado.departamentoActivo()) {
            throw new AccesoDenegadoException("Su departamento está desactivado: no puede registrar asistencia.");
        }
        redService.validarIp(ipCliente);
        // Reconocimiento facial: el servidor compara el rostro capturado con el registrado
        FacialService.Verificacion verificacion = facialService.verificar(empleado, request.getDescriptor());

        LocalDateTime ahora = LocalDateTime.now();
        LocalDate fecha = ahora.toLocalDate();
        LocalTime hora = ahora.toLocalTime().withNano(0);

        Asistencia asistencia;
        FeriadoLaborado feriadoLaborado = null;

        if ("entrada".equalsIgnoreCase(request.getTipo())) {
            asistencia = asistenciaRepository.findByEmpleadoAndFecha(empleado, fecha)
                    .orElseGet(() -> new Asistencia(empleado, fecha));
            if (asistencia.getHoraEntrada() != null) {
                throw new RuntimeException("Ya se registró entrada para hoy");
            }

            LocalTime horaEntradaProgramada = obtenerEntradaProgramada(empleado, fecha);
            validarAnticipacion(hora, horaEntradaProgramada, anticipacionMinutos());
            asistencia.setHoraEntrada(hora);
            asistencia.setIpEntrada(ipCliente);
            asistencia.setMetodoEntrada(verificacion.metodo());
            asistencia.setDistanciaEntrada(verificacion.distancia());

            int tolerancia = toleranciaMinutos();
            if (horaEntradaProgramada != null && hora.isAfter(horaEntradaProgramada.plusMinutes(tolerancia))) {
                asistencia.setEstado("tardanza");
                asistencia.setObservaciones("Marcaje tarde");
            } else {
                asistencia.setEstado("presente");
            }
            agregarObservacion(asistencia, request.getObservaciones());
            asistencia = asistenciaRepository.save(asistencia);

            feriadoLaborado = feriadoLaboradoService.registrarSiEsFeriado(asistencia).orElse(null);

        } else if ("salida".equalsIgnoreCase(request.getTipo())) {
            // Turnos que cruzan la medianoche: si hoy no hay entrada, se cierra la de ayer
            asistencia = asistenciaRepository.findByEmpleadoAndFecha(empleado, fecha)
                    .filter(a -> a.getHoraEntrada() != null)
                    .or(() -> asistenciaRepository.findByEmpleadoAndFecha(empleado, fecha.minusDays(1))
                            .filter(a -> a.getHoraEntrada() != null && a.getHoraSalida() == null))
                    .orElseThrow(() -> new RuntimeException("Debe registrar entrada primero"));
            if (asistencia.getHoraSalida() != null) {
                throw new RuntimeException("Ya se registró salida para hoy");
            }
            validarSalida(LocalDateTime.of(asistencia.getFecha(), asistencia.getHoraEntrada()), ahora);
            asistencia.setHoraSalida(hora);
            asistencia.setIpSalida(ipCliente);
            asistencia.setMetodoSalida(verificacion.metodo());
            asistencia.setDistanciaSalida(verificacion.distancia());
            asistencia.setSalidaAutomatica(false);
            agregarObservacion(asistencia, request.getObservaciones());
            asistencia = asistenciaRepository.save(asistencia);
        } else {
            throw new RuntimeException("Tipo de registro inválido. Use 'entrada' o 'salida'");
        }

        AsistenciaResponseDTO dto = new AsistenciaResponseDTO(asistencia);
        if (feriadoLaborado != null) {
            dto.setFeriado(feriadoLaborado.getFeriado().getDescripcion());
            dto.setDiasCompensacionAbonados(feriadoLaborado.getDiasOtorgados());
        }
        return dto;
    }

    /**
     * Hora de entrada del turno programado para la fecha. Prioridad: horario semanal activo > horario base.
     * Si el dia no es laboral (descanso, vacaciones, etc.) o no hay horario, no se permite marcar.
     */
    private LocalTime obtenerEntradaProgramada(Empleado empleado, LocalDate fecha) {
        // Roles sin horario (configurable en el panel admin): marcan cualquier dia y no tienen tardanzas
        if (!empleado.tieneHorario()) {
            return null;
        }
        String tipoDia;
        LocalTime entrada;
        Optional<HorarioSemanalDetalle> semanal =
                horarioSemanalDetalleRepository.findHorarioActivoEmpleadoEnFecha(empleado.getId(), fecha);
        if (semanal.isPresent()) {
            tipoDia = semanal.get().getTipoDia();
            entrada = semanal.get().getHoraEntrada();
        } else {
            Optional<Horario> base = horarioRepository.findByEmpleadoIdAndDiaSemana(
                    empleado.getId(), traducirDia(fecha.getDayOfWeek().toString().toLowerCase()))
                    .filter(h -> h.vigenteEn(fecha));
            tipoDia = base.map(Horario::getTipoDia).orElse(null);
            entrada = base.map(Horario::getHoraEntrada).orElse(null);
        }
        boolean laboral = tipoDia == null || "normal".equalsIgnoreCase(tipoDia);
        if (!laboral || entrada == null) {
            throw new IllegalStateException("No tiene un turno laboral programado para hoy ("
                    + fecha.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    + (tipoDia != null && !laboral ? ", día de " + tipoDia.replace('_', ' ') : "")
                    + "). No puede marcar asistencia.");
        }
        return entrada;
    }

    /**
     * La entrada no se puede marcar antes de {@code minutos} del inicio del turno. Si la hora es posterior al
     * inicio (tardanza o turno de otro dia) no se limita. Los roles sin horario no tienen inicio de turno.
     */
    static void validarAnticipacion(LocalTime hora, LocalTime entradaProgramada, int minutos) {
        if (entradaProgramada == null) return;
        long segundosAntes = java.time.Duration.between(hora, entradaProgramada).getSeconds();
        if (segundosAntes > minutos * 60L) {
            java.time.format.DateTimeFormatter hhmm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
            throw new IllegalStateException("Aún no puede marcar su entrada: su turno empieza a las "
                    + entradaProgramada.format(hhmm) + ". Podrá marcar desde las "
                    + entradaProgramada.minusMinutes(minutos).format(hhmm)
                    + (minutos > 0 ? " (" + minutos + " min antes)." : "."));
        }
    }

    /** Minutos antes del turno desde los que se puede marcar entrada (editable en el panel admin, 5 por defecto). */
    private int anticipacionMinutos() {
        return Math.max(0, parametroService.entero(ParametroService.ANTICIPACION_ENTRADA_MINUTOS, 5));
    }

    /** Minutos de tolerancia antes de considerar tardanza (editable en el panel admin, 10 por defecto). */
    private int toleranciaMinutos() {
        return Math.max(0, parametroService.entero(ParametroService.TOLERANCIA_TARDANZA_MINUTOS, 10));
    }

    /** Configuracion de asistencia del usuario autenticado (para la pantalla de inicio). */
    @Transactional(readOnly = true)
    public Map<String, Object> miConfiguracion() {
        Empleado empleado = usuarioActual.empleadoRequerido();
        var tipo = empleado.getUsuario().getTipoUsuario();
        Map<String, Object> m = new HashMap<>();
        m.put("marcaAsistencia", Boolean.TRUE.equals(tipo.getMarcaAsistencia()));
        m.put("conHorario", tipo.tieneHorario());
        m.put("toleranciaMinutos", toleranciaMinutos());
        m.put("anticipacionMinutos", anticipacionMinutos());
        m.put("horasSalidaAutomatica", horasSalidaAutomatica());
        m.put("miRecordHabilitado", parametroService.booleano(ParametroService.MI_RECORD_HABILITADO, false));
        return m;
    }

    /** Tiempo que tiene el empleado para escribir su justificacion despues de marcar. */
    static final int MINUTOS_PARA_MENSAJE = 30;
    static final int LARGO_MENSAJE = 300;

    /**
     * Guarda la breve justificacion que el empleado escribe despues de marcar. La marcacion ya quedo
     * registrada con su hora; el mensaje solo se agrega (una vez, sobre su propia marcacion reciente).
     */
    @Transactional
    public AsistenciaResponseDTO registrarMensaje(Integer asistenciaId, String tipo, String mensaje) {
        Empleado empleado = usuarioActual.empleadoRequerido();
        Asistencia asistencia = asistenciaRepository.findById(asistenciaId)
                .orElseThrow(() -> new IllegalArgumentException("Marcación no encontrada"));
        if (!asistencia.getEmpleado().getId().equals(empleado.getId())) {
            throw new AccesoDenegadoException("Solo puede justificar sus propias marcaciones");
        }
        String texto = mensaje == null ? "" : mensaje.trim();
        if (texto.isEmpty()) throw new IllegalArgumentException("Escriba el mensaje");
        if (texto.length() > LARGO_MENSAJE) {
            throw new IllegalArgumentException("El mensaje no puede superar " + LARGO_MENSAJE + " caracteres");
        }

        boolean entrada = "entrada".equalsIgnoreCase(tipo);
        if (!entrada && !"salida".equalsIgnoreCase(tipo)) {
            throw new IllegalArgumentException("Tipo inválido. Use 'entrada' o 'salida'");
        }
        LocalTime hora = entrada ? asistencia.getHoraEntrada() : asistencia.getHoraSalida();
        if (hora == null || (!entrada && Boolean.TRUE.equals(asistencia.getSalidaAutomatica()))) {
            throw new IllegalArgumentException("No hay una marcación de " + tipo.toLowerCase() + " para justificar");
        }
        if ((entrada ? asistencia.getMensajeEntrada() : asistencia.getMensajeSalida()) != null) {
            throw new IllegalArgumentException("Ya envió un mensaje para esta marcación");
        }
        LocalDateTime marcada = LocalDateTime.of(asistencia.getFecha(), hora);
        // Salida de un turno que cruzo la medianoche
        if (!entrada && asistencia.getHoraEntrada() != null && hora.isBefore(asistencia.getHoraEntrada())) {
            marcada = marcada.plusDays(1);
        }
        if (Duration.between(marcada, LocalDateTime.now()).toMinutes() > MINUTOS_PARA_MENSAJE) {
            throw new IllegalArgumentException("El mensaje solo se puede enviar hasta " + MINUTOS_PARA_MENSAJE
                    + " minutos después de marcar");
        }

        if (entrada) asistencia.setMensajeEntrada(texto);
        else asistencia.setMensajeSalida(texto);
        return new AsistenciaResponseDTO(asistenciaRepository.save(asistencia));
    }

    private void agregarObservacion(Asistencia asistencia, String observacion) {
        if (observacion == null || observacion.trim().isEmpty()) return;
        String actuales = asistencia.getObservaciones();
        asistencia.setObservaciones(actuales == null ? observacion.trim() : actuales + " | " + observacion.trim());
    }

    // TRADUCTOR DE DIAS
    private String traducirDia(String diaIngles) {
        switch(diaIngles) {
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

    // MÉTODOS DE LECTURA (IMPORTANTE: @Transactional readOnly = true para evitar error 500)
    
    @Transactional(readOnly = true)
    public List<AsistenciaResponseDTO> obtenerTodasAsistencias() {
        return asistenciaRepository.findAll().stream()
                .map(AsistenciaResponseDTO::new)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public List<AsistenciaResponseDTO> obtenerAsistenciasPorEmpleado(Integer empleadoId) {
        return asistenciaRepository.findByEmpleadoId(empleadoId).stream()
                .map(AsistenciaResponseDTO::new)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public List<AsistenciaResponseDTO> obtenerAsistenciasPorFecha(LocalDate fecha) {
        return asistenciaRepository.findByFecha(fecha).stream()
                .map(AsistenciaResponseDTO::new)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public List<AsistenciaResponseDTO> obtenerAsistenciasPorRango(LocalDate inicio, LocalDate fin) {
        return asistenciaRepository.findByFechaBetween(inicio, fin).stream()
                .map(AsistenciaResponseDTO::new)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public List<AsistenciaResponseDTO> obtenerReporteMensual(Integer empleadoId, int year, int month) {
        return asistenciaRepository.findByEmpleadoAndMonthYear(empleadoId, year, month).stream()
                .map(AsistenciaResponseDTO::new)
                .collect(Collectors.toList());
    }
    
    /**
     * Reporte de asistencia con calculo de puntualidad. Prioriza horarios semanales si existen,
     * sino usa horario base. Los dias sin horario muestran lo que marco el colaborador ("Asistió");
     * si ese dia no marco, no se listan (era su descanso).
     */
    @Transactional(readOnly = true)
    public List<ReporteAsistenciaDTO> generarReporteAsistencia(LocalDate fechaInicio, LocalDate fechaFin) {
        List<ReporteAsistenciaDTO> reporte = new ArrayList<>();
        int tolerancia = toleranciaMinutos();

        // Obtener todas las asistencias en el rango
        List<Asistencia> asistencias = asistenciaRepository.findByFechaBetween(fechaInicio, fechaFin);
        Map<String, Asistencia> asistenciaPorDia = new HashMap<>();
        for (Asistencia a : asistencias) {
            asistenciaPorDia.putIfAbsent(a.getEmpleado().getId() + "|" + a.getFecha(), a);
        }

        // Personal cuyo rol trabaja con horario (configurable por rol en el panel admin), mas quien
        // haya marcado en el periodo aunque su rol no use horario (por ejemplo, jefaturas)
        Map<Integer, Empleado> empleados = new LinkedHashMap<>();
        for (Empleado e : empleadoRepository.findEmpleadosConHorario()) {
            empleados.put(e.getId(), e);
        }
        for (Asistencia a : asistencias) {
            if (a.getHoraEntrada() != null) {
                empleados.putIfAbsent(a.getEmpleado().getId(), a.getEmpleado());
            }
        }

        for (Empleado empleado : empleados.values()) {
            // Iterar cada dia del rango. Antes de su ingreso solo se listan los dias que marco (sin marcacion
            // no son faltas): asi una fecha de ingreso mal registrada no oculta sus marcaciones
            LocalDate ingreso = empleado.getIngreso();
            LocalDate fecha = fechaInicio;
            while (!fecha.isAfter(fechaFin)) {
                if (ingreso != null && fecha.isBefore(ingreso)) {
                    Asistencia previa = asistenciaPorDia.get(empleado.getId() + "|" + fecha);
                    if (previa == null || previa.getHoraEntrada() == null) {
                        fecha = fecha.plusDays(1);
                        continue;
                    }
                }
                String diaSemanaIngles = fecha.getDayOfWeek().toString().toLowerCase();
                String diaSemanaEsp = traducirDia(diaSemanaIngles);

                // Prioridad: horario semanal activo (no borradores ni historicos), luego horario base
                Optional<HorarioSemanalDetalle> horarioSemanalOpt =
                        horarioSemanalDetalleRepository.findHorarioActivoEmpleadoEnFecha(empleado.getId(), fecha);

                // Variables para el horario a usar
                LocalTime horaEntradaProgramada = null;
                LocalTime horaSalidaProgramada = null;
                String tipoDia = null;
                String turno = null;
                boolean tieneHorario = false;

                if (horarioSemanalOpt.isPresent()) {
                    HorarioSemanalDetalle detalle = horarioSemanalOpt.get();
                    horaEntradaProgramada = detalle.getHoraEntrada();
                    horaSalidaProgramada = detalle.getHoraSalida();
                    tipoDia = detalle.getTipoDia();
                    turno = detalle.getTurno();
                    tieneHorario = true;
                } else {
                    // Sin horario semanal activo: se usa el horario base (igual que al marcar)
                    final LocalDate dia = fecha;
                    Optional<Horario> base = horarioRepository.findByEmpleadoIdAndDiaSemana(empleado.getId(), diaSemanaEsp)
                            .filter(h -> h.vigenteEn(dia));
                    if (base.isPresent()) {
                        horaEntradaProgramada = base.get().getHoraEntrada();
                        horaSalidaProgramada = base.get().getHoraSalida();
                        tipoDia = base.get().getTipoDia();
                        turno = base.get().getTurno();
                        tieneHorario = true;
                    }
                }

                // Buscar asistencia para este empleado en esta fecha
                Asistencia asistencia = asistenciaPorDia.get(empleado.getId() + "|" + fecha);

                ReporteAsistenciaDTO dto = new ReporteAsistenciaDTO();
                dto.setEmpleadoId(empleado.getId());
                dto.setEmpleadoNombre(empleado.getNombre());
                dto.setEmpleadoRol(empleado.getRol());
                dto.setEmpleadoCargo(empleado.getCargo());
                dto.setEmpleadoDepartamento(empleado.getDepartamentoNombre());
                dto.setFecha(fecha);
                dto.setDiaSemana(diaSemanaEsp);

                if (tieneHorario) {
                    dto.setTipoDia(tipoDia);
                    dto.setTurno(turno);
                    dto.setHorarioEntradaFromTime(horaEntradaProgramada);
                    dto.setHorarioSalidaFromTime(horaSalidaProgramada);
                }

                if (tieneHorario && tipoDia != null && !"normal".equalsIgnoreCase(tipoDia)) {
                    // Dia no laboral (descanso, compensado, vacaciones, permiso)
                    String tipoFormateado = tipoDia.substring(0, 1).toUpperCase()
                            + tipoDia.substring(1).toLowerCase();
                    dto.setEstado(tipoFormateado);
                    dto.setMinutosRetraso(null);
                } else if (!tieneHorario) {
                    // Sin horario: se muestra lo que marco; sin marcacion el dia no se lista
                    if (asistencia != null && asistencia.getHoraEntrada() != null) {
                        copiarMarcacion(dto, asistencia);
                        dto.setEstado("Asistió");
                    } else if (asistencia != null && "permiso".equalsIgnoreCase(asistencia.getEstado())) {
                        dto.setEstado("Permiso");
                        dto.setObservaciones(asistencia.getObservaciones());
                    }
                    dto.setMinutosRetraso(null);
                } else {
                    // Dia laboral normal
                    if (asistencia != null && asistencia.getHoraEntrada() != null) {
                        copiarMarcacion(dto, asistencia);

                        // Calcular retraso
                        if (horaEntradaProgramada != null) {
                            long minutos = Duration.between(
                                    horaEntradaProgramada, asistencia.getHoraEntrada()
                            ).toMinutes();

                            if (minutos > tolerancia) {
                                dto.setEstado("Tardanza");
                                dto.setMinutosRetraso(minutos);
                            } else {
                                dto.setEstado("A tiempo");
                                dto.setMinutosRetraso(0L);
                            }
                        } else {
                            dto.setEstado("A tiempo");
                            dto.setMinutosRetraso(0L);
                        }
                    } else if (asistencia != null && "permiso".equalsIgnoreCase(asistencia.getEstado())) {
                        dto.setEstado("Permiso");
                        dto.setObservaciones(asistencia.getObservaciones());
                        dto.setMinutosRetraso(null);
                    } else {
                        // Sin asistencia en dia laboral
                        if (!fecha.isAfter(LocalDate.now())) {
                            dto.setEstado("Falta");
                        } else {
                            dto.setEstado("Pendiente");
                        }
                        dto.setMinutosRetraso(null);
                    }
                }

                if (dto.getEstado() != null) {
                    reporte.add(dto);
                }
                fecha = fecha.plusDays(1);
            }
        }

        return reporte;
    }

    private static void copiarMarcacion(ReporteAsistenciaDTO dto, Asistencia asistencia) {
        dto.setHoraEntradaRealFromTime(asistencia.getHoraEntrada());
        dto.setHoraSalidaRealFromTime(asistencia.getHoraSalida());
        dto.setObservaciones(asistencia.getObservaciones());
        dto.setSalidaAutomatica(asistencia.getSalidaAutomatica());
        dto.setMensajeEntrada(asistencia.getMensajeEntrada());
        dto.setMensajeSalida(asistencia.getMensajeSalida());
    }

    /** Horas despues de la entrada en que se registra la salida automatica (editable en el panel admin). */
    private int horasSalidaAutomatica() {
        int h = parametroService.entero(ParametroService.SALIDA_AUTOMATICA_HORAS, 12);
        return Math.min(23, Math.max(1, h));
    }

    /**
     * Cierra las jornadas que siguen abiertas pasadas N horas de la entrada (12 por defecto):
     * registra la salida a la hora de entrada + N (por ejemplo entrada 17:00 → salida 05:00 del dia
     * siguiente), marcada como automatica. Asi el colaborador no queda con una salida pendiente.
     * Corre cada 5 minutos y al iniciar el sistema (por si estuvo apagado).
     *
     * @return cantidad de jornadas cerradas
     */
    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    @Transactional
    public int verificarSalidasAutomaticas() {
        int horas = horasSalidaAutomatica();
        LocalDateTime ahora = LocalDateTime.now();
        int cerradas = 0;
        for (Asistencia asistencia : asistenciaRepository.findAsistenciasConSalidaPendiente()) {
            LocalDateTime entrada = LocalDateTime.of(asistencia.getFecha(), asistencia.getHoraEntrada());
            LocalDateTime salida = entrada.plusHours(horas);
            if (ahora.isBefore(salida)) continue;
            asistencia.setHoraSalida(salida.toLocalTime().withNano(0));
            asistencia.setSalidaAutomatica(true);
            agregarObservacion(asistencia, "Salida automática: no marcó salida en " + horas + " h");
            asistenciaRepository.save(asistencia);
            cerradas++;
        }
        return cerradas;
    }
}
