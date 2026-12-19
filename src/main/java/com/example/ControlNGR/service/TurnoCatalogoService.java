package com.example.ControlNGR.service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.ControlNGR.dto.TurnoSemanaDTO;
import com.example.ControlNGR.entity.TurnoCatalogo;
import com.example.ControlNGR.repository.TurnoCatalogoRepository;

/**
 * Catálogo de turnos que ofrece el editor de horarios. Crear, editar o eliminar un turno no cambia los horarios
 * ya asignados: solo cambia lo que se ofrece al armar nuevos.
 */
@Service
public class TurnoCatalogoService {

    private final TurnoCatalogoRepository repository;
    private final FuncionTurnoService funcionTurnoService;

    public TurnoCatalogoService(TurnoCatalogoRepository repository, FuncionTurnoService funcionTurnoService) {
        this.repository = repository;
        this.funcionTurnoService = funcionTurnoService;
    }

    @Transactional(readOnly = true)
    public List<TurnoCatalogo> listar() {
        return repository.findAllByOrderByTurnoAscHoraEntradaAscHoraSalidaAsc();
    }

    /** Crea o edita: valida horas y refrigerio como en un horario, y no permite turnos repetidos. */
    @Transactional
    public TurnoCatalogo guardar(Integer id, Map<String, Object> d) {
        return guardar(id, d, false);
    }

    /**
     * Desde el editor de horarios ("Otro turno"): agrega el turno al catálogo; si ya hay uno igual
     * (mismas horas y funciones) lo devuelve en lugar de fallar. Nunca edita ni borra turnos existentes.
     */
    @Transactional
    public TurnoCatalogo agregarDesdeEditor(Map<String, Object> d) {
        return guardar(null, d, true);
    }

    private TurnoCatalogo guardar(Integer id, Map<String, Object> d, boolean devolverExistente) {
        TurnoCatalogo t = id == null ? new TurnoCatalogo()
                : repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Turno no encontrado"));
        String turno = "tarde".equalsIgnoreCase(texto(d, "turno")) ? "tarde" : "manana";
        TurnoSemanaDTO.Dia dia = new TurnoSemanaDTO.Dia("turno", TurnoSemanaDTO.LABORAL, turno,
                hora(d, "horaEntrada"), hora(d, "horaSalida"), hora(d, "horaAlmuerzoInicio"), hora(d, "horaAlmuerzoFin"),
                lista(d.get("funciones")));
        try {
            new TurnoSemanaDTO(List.of(dia), false).validar();
        } catch (IllegalArgumentException e) {
            // Los mensajes nombran el día entre paréntesis; aquí no hay día
            throw new IllegalArgumentException(e.getMessage().replace(" (turno)", ""));
        }
        String funciones = funcionTurnoService.normalizar(dia.funciones(), t.getFunciones());
        TurnoCatalogo repetido = listar().stream().filter(o -> !Objects.equals(o.getId(), t.getId())
                && o.getTurno().equals(turno) && o.getHoraEntrada().equals(dia.horaEntrada())
                && o.getHoraSalida().equals(dia.horaSalida()) && Objects.equals(o.getFunciones(), funciones))
                .findFirst().orElse(null);
        if (repetido != null) {
            if (devolverExistente) return repetido;
            throw new IllegalArgumentException("Ese turno ya está en el catálogo (mismas horas y funciones)");
        }
        String nombre = texto(d, "nombre");
        t.setNombre(nombre == null || nombre.isBlank() ? null : nombre.trim());
        if (t.getNombre() != null && t.getNombre().length() > 60) {
            throw new IllegalArgumentException("El nombre del turno puede tener hasta 60 caracteres");
        }
        t.setTurno(turno);
        t.setHoraEntrada(dia.horaEntrada());
        t.setHoraSalida(dia.horaSalida());
        t.setHoraAlmuerzoInicio(dia.almuerzoInicio());
        t.setHoraAlmuerzoFin(dia.almuerzoFin());
        t.setFunciones(funciones);
        return repository.save(t);
    }

    /** Deja de ofrecerse; los horarios que ya lo usan no cambian. */
    @Transactional
    public void eliminar(Integer id) {
        if (!repository.existsById(id)) throw new IllegalArgumentException("Turno no encontrado");
        repository.deleteById(id);
    }

    private static String texto(Map<String, Object> d, String k) {
        Object v = d.get(k);
        return v == null ? null : String.valueOf(v);
    }

    private static LocalTime hora(Map<String, Object> d, String k) {
        String v = texto(d, k);
        if (v == null || v.isBlank()) return null;
        try {
            return LocalTime.parse(v.length() > 5 ? v.substring(0, 5) : v);
        } catch (Exception e) {
            throw new IllegalArgumentException("Hora no válida: " + v);
        }
    }

    private static List<String> lista(Object v) {
        List<String> r = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) r.add(o.toString());
        return r;
    }
}
