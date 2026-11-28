package com.inventario.inv;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.StockInsuficienteException;
import com.inventario.inv.domain.TipoMovimiento;
import com.inventario.inv.repo.MovimientoRepository;
import com.inventario.inv.repo.ProductoRepository;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.service.MovimientoService;
import com.inventario.inv.service.NoEncontradoException;
import com.inventario.inv.web.Dtos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MovimientoServiceTest {

    private ProductoRepository productos;
    private MovimientoRepository movimientos;
    private MovimientoService servicio;
    private Producto cafe;

    @BeforeEach
    void preparar() {
        productos = mock(ProductoRepository.class);
        movimientos = mock(MovimientoRepository.class);
        servicio = new MovimientoService(productos, movimientos);
        cafe = new Producto("Cafe", 10, new BigDecimal("25.00"), "PRODUCTO_CAFE");
        when(productos.findByIdForUpdate(1L)).thenReturn(Optional.of(cafe));
        when(productos.findByCodigoQrForUpdate("PRODUCTO_CAFE")).thenReturn(Optional.of(cafe));
        when(movimientos.save(any(Movimiento.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void ventaDescuentaStockYRegistraMovimiento() {
        Movimiento m = servicio.vender(1L, 4, "ana");
        assertEquals(6, cafe.getStock());
        assertEquals(TipoMovimiento.VENTA, m.getTipo());
        assertEquals(4, m.getCantidad());
        assertEquals("ana", m.getUsuario());
    }

    @Test
    void ventaConStockInsuficienteNoGuardaNada() {
        assertThrows(StockInsuficienteException.class, () -> servicio.vender(1L, 11, "ana"));
        assertEquals(10, cafe.getStock());
        verify(movimientos, never()).save(any());
    }

    @Test
    void ventaDeProductoInexistenteDa404() {
        when(productos.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        assertThrows(NoEncontradoException.class, () -> servicio.vender(99L, 1, "ana"));
    }

    @Test
    void registrarNoPermiteTipoVenta() {
        assertThrows(IllegalArgumentException.class, () -> servicio.registrar(1L, TipoMovimiento.VENTA, 1, "ana"));
    }

    @Test
    void entradaIncrementaStock() {
        servicio.registrar(1L, TipoMovimiento.ENTRADA, 5, "ana");
        assertEquals(15, cafe.getStock());
    }

    @Test
    void syncDuplicadoNoAplicaDosVeces() {
        when(movimientos.existsByRefCliente("dev-1")).thenReturn(true);
        var item = new Dtos.SyncItem("dev-1", "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), TipoMovimiento.VENTA, 2, null);
        assertEquals(MovimientoService.SYNC_DUPLICADO, servicio.aplicarSync(item, "ana", true));
        assertEquals(10, cafe.getStock());
    }

    @Test
    void syncVentaAplicaDeltaAlStock() {
        var item = new Dtos.SyncItem("dev-2", "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), TipoMovimiento.VENTA, 3, 1700000000000L);
        assertEquals(MovimientoService.SYNC_OK, servicio.aplicarSync(item, "ana", true));
        assertEquals(7, cafe.getStock());
    }

    @Test
    void syncAltaDeProductoExistenteNoCambiaStock() {
        var item = new Dtos.SyncItem("dev-3", "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), TipoMovimiento.ALTA, 50, null);
        servicio.aplicarSync(item, "ana", true);
        assertEquals(10, cafe.getStock());
    }

    @Test
    void syncAltaDeProductoNuevoLoCrea() {
        when(productos.findByCodigoQrForUpdate("PRODUCTO_TE")).thenReturn(Optional.empty());
        when(productos.save(any(Producto.class))).thenAnswer(i -> i.getArgument(0));
        var item = new Dtos.SyncItem("dev-4", "PRODUCTO_TE", "Te", new BigDecimal("12"), TipoMovimiento.ALTA, 30, null);
        assertEquals(MovimientoService.SYNC_OK, servicio.aplicarSync(item, "ana", true));
        verify(productos).save(any(Producto.class));
    }

    @Test
    void vendedorSoloPuedeSincronizarVentas() {
        var alta = new Dtos.SyncItem("dev-6", "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), TipoMovimiento.ENTRADA, 5, null);
        assertThrows(ProhibidoException.class, () -> servicio.aplicarSync(alta, "vendedor", false));
        assertEquals(10, cafe.getStock());
        var venta = new Dtos.SyncItem("dev-7", "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), TipoMovimiento.VENTA, 1, null);
        assertEquals(MovimientoService.SYNC_OK, servicio.aplicarSync(venta, "vendedor", false));
        assertEquals(9, cafe.getStock());
    }

    @Test
    void syncBajaEliminaElProducto() {
        var baja = new Dtos.SyncItem("dev-8", "PRODUCTO_CAFE", "Cafe", null, TipoMovimiento.BAJA, 0, null);
        assertEquals(MovimientoService.SYNC_OK, servicio.aplicarSync(baja, "ana", true));
        verify(productos).delete(cafe);
    }

    @Test
    void syncDeProductoDesconocidoLanzaNoEncontrado() {
        when(productos.findByCodigoQrForUpdate("PRODUCTO_X")).thenReturn(Optional.empty());
        var item = new Dtos.SyncItem("dev-5", "PRODUCTO_X", "X", null, TipoMovimiento.VENTA, 1, null);
        assertThrows(NoEncontradoException.class, () -> servicio.aplicarSync(item, "ana", true));
    }

    @Test
    void salidaMayorAlStockSeRechazaYNoGuardaMovimiento() {
        assertThrows(StockInsuficienteException.class, () -> servicio.registrar(1L, TipoMovimiento.SALIDA, 11, "ana"));
        assertEquals(10, cafe.getStock());
        verify(movimientos, never()).save(any());
    }

    @Test
    void ajusteFijaElStockAlValorIndicado() {
        Movimiento m = servicio.registrar(1L, TipoMovimiento.AJUSTE, 3, "ana");
        assertEquals(3, cafe.getStock());
        assertEquals(TipoMovimiento.AJUSTE, m.getTipo());
    }

    @Test
    void cantidadInvalidaEnEntradaNoCambiaNiGuardaNada() {
        assertThrows(IllegalArgumentException.class, () -> servicio.registrar(1L, TipoMovimiento.ENTRADA, 0, "ana"));
        assertEquals(10, cafe.getStock());
        verify(movimientos, never()).save(any());
    }

    @Test
    void registrarProductoInexistenteDa404() {
        when(productos.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        assertThrows(NoEncontradoException.class, () -> servicio.registrar(99L, TipoMovimiento.ENTRADA, 1, "ana"));
    }

    @Test
    void ventaYMovimientoUsanBloqueoDeFilaParaEvitarVentasSimultaneas() {
        servicio.vender(1L, 1, "ana");
        verify(productos).findByIdForUpdate(1L);
        verify(productos, never()).findById(any());
    }

    @Test
    void ventaGuardaNombreYQrDelProductoEnElMovimiento() {
        Movimiento m = servicio.vender(1L, 1, "ana");
        assertEquals("Cafe", m.getProductoNombre());
        assertEquals("PRODUCTO_CAFE", m.getCodigoQr());
    }

    @Test
    void listarLimitaElTamanoEntre1y1000() {
        servicio.listar(null, 5000);
        servicio.listar(null, -3);
        var captor = org.mockito.ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);
        verify(movimientos, times(2)).findAllByOrderByFechaDescIdDesc(captor.capture());
        assertEquals(1000, captor.getAllValues().get(0).getPageSize());
        assertEquals(1, captor.getAllValues().get(1).getPageSize());
    }

    @Test
    void listarConTipoUsaElFiltroPorTipo() {
        servicio.listar(TipoMovimiento.VENTA, 10);
        verify(movimientos).findByTipoOrderByFechaDescIdDesc(eq(TipoMovimiento.VENTA), any());
        verify(movimientos, never()).findAllByOrderByFechaDescIdDesc(any());
    }

    @Test
    void syncAjusteActualizaPrecioYStock() {
        var item = new Dtos.SyncItem("dev-9", "PRODUCTO_CAFE", "Cafe molido", new BigDecimal("30"), TipoMovimiento.AJUSTE, 7, null);
        servicio.aplicarSync(item, "ana", true);
        assertEquals(7, cafe.getStock());
        assertEquals("Cafe molido", cafe.getNombre());
        assertEquals(new BigDecimal("30"), cafe.getPrecio());
    }

    @Test
    void syncAltaSinNombreNiPrecioParaProductoNuevoSeRechaza() {
        when(productos.findByCodigoQrForUpdate("PRODUCTO_NUEVO")).thenReturn(Optional.empty());
        var item = new Dtos.SyncItem("dev-10", "PRODUCTO_NUEVO", null, null, TipoMovimiento.ALTA, 5, null);
        assertThrows(NoEncontradoException.class, () -> servicio.aplicarSync(item, "ana", true));
        verify(productos, never()).save(any(Producto.class));
    }

    @Test
    void syncVentaMayorAlStockDelServidorSeRechaza() {
        var item = new Dtos.SyncItem("dev-11", "PRODUCTO_CAFE", "Cafe", new BigDecimal("25"), TipoMovimiento.VENTA, 11, null);
        assertThrows(StockInsuficienteException.class, () -> servicio.aplicarSync(item, "ana", true));
        assertEquals(10, cafe.getStock());
    }

    @Test
    void syncBajaDeProductoQueYaNoExisteEsInofensiva() {
        when(productos.findByCodigoQrForUpdate("PRODUCTO_X")).thenReturn(Optional.empty());
        var baja = new Dtos.SyncItem("dev-12", "PRODUCTO_X", null, null, TipoMovimiento.BAJA, 0, null);
        assertEquals(MovimientoService.SYNC_OK, servicio.aplicarSync(baja, "ana", true));
        verify(productos, never()).delete(any());
    }
}
