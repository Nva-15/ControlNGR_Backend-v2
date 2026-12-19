package com.example.ControlNGR.service;

import com.example.ControlNGR.dto.SaldoResumenDTO;
import com.example.ControlNGR.entity.*;
import com.example.ControlNGR.entity.MovimientoSaldo.Origen;
import com.example.ControlNGR.entity.MovimientoSaldo.TipoMovimiento;
import com.example.ControlNGR.repository.*;
import com.example.ControlNGR.security.IpMatcher;
import com.example.ControlNGR.security.Roles;
import com.example.ControlNGR.security.UsuarioActual;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Operaciones del panel maestro (solo rol admin). */
@Service
public class AdminService {

    private final SegmentoRedRepository segmentoRepository;
    private final DiaFeriadoRepository feriadoRepository;
    private final DepartamentoRepository departamentoRepository;
    private final TipoUsuarioRepository tipoUsuarioRepository;
    private final ReglaAprobacionRepository reglaRepository;
    private final TipoSolicitudRepository tipoSolicitudRepository;
    private final MotivoLicenciaRepository motivoLicenciaRepository;
    private final UsuarioRepository usuarioRepository;
    private final EmpleadoRepository empleadoRepository;
    private final SaldoService saldoService;
    private final UsuarioService usuarioService;
    private final UsuarioActual usuarioActual;
    private final HorarioSemanalService horarioSemanalService;
    private final VacacionesService vacacionesService;
    private final PuestoRepository puestoRepository;
    private final ReglaAlcanceRepository reglaAlcanceRepository;
    private final AlcanceEmpleadoRepository alcanceEmpleadoRepository;
    private final TiposAccesoCarga tiposAccesoCarga;

    public AdminService(SegmentoRedRepository segmentoRepository, DiaFeriadoRepository feriadoRepository,
                        DepartamentoRepository departamentoRepository, TipoUsuarioRepository tipoUsuarioRepository,
                        ReglaAprobacionRepository reglaRepository, TipoSolicitudRepository tipoSolicitudRepository,
                        MotivoLicenciaRepository motivoLicenciaRepository, UsuarioRepository usuarioRepository,
                        EmpleadoRepository empleadoRepository, SaldoService saldoService,
                        UsuarioService usuarioService, UsuarioActual usuarioActual,
                        HorarioSemanalService horarioSemanalService, VacacionesService vacacionesService,
                        PuestoRepository puestoRepository, ReglaAlcanceRepository reglaAlcanceRepository,
                        AlcanceEmpleadoRepository alcanceEmpleadoRepository, TiposAccesoCarga tiposAccesoCarga) {
        this.segmentoRepository = segmentoRepository;
        this.feriadoRepository = feriadoRepository;
        this.departamentoRepository = departamentoRepository;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
        this.reglaRepository = reglaRepository;
        this.tipoSolicitudRepository = tipoSolicitudRepository;
        this.motivoLicenciaRepository = motivoLicenciaRepository;
        this.usuarioRepository = usuarioRepository;
        this.empleadoRepository = empleadoRepository;
        this.saldoService = saldoService;
        this.usuarioService = usuarioService;
        this.usuarioActual = usuarioActual;
        this.horarioSemanalService = horarioSemanalService;
        this.vacacionesService = vacacionesService;
        this.puestoRepository = puestoRepository;
        this.reglaAlcanceRepository = reglaAlcanceRepository;
        this.alcanceEmpleadoRepository = alcanceEmpleadoRepository;
        this.tiposAccesoCarga = tiposAccesoCarga;
    }

    // ==================== ASISTENCIA Y HORARIOS POR ROL ====================

    /** Roles del personal con su configuracion de asistencia y cuantos empleados activos tienen. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> rolesAsistencia() {
        Map<String, Long> activos = new HashMap<>();
        for (Empleado e : empleadoRepository.findHabilitados()) {
            if (e.getRol() != null) activos.merge(e.getRol().toLowerCase(), 1L, Long::sum);
        }
        return tipoUsuarioRepository.findAllByOrderByNivelJerarquiaDesc().stream()
                .filter(t -> !Boolean.TRUE.equals(t.getEsSistema()))
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("codigo", t.getCodigo());
                    m.put("nombre", t.getNombre());
                    m.put("activo", t.getActivo());
                    m.put("marcaAsistencia", Boolean.TRUE.equals(t.getMarcaAsistencia()));
                    m.put("conHorario", t.tieneHorario());
                    m.put("empleados", activos.getOrDefault(t.getCodigo().toLowerCase(), 0L));
                    return m;
                })
                .toList();
    }

    /**
     * Configura un rol: si marca asistencia y si trabaja con horario (aparece en Horarios y en el reporte).
     * Trabajar con horario implica marcar asistencia; quien no marca tampoco tiene horario.
     */
    @Transactional
    public List<Map<String, Object>> configurarRolAsistencia(Integer id, Boolean marcaAsistencia, Boolean conHorario) {
        TipoUsuario t = tipoUsuarioRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Rol no encontrado"));
        if (Boolean.TRUE.equals(t.getEsSistema())) {
            throw new IllegalArgumentException("El rol del administrador no marca asistencia");
        }
        aplicarAsistencia(t, marcaAsistencia, conHorario);
        tipoUsuarioRepository.save(t);
        if (t.tieneHorario()) {
            // El personal de un rol que pasa a tener horario entra a la semana vigente y las futuras
            horarioSemanalService.incorporarFaltantes();
        }
        return rolesAsistencia();
    }

    private void aplicarAsistencia(TipoUsuario t, Boolean marcaAsistencia, Boolean conHorario) {
        if (marcaAsistencia != null) t.setMarcaAsistencia(marcaAsistencia);
        if (conHorario != null) t.setConHorario(conHorario);
        if (Boolean.TRUE.equals(conHorario)) t.setMarcaAsistencia(true);
        if (!Boolean.TRUE.equals(t.getMarcaAsistencia())) t.setConHorario(false);
    }

    // ==================== SEGMENTOS DE RED ====================

    @Transactional(readOnly = true)
    public List<SegmentoRed> segmentos() {
        return segmentoRepository.findAll();
    }

    @Transactional
    public SegmentoRed guardarSegmento(Integer id, Map<String, Object> d) {
        SegmentoRed s = id == null ? new SegmentoRed()
                : segmentoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Segmento no encontrado"));
        String patron = texto(d, "patron");
        if (patron != null) {
            patron = patron.trim();
            if (!IpMatcher.patronValido(patron)) {
                throw new IllegalArgumentException("Patron no valido. Use por ejemplo 10.92.104.% , 10.92.104.0/24 o una IP exacta");
            }
            if (!patron.equals(s.getPatron()) && segmentoRepository.existsByPatron(patron)) {
                throw new IllegalArgumentException("El segmento " + patron + " ya esta registrado");
            }
            s.setPatron(patron);
        }
        if (texto(d, "nombre") != null) s.setNombre(texto(d, "nombre").trim());
        if (d.containsKey("descripcion")) s.setDescripcion(texto(d, "descripcion"));
        if (d.get("activo") != null) s.setActivo(bool(d, "activo"));
        requerido(s.getNombre(), "El nombre es requerido");
        requerido(s.getPatron(), "El patron es requerido");
        return segmentoRepository.save(s);
    }

    @Transactional
    public void eliminarSegmento(Integer id) {
        segmentoRepository.deleteById(id);
    }

    // ==================== FERIADOS ====================

    @Transactional(readOnly = true)
    public List<DiaFeriado> feriados(Integer anio) {
        return anio != null ? feriadoRepository.findByAnio(anio) : feriadoRepository.findAllByOrderByFechaAsc();
    }

    @Transactional
    public DiaFeriado guardarFeriado(Integer id, Map<String, Object> d) {
        DiaFeriado f = id == null ? new DiaFeriado()
                : feriadoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Feriado no encontrado"));
        if (texto(d, "fecha") != null) {
            LocalDate fecha = LocalDate.parse(texto(d, "fecha"));
            if (!fecha.equals(f.getFecha()) && feriadoRepository.existsByFecha(fecha)) {
                throw new IllegalArgumentException("Ya existe un feriado el " + fecha);
            }
            f.setFecha(fecha);
        }
        if (texto(d, "descripcion") != null) f.setDescripcion(texto(d, "descripcion").trim());
        if (texto(d, "tipo") != null) f.setTipo(texto(d, "tipo").trim());
        if (d.get("activo") != null) f.setActivo(bool(d, "activo"));
        if (f.getFecha() == null) throw new IllegalArgumentException("La fecha es requerida");
        requerido(f.getDescripcion(), "La descripcion es requerida");
        return feriadoRepository.save(f);
    }

    /**
     * Copia los feriados de un año a otro. Mismo dia y mes, salvo Jueves y Viernes Santo, que se
     * recalculan con la Pascua del año destino. No duplica: se omiten las fechas que ya son feriado
     * y los que ya existen con la misma descripcion en el año destino.
     *
     * @param simular true: solo devuelve la vista previa sin guardar
     * @param ids     feriados del año origen a copiar (null = todos los que se pueden copiar)
     */
    @Transactional
    public Map<String, Object> copiarFeriados(Integer origen, Integer destino, boolean simular, Collection<Integer> ids) {
        if (origen == null || destino == null) throw new IllegalArgumentException("Indique el año de origen y el de destino");
        if (origen < 2000 || origen > 2100 || destino < 2000 || destino > 2100) throw new IllegalArgumentException("Año fuera de rango");
        if (origen.equals(destino)) throw new IllegalArgumentException("El año de destino debe ser distinto al de origen");

        List<DiaFeriado> fuente = feriadoRepository.findByAnio(origen);
        if (fuente.isEmpty()) throw new IllegalArgumentException("No hay feriados registrados en " + origen);
        List<DiaFeriado> existentes = feriadoRepository.findByAnio(destino);
        Set<LocalDate> fechasOcupadas = new HashSet<>();
        Set<String> descripciones = new HashSet<>();
        existentes.forEach(f -> { fechasOcupadas.add(f.getFecha()); descripciones.add(FeriadoFechas.normalizar(f.getDescripcion())); });

        List<Map<String, Object>> items = new ArrayList<>();
        int creados = 0;
        for (DiaFeriado f : fuente) {
            LocalDate nueva = FeriadoFechas.enAnio(f.getFecha(), f.getDescripcion(), destino);
            String estado;
            if (nueva == null) estado = "fecha_invalida";
            else if (descripciones.contains(FeriadoFechas.normalizar(f.getDescripcion())) && fechasOcupadas.contains(nueva)) estado = "existe";
            else if (fechasOcupadas.contains(nueva)) estado = "fecha_ocupada";
            else if (descripciones.contains(FeriadoFechas.normalizar(f.getDescripcion()))
                    && FeriadoFechas.desfaseSemanaSanta(f.getDescripcion()) != null) estado = "existe";
            else estado = "nuevo";

            boolean seleccionado = ids == null || ids.contains(f.getId());
            if ("nuevo".equals(estado) && seleccionado && !simular) {
                DiaFeriado copia = new DiaFeriado();
                copia.setFecha(nueva);
                copia.setDescripcion(f.getDescripcion());
                copia.setTipo(f.getTipo());
                copia.setActivo(f.getActivo());
                feriadoRepository.save(copia);
                fechasOcupadas.add(nueva);
                creados++;
                estado = "copiado";
            } else if ("nuevo".equals(estado) && !seleccionado && !simular) {
                estado = "no_seleccionado";
            }

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", f.getId());
            m.put("descripcion", f.getDescripcion());
            m.put("tipo", f.getTipo());
            m.put("activo", f.getActivo());
            m.put("fechaOrigen", f.getFecha().toString());
            m.put("fechaNueva", nueva != null ? nueva.toString() : null);
            m.put("movil", FeriadoFechas.desfaseSemanaSanta(f.getDescripcion()) != null);
            m.put("estado", estado);
            items.add(m);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("origen", origen);
        r.put("destino", destino);
        r.put("creados", creados);
        r.put("items", items);
        return r;
    }

    /** Elimina el feriado; si ya tiene feriados laborados registrados solo se desactiva. */
    @Transactional
    public String eliminarFeriado(Integer id) {
        DiaFeriado f = feriadoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Feriado no encontrado"));
        try {
            feriadoRepository.delete(f);
            feriadoRepository.flush();
            return "Feriado eliminado";
        } catch (Exception e) {
            throw new IllegalStateException("El feriado tiene registros de feriados laborados. Desactívelo en lugar de eliminarlo");
        }
    }

    // ==================== DEPARTAMENTOS ====================

    @Transactional(readOnly = true)
    public List<Departamento> departamentos() {
        return departamentoRepository.findAllByOrderByNombreAsc();
    }

    @Transactional
    public Departamento guardarDepartamento(Integer id, Map<String, Object> d) {
        Departamento dep = id == null ? new Departamento()
                : departamentoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Departamento no encontrado"));
        String nombre = texto(d, "nombre");
        if (nombre != null) {
            nombre = nombre.trim();
            if (!nombre.equalsIgnoreCase(dep.getNombre()) && departamentoRepository.existsByNombreIgnoreCase(nombre)) {
                throw new IllegalArgumentException("Ya existe un departamento con ese nombre");
            }
            dep.setNombre(nombre);
        }
        if (d.containsKey("descripcion")) dep.setDescripcion(texto(d, "descripcion"));
        if (d.containsKey("responsableId")) {
            Integer resp = entero(d, "responsableId");
            if (resp != null && !resp.equals(dep.getResponsableId())) {
                Empleado responsable = empleadoRepository.findById(resp)
                        .orElseThrow(() -> new IllegalArgumentException("Empleado responsable no encontrado"));
                // Alguien de otro departamento desactivado no puede ingresar: no se le asigna como responsable
                if (!responsable.departamentoActivo() && !java.util.Objects.equals(responsable.getDepartamentoId(), dep.getId())) {
                    throw new IllegalArgumentException(responsable.getNombre()
                            + " pertenece a un departamento desactivado: no puede ser responsable de otro.");
                }
            }
            dep.setResponsableId(resp);
        }
        aplicarOrganigrama(dep, d);
        boolean estabaInactivo = dep.getId() != null && !Boolean.TRUE.equals(dep.getActivo());
        if (d.get("activo") != null) dep.setActivo(bool(d, "activo"));
        requerido(dep.getNombre(), "El nombre es requerido");
        Departamento guardado = departamentoRepository.saveAndFlush(dep);
        if (estabaInactivo && Boolean.TRUE.equals(guardado.getActivo())) {
            // Al reactivarlo su personal vuelve de inmediato a la semana vigente y las futuras (sin esperar a las 00:20)
            guardado.setIncorporadosAlHorario(horarioSemanalService.incorporarDepartamento(guardado.getId()));
            // ...y se abonan las vacaciones que cumplió mientras estuvo desactivado (sin esperar a las 00:15)
            guardado.setVacacionesAbonadas(vacacionesService.procesarAniversariosDepartamento(guardado.getId(), LocalDate.now()));
        }
        return guardado;
    }

    /** Fila, orden, color e ícono del departamento en el organigrama. Uno nuevo va al final de la fila secundaria. */
    private void aplicarOrganigrama(Departamento dep, Map<String, Object> d) {
        if (d.containsKey("organigramaFila")) {
            String fila = texto(d, "organigramaFila");
            fila = fila == null ? "SECUNDARIA" : fila.trim().toUpperCase();
            if (!fila.equals("PRINCIPAL") && !fila.equals("SECUNDARIA")) {
                throw new IllegalArgumentException("La fila del organigrama debe ser principal o secundaria");
            }
            dep.setOrganigramaFila(fila);
        }
        Integer orden = entero(d, "organigramaOrden");
        if (orden != null) {
            if (orden < 1 || orden > 999) throw new IllegalArgumentException("El orden del organigrama va de 1 a 999");
            dep.setOrganigramaOrden(orden);
        } else if (dep.getId() == null) {
            dep.setOrganigramaOrden(departamentoRepository.findAll().stream()
                    .mapToInt(x -> x.getOrganigramaOrden() == null ? 0 : x.getOrganigramaOrden()).max().orElse(0) + 1);
        }
        if (d.containsKey("organigramaColor")) {
            String color = texto(d, "organigramaColor");
            color = color == null || color.isBlank() ? null : color.trim().toLowerCase();
            if (color != null && !color.matches("^#[0-9a-f]{6}$")) {
                throw new IllegalArgumentException("El color del organigrama no es válido");
            }
            dep.setOrganigramaColor(color);
        }
        if (d.containsKey("organigramaIcono")) {
            String icono = texto(d, "organigramaIcono");
            icono = icono == null || icono.isBlank() ? null : icono.trim();
            if (icono != null && !icono.matches("^bi-[a-z0-9-]{1,36}$")) {
                throw new IllegalArgumentException("El ícono del organigrama no es válido");
            }
            dep.setOrganigramaIcono(icono);
        }
    }

    // ==================== ROLES Y APROBACIONES ====================

    @Transactional(readOnly = true)
    public List<TipoUsuario> tiposUsuario() {
        return tipoUsuarioRepository.findAllByOrderByNivelJerarquiaDesc();
    }

    /**
     * Codigo de un rol a partir de su nombre: minusculas, sin tildes, todo lo que no sea a-z0-9 pasa a "_",
     * sin "_" repetidos ni en los extremos, maximo 20 caracteres. No se edita despues (lo usa la seguridad).
     */
    public static String codigoDesde(String nombre) {
        String s = java.text.Normalizer.normalize(nombre == null ? "" : nombre, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (s.length() > 20) s = s.substring(0, 20).replaceAll("_+$", "");
        return s;
    }

    /** Crea un rol nuevo desde el panel; su codigo sale del nombre. */
    @Transactional
    public TipoUsuario crearTipoUsuario(Map<String, Object> d) {
        String nombre = texto(d, "nombre") == null ? "" : texto(d, "nombre").trim();
        String codigo = codigoDesde(nombre);
        if (nombre.isEmpty() || codigo.isEmpty()) throw new IllegalArgumentException("El nombre del rol es obligatorio");
        boolean existe = tipoUsuarioRepository.findAll().stream().anyMatch(t ->
                t.getCodigo().equalsIgnoreCase(codigo) || t.getNombre().trim().equalsIgnoreCase(nombre));
        if (existe) throw new IllegalArgumentException("Ya existe un rol con ese nombre o código");
        TipoUsuario t = new TipoUsuario();
        t.setCodigo(codigo);
        t.setNombre(nombre);
        t.setEsSistema(false);
        t.setActivo(true);
        if (d.containsKey("descripcion")) t.setDescripcion(texto(d, "descripcion"));
        if (d.get("nivelJerarquia") != null) t.setNivelJerarquia(entero(d, "nivelJerarquia"));
        if (d.get("puedeSolicitar") != null) t.setPuedeSolicitar(bool(d, "puedeSolicitar"));
        t.setTipoAcceso(d.get("tipoAcceso") != null ? tipoAcceso(d) : com.example.ControlNGR.security.TipoAcceso.PERSONAL);
        aplicarAsistencia(t, d.get("marcaAsistencia") != null ? bool(d, "marcaAsistencia") : null,
                d.get("conHorario") != null ? bool(d, "conHorario") : null);
        TipoUsuario guardado = tipoUsuarioRepository.save(t);
        tiposAccesoCarga.recargar();
        return guardado;
    }

    /** Edita atributos de un rol existente (el codigo no se cambia porque lo usa la seguridad). */
    @Transactional
    public TipoUsuario actualizarTipoUsuario(Integer id, Map<String, Object> d) {
        TipoUsuario t = rolEditable(id);
        if (d.get("tipoAcceso") != null) {
            com.example.ControlNGR.security.TipoAcceso nuevo = tipoAcceso(d);
            if (nuevo != t.getTipoAcceso() && !nuevo.esGestion() && reglaRepository.existsByAprobadorId(t.getId())) {
                throw new IllegalArgumentException("Primero quite a quién gestiona " + t.getNombre());
            }
            t.setTipoAcceso(nuevo);
        }
        if (texto(d, "nombre") != null) t.setNombre(texto(d, "nombre").trim());
        if (d.containsKey("descripcion")) t.setDescripcion(texto(d, "descripcion"));
        if (d.get("nivelJerarquia") != null) t.setNivelJerarquia(entero(d, "nivelJerarquia"));
        if (d.get("puedeSolicitar") != null) t.setPuedeSolicitar(bool(d, "puedeSolicitar"));
        if (d.get("marcaAsistencia") != null || d.get("conHorario") != null) {
            aplicarAsistencia(t, d.get("marcaAsistencia") != null ? bool(d, "marcaAsistencia") : null,
                    d.get("conHorario") != null ? bool(d, "conHorario") : null);
        }
        if (d.get("activo") != null) t.setActivo(bool(d, "activo"));
        TipoUsuario guardado = tipoUsuarioRepository.save(t);
        tiposAccesoCarga.recargar();
        return guardado;
    }

    /** Elimina un rol sin personas ni puestos, junto con sus reglas de aprobacion y de alcance. */
    @Transactional
    public void eliminarTipoUsuario(Integer id) {
        TipoUsuario t = rolEditable(id);
        long personas = usuarioRepository.countByTipoUsuarioId(id);
        if (personas > 0) {
            throw new IllegalArgumentException("No se puede eliminar: " + personas + " persona(s) tienen este rol");
        }
        if (puestoRepository.countByTipoUsuarioId(id) > 0) {
            throw new IllegalArgumentException("No se puede eliminar: el rol tiene puestos. Elimínelos o muévalos primero");
        }
        reglaRepository.borrarPorRol(id);
        reglaAlcanceRepository.borrarPorRol(id);
        alcanceEmpleadoRepository.borrarPorRol(id);
        tipoUsuarioRepository.delete(t);
        tiposAccesoCarga.recargar();
    }

    private TipoUsuario rolEditable(Integer id) {
        TipoUsuario t = tipoUsuarioRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Rol no encontrado"));
        if (Boolean.TRUE.equals(t.getEsSistema())) {
            throw new IllegalArgumentException("El rol del administrador no se puede modificar");
        }
        return t;
    }

    private static com.example.ControlNGR.security.TipoAcceso tipoAcceso(Map<String, Object> d) {
        try {
            return com.example.ControlNGR.security.TipoAcceso.valueOf(d.get("tipoAcceso").toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de acceso no válido");
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> reglasAprobacion() {
        return reglaRepository.findAll().stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("solicitanteId", r.getSolicitante().getId());
            m.put("solicitante", r.getSolicitante().getCodigo());
            m.put("aprobadorId", r.getAprobador().getId());
            m.put("aprobador", r.getAprobador().getCodigo());
            m.put("activo", r.getActivo());
            return m;
        }).toList();
    }

    @Transactional
    public ReglaAprobacion crearRegla(Integer solicitanteId, Integer aprobadorId) {
        TipoUsuario sol = tipoUsuarioRepository.findById(solicitanteId)
                .orElseThrow(() -> new IllegalArgumentException("Rol solicitante no encontrado"));
        TipoUsuario apr = tipoUsuarioRepository.findById(aprobadorId)
                .orElseThrow(() -> new IllegalArgumentException("Rol aprobador no encontrado"));
        if (Boolean.TRUE.equals(sol.getEsSistema()) || Boolean.TRUE.equals(apr.getEsSistema())) {
            throw new IllegalArgumentException("El administrador no participa en las aprobaciones");
        }
        if (reglaRepository.existsBySolicitanteIdAndAprobadorId(solicitanteId, aprobadorId)) {
            throw new IllegalArgumentException("La regla ya existe");
        }
        ReglaAprobacion r = new ReglaAprobacion();
        r.setSolicitante(sol);
        r.setAprobador(apr);
        return reglaRepository.save(r);
    }

    @Transactional
    public void eliminarRegla(Integer id) {
        reglaRepository.deleteById(id);
    }

    // ==================== CATALOGOS DE SOLICITUDES ====================

    @Transactional(readOnly = true)
    public List<TipoSolicitud> tiposSolicitud() {
        return tipoSolicitudRepository.findAll();
    }

    /** Edita nombre, descripcion, si exige evidencia y si esta activo (el saldo que descuenta es fijo). */
    @Transactional
    public TipoSolicitud actualizarTipoSolicitud(Integer id, Map<String, Object> d) {
        TipoSolicitud t = tipoSolicitudRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Tipo de solicitud no encontrado"));
        if (texto(d, "nombre") != null) t.setNombre(texto(d, "nombre").trim());
        if (d.containsKey("descripcion")) t.setDescripcion(texto(d, "descripcion"));
        if (d.get("requiereEvidencia") != null) t.setRequiereEvidencia(bool(d, "requiereEvidencia"));
        if (d.get("activo") != null) t.setActivo(bool(d, "activo"));
        return tipoSolicitudRepository.save(t);
    }

    @Transactional(readOnly = true)
    public List<MotivoLicencia> motivosLicencia() {
        return motivoLicenciaRepository.findAll();
    }

    @Transactional
    public MotivoLicencia guardarMotivoLicencia(Integer id, Map<String, Object> d) {
        MotivoLicencia m = id == null ? new MotivoLicencia()
                : motivoLicenciaRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Motivo no encontrado"));
        if (texto(d, "nombre") != null) m.setNombre(texto(d, "nombre").trim());
        if (d.containsKey("descripcion")) m.setDescripcion(texto(d, "descripcion"));
        if (d.get("activo") != null) m.setActivo(bool(d, "activo"));
        requerido(m.getNombre(), "El nombre es requerido");
        return motivoLicenciaRepository.save(m);
    }

    // ==================== USUARIOS ====================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> usuarios() {
        return usuarioRepository.findAll().stream().map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("username", u.getUsername());
            m.put("rol", u.getRol());
            m.put("rolNombre", u.getTipoUsuario().getNombre());
            m.put("activo", u.getActivo());
            m.put("debeCambiarPassword", u.getDebeCambiarPassword());
            m.put("ultimoAcceso", u.getUltimoAcceso());
            Empleado e = u.getEmpleado();
            m.put("empleadoId", e != null ? e.getId() : null);
            m.put("empleadoNombre", e != null ? e.getNombre() : null);
            m.put("departamento", e != null ? e.getDepartamentoNombre() : null);
            m.put("empleadoActivo", e != null ? e.getActivo() : null);
            return m;
        }).toList();
    }

    @Transactional
    public Usuario cambiarRol(Integer usuarioId, String rol) {
        Usuario u = usuarioNoAdmin(usuarioId);
        u.setTipoUsuario(usuarioService.tipoPersonal(rol));
        return usuarioRepository.save(u);
    }

    @Transactional
    public Usuario cambiarEstadoUsuario(Integer usuarioId, boolean activo) {
        Usuario u = usuarioNoAdmin(usuarioId);
        u.setActivo(activo);
        return usuarioRepository.save(u);
    }

    @Transactional
    public Usuario restablecerPassword(Integer usuarioId, String nueva) {
        Usuario u = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        return usuarioService.restablecerPassword(u, nueva);
    }

    private Usuario usuarioNoAdmin(Integer usuarioId) {
        Usuario u = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
        if (Roles.esAdmin(u.getRol())) {
            throw new IllegalArgumentException("La cuenta de administrador no se puede modificar desde aqui");
        }
        return u;
    }

    // ==================== SALDOS ====================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> saldosTodos() {
        return empleadoRepository.findAll().stream().map(this::filaSaldo).toList();
    }

    /** Saldos por paginas con filtros (solo se calculan los de la pagina; solo roles que registran solicitudes). */
    @Transactional(readOnly = true)
    public com.example.ControlNGR.dto.Pagina<Map<String, Object>> saldosPagina(String q, String estado, Integer departamentoId,
                                                                               String rol, Integer pagina, Integer tamano) {
        var page = empleadoRepository.buscarPagina(com.example.ControlNGR.dto.Pagina.patron(q), EmpleadoService.estadoLista(estado), departamentoId,
                rol == null || rol.isBlank() ? null : rol.trim().toLowerCase(), true, List.of("-"), true,
                com.example.ControlNGR.dto.Pagina.pedido(pagina, tamano, false));
        return com.example.ControlNGR.dto.Pagina.de(page, this::filaSaldo);
    }

    private Map<String, Object> filaSaldo(Empleado e) {
        Map<String, SaldoResumenDTO> resumen = saldoService.resumen(e.getId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("empleadoId", e.getId());
        m.put("empleadoNombre", e.getNombre());
        m.put("tipoDocumento", e.getTipoDocumento());
        m.put("dni", e.getDni());
        m.put("rol", e.getRol());
        m.put("departamento", e.getDepartamentoNombre());
        m.put("activo", e.getActivo());
        m.put("departamentoActivo", e.departamentoActivo());
        m.put("ingreso", e.getIngreso());
        m.put("vacaciones", resumen.get("vacaciones"));
        m.put("compensacion", resumen.get("compensacion"));
        return m;
    }

    /**
     * Carga inicial: deja los saldos exactamente en los valores indicados (dias que se le deben
     * al empleado a la fecha). Se puede enviar uno o ambos valores.
     */
    @Transactional
    public Map<String, SaldoResumenDTO> cargaInicial(Integer empleadoId, BigDecimal vacaciones,
                                                     BigDecimal compensacion, String observacion) {
        Empleado e = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> new IllegalArgumentException("Empleado no encontrado"));
        if (vacaciones == null && compensacion == null) {
            throw new IllegalArgumentException("Indique los dias de vacaciones y/o de compensacion");
        }
        Usuario admin = usuarioActual.requerido();
        String obs = observacion == null || observacion.isBlank() ? "Carga inicial de saldo" : observacion.trim();
        if (vacaciones != null) {
            saldoService.establecerSaldo(e, TipoSaldo.VACACIONES, vacaciones, TipoMovimiento.CARGA_INICIAL, obs, admin);
        }
        if (compensacion != null) {
            saldoService.establecerSaldo(e, TipoSaldo.COMPENSACION, compensacion, TipoMovimiento.CARGA_INICIAL, obs, admin);
        }
        return saldoService.resumen(empleadoId);
    }

    /** Ajuste manual: suma (positivo) o resta (negativo) dias a un saldo, con motivo obligatorio. */
    @Transactional
    public Map<String, SaldoResumenDTO> ajustarSaldo(Integer empleadoId, TipoSaldo tipo, BigDecimal dias, String observacion) {
        Empleado e = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> new IllegalArgumentException("Empleado no encontrado"));
        if (tipo == null) throw new IllegalArgumentException("Indique el tipo de saldo (VACACIONES o COMPENSACION)");
        if (dias == null || dias.signum() == 0) throw new IllegalArgumentException("Indique los dias a ajustar (distinto de 0)");
        requerido(observacion, "El motivo del ajuste es obligatorio");
        saldoService.registrar(e, tipo, TipoMovimiento.AJUSTE, dias, Origen.PANEL_ADMIN, observacion.trim(),
                usuarioActual.requerido(), null, null, null, false);
        return saldoService.resumen(empleadoId);
    }

    // ==================== UTILIDADES ====================

    private static String texto(Map<String, Object> d, String k) {
        Object v = d.get(k);
        return v == null ? null : String.valueOf(v);
    }

    private static Boolean bool(Map<String, Object> d, String k) {
        Object v = d.get(k);
        return v instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(v));
    }

    private static Integer entero(Map<String, Object> d, String k) {
        Object v = d.get(k);
        if (v == null || String.valueOf(v).isBlank()) return null;
        return v instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(v).trim());
    }

    private static void requerido(String valor, String mensaje) {
        if (valor == null || valor.isBlank()) throw new IllegalArgumentException(mensaje);
    }
}
