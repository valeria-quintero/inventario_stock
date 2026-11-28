package com.inventario.inv;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.TipoMovimiento;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.security.Sesion;
import com.inventario.inv.service.MovimientoService;
import com.inventario.inv.service.ProductoService;
import com.inventario.inv.service.ReporteService;
import com.inventario.inv.service.SyncService;
import com.inventario.inv.web.Dtos;
import com.inventario.inv.web.MovimientoController;
import com.inventario.inv.web.ProductoController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/** RF-17: el administrador puede todo; el vendedor solo consulta, vende y sincroniza ventas. */
class PermisosPorRolTest {

    private ProductoService productos;
    private MovimientoService movimientos;
    private ReporteService reportes;
    private SyncService sync;
    private ProductoController productoCtl;
    private MovimientoController movimientoCtl;

    @BeforeEach
    void preparar() {
        productos = mock(ProductoService.class);
        movimientos = mock(MovimientoService.class);
        reportes = mock(ReporteService.class);
        sync = mock(SyncService.class);
        productoCtl = new ProductoController(productos);
        movimientoCtl = new MovimientoController(movimientos, sync, reportes);
    }

    private MockHttpServletRequest como(String usuario, String rol) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.setAttribute("sesion.usuario", usuario);
        r.setAttribute("sesion.rol", rol);
        return r;
    }

    private Producto cafe() {
        return new Producto("Cafe", 10, new BigDecimal("25"), "PRODUCTO_CAFE");
    }

    // ---- Sesion
    @Test
    void sesionDistingueAdministradorDeVendedor() {
        assertTrue(Sesion.de(como("ana", "ADMINISTRADOR")).esAdministrador());
        assertFalse(Sesion.de(como("luis", "VENDEDOR")).esAdministrador());
        assertFalse(Sesion.de(new MockHttpServletRequest()).esAdministrador());
        assertThrows(ProhibidoException.class, () -> Sesion.de(como("luis", "VENDEDOR")).requerirAdministrador());
    }

    // ---- Productos
    @Test
    void vendedorNoPuedeCrearEditarNiEliminarProductos() {
        var vendedor = como("luis", "VENDEDOR");
        assertThrows(ProhibidoException.class, () -> productoCtl.crear(new Dtos.ProductoRequest("X", 1, BigDecimal.ONE, null), vendedor));
        assertThrows(ProhibidoException.class, () -> productoCtl.editar(1L, new Dtos.ProductoEdicion("X", BigDecimal.ONE, 1), vendedor));
        assertThrows(ProhibidoException.class, () -> productoCtl.eliminar(1L, vendedor));
        verifyNoInteractions(productos);
    }

    @Test
    void administradorCreaProductoYDevuelve201() {
        when(productos.crear(anyString(), anyInt(), any(), any(), anyString())).thenReturn(cafe());
        var resp = productoCtl.crear(new Dtos.ProductoRequest("Cafe", 10, new BigDecimal("25"), null), como("ana", "ADMINISTRADOR"));
        assertEquals(201, resp.getStatusCode().value());
        assertEquals("PRODUCTO_CAFE", resp.getBody().codigoQr());
        verify(productos).crear("Cafe", 10, new BigDecimal("25"), null, "ana");
    }

    @Test
    void administradorEliminaProductoYDevuelve204() {
        var resp = productoCtl.eliminar(3L, como("ana", "ADMINISTRADOR"));
        assertEquals(204, resp.getStatusCode().value());
        verify(productos).eliminar(3L, "ana");
    }

    @Test
    void cualquierRolPuedeConsultarProductos() {
        when(productos.listar()).thenReturn(List.of(cafe()));
        assertEquals(1, productoCtl.listar().size());
        assertTrue(productoCtl.listar().get(0).stockBajo(), "stock 10 <= umbral 20 (RN-04)");
    }

    // ---- Movimientos, historial y dashboard
    @Test
    void vendedorNoPuedeRegistrarEntradasSalidasNiVerHistorialNiDashboard() {
        var vendedor = como("luis", "VENDEDOR");
        assertThrows(ProhibidoException.class, () -> movimientoCtl.registrar(new Dtos.MovimientoRequest(1L, TipoMovimiento.ENTRADA, 5), vendedor));
        assertThrows(ProhibidoException.class, () -> movimientoCtl.historial(null, 50, vendedor));
        assertThrows(ProhibidoException.class, () -> movimientoCtl.dashboard(vendedor));
        verifyNoInteractions(movimientos, reportes);
    }

    @Test
    void vendedorSiPuedeVenderYSeRegistraConSuNombre() {
        Movimiento m = new Movimiento(cafe(), TipoMovimiento.VENTA, 2, Instant.now(), "luis", null);
        when(movimientos.vender(anyLong(), anyInt(), anyString())).thenReturn(m);

        var resp = movimientoCtl.vender(new Dtos.VentaRequest(1L, 2), como("luis", "VENDEDOR"));

        assertEquals(201, resp.getStatusCode().value());
        assertEquals("VENTA", resp.getBody().tipo().name());
        verify(movimientos).vender(1L, 2, "luis");
    }

    @Test
    void administradorConsultaHistorialYDashboard() {
        when(movimientos.listar(isNull(), anyInt())).thenReturn(List.of());
        when(reportes.dashboard()).thenReturn(new Dtos.DashboardResponse(0, 0, BigDecimal.ZERO, "Bajo", "Sin datos", 0));
        var admin = como("ana", "ADMINISTRADOR");
        assertTrue(movimientoCtl.historial(null, 50, admin).isEmpty());
        assertEquals("Sin datos", movimientoCtl.dashboard(admin).productoMasVendido());
    }

    // ---- Sincronizacion
    @Test
    void sincronizarPasaElRolAlServicio() {
        when(sync.procesar(any(), anyString(), org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(List.of());
        var req = new Dtos.SyncRequest(List.of());
        movimientoCtl.sincronizar(req, como("luis", "VENDEDOR"));
        movimientoCtl.sincronizar(req, como("ana", "ADMINISTRADOR"));
        verify(sync).procesar(req.movimientos(), "luis", false);
        verify(sync).procesar(req.movimientos(), "ana", true);
    }
}
