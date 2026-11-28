package com.inventario.inv;

import com.inventario.inv.domain.StockInsuficienteException;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.service.MovimientoService;
import com.inventario.inv.service.NoEncontradoException;
import com.inventario.inv.service.SyncService;
import com.inventario.inv.web.Dtos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static com.inventario.inv.domain.TipoMovimiento.VENTA;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** CU-13: la sincronizacion procesa cada movimiento por separado y clasifica el resultado. */
class SyncServiceTest {

    private MovimientoService movimientos;
    private SyncService sync;

    @BeforeEach
    void preparar() {
        movimientos = mock(MovimientoService.class);
        sync = new SyncService(movimientos);
    }

    private Dtos.SyncItem item(String ref) {
        return new Dtos.SyncItem(ref, "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), VENTA, 1, null);
    }

    @Test
    void movimientoAplicadoSeReportaComoOk() {
        when(movimientos.aplicarSync(any(), anyString(), anyBoolean())).thenReturn(MovimientoService.SYNC_OK);
        var r = sync.procesar(List.of(item("d-1")), "ana", true);
        assertEquals(1, r.size());
        assertEquals("d-1", r.get(0).refCliente());
        assertEquals("OK", r.get(0).estado());
        assertNull(r.get(0).detalle());
    }

    @Test
    void movimientoRepetidoSeReportaComoDuplicado() {
        when(movimientos.aplicarSync(any(), anyString(), anyBoolean())).thenReturn(MovimientoService.SYNC_DUPLICADO);
        assertEquals("DUPLICADO", sync.procesar(List.of(item("d-1")), "ana", true).get(0).estado());
    }

    @Test
    void reglasDeNegocioRechazadasSeReportanComoIgnoradas() {
        when(movimientos.aplicarSync(eq(item("a")), anyString(), anyBoolean()))
                .thenThrow(new StockInsuficienteException("Cafe", 1, 5));
        when(movimientos.aplicarSync(eq(item("b")), anyString(), anyBoolean()))
                .thenThrow(new NoEncontradoException("Producto no existe en el servidor"));
        when(movimientos.aplicarSync(eq(item("c")), anyString(), anyBoolean()))
                .thenThrow(new ProhibidoException("Requiere rol ADMINISTRADOR"));
        when(movimientos.aplicarSync(eq(item("d")), anyString(), anyBoolean()))
                .thenThrow(new IllegalArgumentException("La cantidad debe ser mayor a cero"));

        var r = sync.procesar(List.of(item("a"), item("b"), item("c"), item("d")), "ana", false);

        assertEquals(List.of("IGNORADO", "IGNORADO", "IGNORADO", "IGNORADO"), r.stream().map(Dtos.SyncResultado::estado).toList());
        assertTrue(r.get(0).detalle().contains("Stock insuficiente"));
    }

    @Test
    void unErrorInesperadoSeReportaComoErrorParaReintentar() {
        when(movimientos.aplicarSync(any(), anyString(), anyBoolean())).thenThrow(new IllegalStateException("base caida"));
        var r = sync.procesar(List.of(item("x")), "ana", true);
        assertEquals("ERROR", r.get(0).estado());
        assertEquals("base caida", r.get(0).detalle());
    }

    @Test
    void unMovimientoQueFallaNoImpideProcesarLosDemas() {
        when(movimientos.aplicarSync(eq(item("1")), anyString(), anyBoolean())).thenReturn(MovimientoService.SYNC_OK);
        when(movimientos.aplicarSync(eq(item("2")), anyString(), anyBoolean())).thenThrow(new StockInsuficienteException("Cafe", 0, 1));
        when(movimientos.aplicarSync(eq(item("3")), anyString(), anyBoolean())).thenReturn(MovimientoService.SYNC_OK);

        var r = sync.procesar(List.of(item("1"), item("2"), item("3")), "ana", true);

        assertEquals(List.of("OK", "IGNORADO", "OK"), r.stream().map(Dtos.SyncResultado::estado).toList());
        assertEquals(List.of("1", "2", "3"), r.stream().map(Dtos.SyncResultado::refCliente).toList());
    }

    @Test
    void pasaElUsuarioYElRolAlServicioDeMovimientos() {
        when(movimientos.aplicarSync(any(), anyString(), anyBoolean())).thenReturn(MovimientoService.SYNC_OK);
        sync.procesar(List.of(item("v")), "vendedor", false);
        verify(movimientos).aplicarSync(item("v"), "vendedor", false);
    }

    @Test
    void unaListaVaciaDevuelveUnaRespuestaVacia() {
        assertTrue(sync.procesar(List.of(), "ana", true).isEmpty());
        verifyNoInteractions(movimientos);
    }
}
