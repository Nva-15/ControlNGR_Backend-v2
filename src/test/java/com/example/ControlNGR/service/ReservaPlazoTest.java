package com.example.ControlNGR.service;

import com.example.ControlNGR.entity.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Reserva de compensaciones en horarios en borrador, plazo de respuesta y recordatorio. */
class ReservaPlazoTest {

    private static final LocalDate VIERNES = LocalDate.of(2027, 1, 15);

    private static AprobacionAutomatica cfg(int antelacion, int plazo, int recordatorio) {
        AprobacionAutomatica c = new AprobacionAutomatica();
        c.setAntelacionHoras(antelacion);
        c.setPlazoRespuestaHoras(plazo);
        c.setRecordatorioHoras(recordatorio);
        return c;
    }

    // ---------- plazo de respuesta ----------

    @Test
    void plazoEsNHorasAntesDelDiaPedido() {
        LocalDateTime pedida = LocalDateTime.of(2027, 1, 10, 9, 0);
        assertEquals(LocalDateTime.of(2027, 1, 14, 0, 0), AprobacionAutomaticaService.plazoRespuesta(cfg(48, 24, 48), pedida, VIERNES));
        assertFalse(AprobacionAutomaticaService.conPocaAnticipacion(cfg(48, 24, 48), pedida, VIERNES));
    }

    @Test
    void conPocaAnticipacionElPlazoEsElInicioDelDiaPedido() {
        LocalDateTime pedida = LocalDateTime.of(2027, 1, 14, 10, 0);   // ya pasó el plazo normal (14/01 00:00)
        assertEquals(VIERNES.atStartOfDay(), AprobacionAutomaticaService.plazoRespuesta(cfg(48, 24, 48), pedida, VIERNES));
        assertTrue(AprobacionAutomaticaService.conPocaAnticipacion(cfg(48, 24, 48), pedida, VIERNES));
    }

    @Test
    void recordatorioSeCuentaDesdeElDiaPedidoYCeroLoDesactiva() {
        assertEquals(LocalDateTime.of(2027, 1, 13, 0, 0),
                AprobacionAutomaticaService.momentoRecordatorio(cfg(48, 24, 48), VIERNES).orElseThrow());
        assertTrue(AprobacionAutomaticaService.momentoRecordatorio(cfg(48, 24, 0), VIERNES).isEmpty());
    }

    // ---------- validación de los campos ----------

    @Test
    void valoresPorDefectoSonValidos() {
        assertDoesNotThrow(() -> AprobacionAutomaticaService.validarTiempos(48, 24, 48));
        assertDoesNotThrow(() -> AprobacionAutomaticaService.validarTiempos(72, 24, 48));
        assertDoesNotThrow(() -> AprobacionAutomaticaService.validarTiempos(48, 24, 0));
        assertDoesNotThrow(() -> AprobacionAutomaticaService.validarTiempos(0, 0, 0));
    }

    @Test
    void plazoDebeSerMenorQueLaAntelacion() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AprobacionAutomaticaService.validarTiempos(48, 48, 0));
        assertTrue(e.getMessage().contains("menor que la antelación"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> AprobacionAutomaticaService.validarTiempos(0, 5, 0));
    }

    @Test
    void recordatorioEntreElPlazoYLaAntelacion() {
        assertThrows(IllegalArgumentException.class, () -> AprobacionAutomaticaService.validarTiempos(48, 24, 72));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AprobacionAutomaticaService.validarTiempos(48, 24, 24));
        assertTrue(e.getMessage().contains("llegaría tarde"), e.getMessage());
    }

    // ---------- día reservado en el horario ----------

    private static Solicitud compensacion(String estado, boolean reservada) {
        TipoSolicitud tipo = new TipoSolicitud();
        tipo.setCodigo("compensacion");
        tipo.setTipoDiaHorario("compensado");
        Solicitud s = new Solicitud();
        s.setTipoSolicitud(tipo);
        s.setEstado(estado);
        s.setReservada(reservada);
        return s;
    }

    private static HorarioSemanalDetalle diaNormal() {
        HorarioSemanalDetalle d = new HorarioSemanalDetalle();
        d.setTipoDia("normal");
        d.setOrigenTipoDia("manual");
        return d;
    }

    @Test
    void diaReservadoNoEsLaboralNiSeCopia() {
        HorarioSemanalDetalle d = diaNormal();
        d.marcarPorReserva(compensacion(Solicitud.PENDIENTE, true));
        assertTrue(d.esReserva());
        assertTrue(d.esDeSolicitud());
        assertEquals("compensado", d.getTipoDia());
        assertNull(d.getTurno());
        assertFalse(AprobacionAutomaticaService.esLaboral(d), "quien tiene el día reservado no cuenta en la cobertura");
        assertFalse(HorarioSemanalService.esCopiable(d));
    }

    @Test
    void reservaQueYaNoEstaVigenteVuelveACoberturaHastaRestaurarse() {
        HorarioSemanalDetalle d = diaNormal();
        d.marcarPorReserva(compensacion(Solicitud.RECHAZADO, false));
        assertTrue(AprobacionAutomaticaService.esLaboral(d));
    }

    @Test
    void reservaAprobadaSigueSinSerLaboral() {
        HorarioSemanalDetalle d = diaNormal();
        d.marcarPorReserva(compensacion(Solicitud.APROBADO, false));
        assertFalse(AprobacionAutomaticaService.esLaboral(d));
    }

    @Test
    void soloLasPendientesCuentanComoReservadas() {
        assertTrue(compensacion(Solicitud.PENDIENTE, true).estaReservada());
        assertFalse(compensacion(Solicitud.APROBADO, true).estaReservada());
        assertFalse(compensacion(Solicitud.PENDIENTE, false).estaReservada());
    }
}
