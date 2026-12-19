package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.Empleado;
import com.example.ControlNGR.entity.Puesto;
import com.example.ControlNGR.entity.TipoUsuario;
import com.example.ControlNGR.entity.Usuario;
import com.example.ControlNGR.repository.DepartamentoRepository;
import com.example.ControlNGR.repository.EmpleadoRepository;
import com.example.ControlNGR.repository.PuestoRepository;
import com.example.ControlNGR.repository.TipoUsuarioRepository;
import com.example.ControlNGR.repository.UsuarioRepository;
import com.example.ControlNGR.security.Roles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Catálogo de puestos. Cada puesto pertenece a un departamento y define el rol de quienes lo ocupan; al
 * editarlo, sus ocupantes se actualizan (cargo, departamento y rol) para que no haya diferencias.
 */
@Service
public class PuestoService {

    private final PuestoRepository puestoRepository;
    private final DepartamentoRepository departamentoRepository;
    private final TipoUsuarioRepository tipoUsuarioRepository;
    private final EmpleadoRepository empleadoRepository;
    private final UsuarioRepository usuarioRepository;
    private final HorarioSemanalService horarioSemanalService;
    private final VacacionesService vacacionesService;
    private final AlcanceService alcanceService;

    public PuestoService(PuestoRepository puestoRepository, DepartamentoRepository departamentoRepository,
                         TipoUsuarioRepository tipoUsuarioRepository, EmpleadoRepository empleadoRepository,
                         UsuarioRepository usuarioRepository, HorarioSemanalService horarioSemanalService,
                         VacacionesService vacacionesService, AlcanceService alcanceService) {
        this.alcanceService = alcanceService;
        this.puestoRepository = puestoRepository;
        this.departamentoRepository = departamentoRepository;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
        this.empleadoRepository = empleadoRepository;
        this.usuarioRepository = usuarioRepository;
        this.horarioSemanalService = horarioSemanalService;
        this.vacacionesService = vacacionesService;
    }

    /** Todos los puestos, con cuántos empleados los ocupan. */
    @Transactional(readOnly = true)
    public List<Puesto> listar() {
        Map<Integer, Long> ocupantes = new HashMap<>();
        for (Object[] fila : puestoRepository.contarEmpleados()) ocupantes.put((Integer) fila[0], (Long) fila[1]);
        List<Puesto> puestos = puestoRepository.listar();
        puestos.forEach(p -> p.setEmpleados(ocupantes.getOrDefault(p.getId(), 0L)));
        return puestos;
    }

    /** Puestos que el editor puede asignar al registrar o editar a alguien (según el rol de cada puesto). */
    @Transactional(readOnly = true)
    public List<Puesto> asignables(com.example.ControlNGR.entity.Usuario editor) {
        return puestoRepository.listar().stream()
                .filter(Puesto::asignable)
                .filter(p -> alcanceService.gestiona(editor, p.getRol()))
                .toList();
    }

    @Transactional
    public Puesto guardar(Integer id, Map<String, Object> d) {
        Puesto p = id == null ? new Puesto()
                : puestoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Puesto no encontrado"));
        String nombreAntes = p.getNombre();
        Integer deptoAntes = p.getDepartamentoId();
        String rolAntes = p.getRol();

        if (d.containsKey("nombre")) {
            String nombre = Objects.toString(d.get("nombre"), "").trim().replaceAll("\\s+", " ");
            if (nombre.length() > 150) throw new IllegalArgumentException("El nombre admite hasta 150 caracteres");
            p.setNombre(nombre);
        }
        if (p.getNombre() == null || p.getNombre().isEmpty()) throw new IllegalArgumentException("El nombre del puesto es requerido");
        if (d.containsKey("departamentoId")) {
            Integer depId = entero(d.get("departamentoId"));
            p.setDepartamento(depId == null ? null : departamentoRepository.findById(depId)
                    .orElseThrow(() -> new IllegalArgumentException("Departamento no encontrado")));
        }
        if (d.containsKey("rol")) {
            String codigo = Objects.toString(d.get("rol"), "").trim().toLowerCase();
            TipoUsuario tipo = tipoUsuarioRepository.findByCodigo(codigo)
                    .orElseThrow(() -> new IllegalArgumentException("Elija el rol del puesto"));
            if (Boolean.TRUE.equals(tipo.getEsSistema())) {
                throw new IllegalArgumentException("El rol de administrador no se asigna a puestos");
            }
            p.setTipoUsuario(tipo);
        }
        if (p.getTipoUsuario() == null) throw new IllegalArgumentException("Elija el rol del puesto");
        if (d.containsKey("descripcion")) {
            String desc = Objects.toString(d.get("descripcion"), "").trim();
            p.setDescripcion(desc.isEmpty() ? null : desc.length() > 255 ? desc.substring(0, 255) : desc);
        }
        if (d.get("activo") != null) p.setActivo(Boolean.parseBoolean(d.get("activo").toString()));
        if (puestoRepository.existeNombre(p.getNombre(), p.getDepartamentoId(), p.getId())) {
            throw new IllegalArgumentException("Ya existe el puesto " + p.getNombre()
                    + (p.getDepartamento() != null ? " en " + p.getDepartamentoNombre() : " sin departamento"));
        }

        List<Empleado> ocupantes = p.getId() == null ? List.of() : empleadoRepository.findByPuestoId(p.getId());
        boolean cambiaDepto = !Objects.equals(deptoAntes, p.getDepartamentoId());
        if (cambiaDepto && !ocupantes.isEmpty() && !p.departamentoActivo()) {
            throw new IllegalArgumentException("El departamento " + p.getDepartamentoNombre() + " está desactivado: no se pueden mover a él los "
                    + ocupantes.size() + " empleado(s) de este puesto.");
        }
        Puesto guardado = puestoRepository.saveAndFlush(p);

        boolean cambiaNombre = !Objects.equals(nombreAntes, guardado.getNombre());
        boolean cambiaRol = rolAntes != null && !rolAntes.equalsIgnoreCase(guardado.getRol());
        int actualizados = 0;
        if (cambiaNombre || cambiaDepto || cambiaRol) {
            for (Empleado e : ocupantes) {
                boolean estabaHabilitado = e.estaHabilitado();
                EmpleadoService.aplicarPuesto(e, guardado);
                Usuario u = e.getUsuario();
                if (u != null && !guardado.getRol().equalsIgnoreCase(u.getRol())) {
                    u.setTipoUsuario(guardado.getTipoUsuario());
                    usuarioRepository.save(u);
                }
                empleadoRepository.save(e);
                if (cambiaDepto || cambiaRol) horarioSemanalService.incorporarEmpleado(e);
                if (!estabaHabilitado && e.estaHabilitado()) vacacionesService.procesarAniversariosEmpleado(e, LocalDate.now());
                actualizados++;
            }
        }
        guardado.setActualizados(actualizados);
        guardado.setEmpleados((long) ocupantes.size());
        return guardado;
    }

    /**
     * Elimina un puesto. Si alguien lo ocupa (activo o no), hay que indicar el puesto de reemplazo: sus
     * ocupantes pasan a él (cargo, departamento y rol) y luego se borra. Devuelve cuántos se movieron.
     */
    @Transactional
    public int eliminar(Integer id, Integer reemplazoId) {
        Puesto p = puestoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Puesto no encontrado"));
        List<Empleado> ocupantes = empleadoRepository.findByPuestoId(id);
        if (!ocupantes.isEmpty()) {
            if (reemplazoId == null) {
                throw new IllegalArgumentException("Lo ocupan " + ocupantes.size()
                        + " empleado(s) (activos o no): elija el puesto al que pasarán.");
            }
            if (reemplazoId.equals(id)) throw new IllegalArgumentException("Elija un puesto distinto al que elimina");
            Puesto destino = puestoRepository.findById(reemplazoId)
                    .orElseThrow(() -> new IllegalArgumentException("Puesto de reemplazo no encontrado"));
            if (!destino.asignable()) {
                throw new IllegalArgumentException("El puesto " + destino.getNombre()
                        + (destino.departamentoActivo() ? " está desactivado" : " es de un departamento desactivado")
                        + ": elija otro para su personal.");
            }
            for (Empleado e : ocupantes) {
                boolean estabaHabilitado = e.estaHabilitado();
                boolean cambiaDepto = !Objects.equals(e.getDepartamentoId(), destino.getDepartamentoId());
                boolean cambiaRol = e.getUsuario() != null && !destino.getRol().equalsIgnoreCase(e.getUsuario().getRol());
                EmpleadoService.aplicarPuesto(e, destino);
                if (cambiaRol) {
                    e.getUsuario().setTipoUsuario(destino.getTipoUsuario());
                    usuarioRepository.save(e.getUsuario());
                }
                empleadoRepository.save(e);
                if (cambiaDepto || cambiaRol) horarioSemanalService.incorporarEmpleado(e);
                if (!estabaHabilitado && e.estaHabilitado()) vacacionesService.procesarAniversariosEmpleado(e, LocalDate.now());
            }
            empleadoRepository.flush();
        }
        puestoRepository.delete(p);
        return ocupantes.size();
    }

    private static Integer entero(Object v) {
        if (v == null || v.toString().isBlank()) return null;
        return v instanceof Number n ? n.intValue() : Integer.valueOf(v.toString().trim());
    }
}
