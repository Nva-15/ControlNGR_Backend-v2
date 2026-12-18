package com.example.ControlNGR.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.example.ControlNGR.entity.Empleado;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpleadoRepository extends JpaRepository<Empleado, Integer> {

    Optional<Empleado> findByIdentificador(String identificador);

    Optional<Empleado> findByDni(String dni);

    @Query("SELECT e FROM Empleado e WHERE e.usuario.username = :username")
    Optional<Empleado> findByUsername(@Param("username") String username);

    Optional<Empleado> findFirstByEmail(String email);

    boolean existsByEmail(String email);

    Boolean existsByDni(String dni);

    List<Empleado> findByActivo(Boolean activo);

    @Query("SELECT e FROM Empleado e WHERE e.puesto.id = :puestoId")
    List<Empleado> findByPuestoId(@Param("puestoId") Integer puestoId);

    @Query("SELECT e FROM Empleado e WHERE LOWER(e.usuario.tipoUsuario.codigo) = LOWER(:rol)")
    List<Empleado> findByRol(@Param("rol") String rol);

    @Query("SELECT e FROM Empleado e WHERE e.usuario.activo = :activo")
    List<Empleado> findByUsuarioActivo(@Param("activo") Boolean usuarioActivo);

    @Query("SELECT e FROM Empleado e LEFT JOIN e.departamento d WHERE LOWER(e.usuario.tipoUsuario.codigo) IN :roles " +
           "AND e.usuario.activo = true AND " + HABILITADO)
    List<Empleado> findActivosPorRoles(@Param("roles") List<String> roles);

    /** Personal activo cuyo rol marca asistencia con horario (configurable por rol en el panel admin):
     *  aparece en Horarios y en el reporte de asistencia. */
    @Query("SELECT e FROM Empleado e LEFT JOIN e.usuario u LEFT JOIN u.tipoUsuario t LEFT JOIN e.departamento d " +
           "WHERE e.activo = true AND (d IS NULL OR d.activo = true) " +
           "AND (t IS NULL OR (t.marcaAsistencia = true AND t.conHorario = true))")
    List<Empleado> findEmpleadosConHorario();

    @Query("SELECT e FROM Empleado e LEFT JOIN e.departamento d WHERE LOWER(e.usuario.tipoUsuario.codigo) = LOWER(:rol) " +
           "AND e.activo = true AND (d IS NULL OR d.activo = true) AND e.usuario.tipoUsuario.marcaAsistencia = true " +
           "AND e.usuario.tipoUsuario.conHorario = true")
    List<Empleado> findEmpleadosConHorarioPorRol(@Param("rol") String rol);

    @Query("SELECT e FROM Empleado e WHERE e.nombre LIKE %:nombre%")
    List<Empleado> buscarPorNombre(@Param("nombre") String nombre);

    // Contar empleados activos por lista de roles
    @Query("SELECT COUNT(e) FROM Empleado e LEFT JOIN e.departamento d WHERE " + HABILITADO + " AND LOWER(e.usuario.tipoUsuario.codigo) IN :roles")
    Long countByRolInAndActivoTrue(@Param("roles") List<String> roles);

    // ==================== Personal habilitado ====================

    /**
     * Habilitado = empleado activo y su departamento activo (o sin departamento). Es la misma regla que
     * Empleado.estaHabilitado() (ingreso y marcación); requiere el alias "d" para e.departamento.
     */
    String HABILITADO = "(e.activo = true AND (d IS NULL OR d.activo = true))";

    @Query("SELECT e FROM Empleado e LEFT JOIN e.departamento d WHERE " + HABILITADO)
    List<Empleado> findHabilitados();

    // ==================== Listas paginadas (el servidor filtra) ====================

    String DESDE = " FROM Empleado e LEFT JOIN e.usuario u LEFT JOIN u.tipoUsuario t LEFT JOIN e.departamento d ";
    String DESDE_FETCH = " FROM Empleado e LEFT JOIN FETCH e.usuario u LEFT JOIN FETCH u.tipoUsuario t LEFT JOIN FETCH e.departamento d ";
    /** El DNI solo se busca entre quienes el lector puede ver con DNI (todos, o los roles que administra). */
    String FILTRO = "WHERE (:estado = 'todos' " +
            "  OR (:estado = 'activos' AND " + HABILITADO + ") " +
            "  OR (:estado = 'inactivos' AND e.activo = false) " +
            "  OR (:estado = 'depto_inactivo' AND e.activo = true AND d.activo = false)) " +
            "AND (:departamentoId IS NULL OR d.id = :departamentoId) " +
            "AND (:rol IS NULL OR t.codigo = :rol) " +
            "AND (:soloSolicitan = false OR t.puedeSolicitar = true) " +
            "AND (:q IS NULL OR LOWER(e.nombre) LIKE :q OR LOWER(e.cargo) LIKE :q " +
            "     OR (e.dni LIKE :q AND (:dniTodos = true OR t.codigo IN :rolesDni)))";

    @Query(value = "SELECT e" + DESDE_FETCH + FILTRO, countQuery = "SELECT COUNT(e)" + DESDE + FILTRO)
    Page<Empleado> buscarPagina(@Param("q") String q, @Param("estado") String estado,
                                @Param("departamentoId") Integer departamentoId, @Param("rol") String rol,
                                @Param("dniTodos") boolean dniTodos, @Param("rolesDni") Collection<String> rolesDni,
                                @Param("soloSolicitan") boolean soloSolicitan, Pageable pageable);

    /**
     * Quienes marcan asistencia, para el panel de reconocimiento facial. vista: todos, registrados,
     * sin_registrar, facial (su equipo marca con camara) o pendientes (equipo con camara y sin rostro).
     */
    String FILTRO_FACIAL = "WHERE " + HABILITADO + " AND t.marcaAsistencia = true " +
            "AND (:departamentoId IS NULL OR d.id = :departamentoId) " +
            "AND (:q IS NULL OR LOWER(e.nombre) LIKE :q OR e.dni LIKE :q) " +
            "AND (:vista = 'todos' " +
            "  OR (:vista = 'registrados' AND EXISTS (SELECT 1 FROM RostroEmpleado r WHERE r.empleado = e)) " +
            "  OR (:vista = 'sin_registrar' AND NOT EXISTS (SELECT 1 FROM RostroEmpleado r WHERE r.empleado = e)) " +
            "  OR ((:vista = 'facial' OR (:vista = 'pendientes' AND NOT EXISTS (SELECT 1 FROM RostroEmpleado r WHERE r.empleado = e))) " +
            "      AND (EXISTS (SELECT 1 FROM MarcacionEquipo m WHERE m.departamento = d AND m.modo = 'FACIAL') " +
            "           OR (:facialPorDefecto = true AND NOT EXISTS (SELECT 1 FROM MarcacionEquipo m2 WHERE m2.departamento = d)))))";

    @Query(value = "SELECT e" + DESDE_FETCH + FILTRO_FACIAL, countQuery = "SELECT COUNT(e)" + DESDE + FILTRO_FACIAL)
    Page<Empleado> buscarParaFacial(@Param("vista") String vista, @Param("q") String q,
                                    @Param("departamentoId") Integer departamentoId,
                                    @Param("facialPorDefecto") boolean facialPorDefecto, Pageable pageable);

    /** Quienes marcan asistencia por departamento: [departamentoId, total, conRostro]. */
    @Query("SELECT d.id, COUNT(e), SUM(CASE WHEN EXISTS (SELECT 1 FROM RostroEmpleado r WHERE r.empleado = e) THEN 1 ELSE 0 END)" +
           DESDE + "WHERE " + HABILITADO + " AND t.marcaAsistencia = true GROUP BY d.id")
    List<Object[]> contarMarcanPorDepartamento();

    /** Eventos creados por el empleado: impiden borrarlo porque el evento exige su autor. */
    @Query(value = "SELECT COUNT(*) FROM eventos WHERE creado_por_id = :id", nativeQuery = true)
    long contarEventosCreados(@Param("id") Integer id);

    /** Borra el empleado en la base: sus registros se eliminan o se desvinculan por las claves foráneas. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "DELETE FROM empleados WHERE id = :id", nativeQuery = true)
    int eliminarPorId(@Param("id") Integer id);
}
