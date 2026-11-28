package com.inventario.inv;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.TipoMovimiento;
import com.inventario.inv.repo.MovimientoRepository;
import com.inventario.inv.repo.ProductoRepository;
import com.inventario.inv.service.ConflictoException;
import com.inventario.inv.service.NoEncontradoException;
import com.inventario.inv.service.ProductoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** CU-03, CU-04, CU-05, CU-06 (RF-03 a RF-06, RN-02, RN-03). */
class ProductoServiceTest {

    private ProductoRepository productos;
    private MovimientoRepository movimientos;
    private ProductoService servicio;

    @BeforeEach
    void preparar() {
        productos = mock(ProductoRepository.class);
        movimientos = mock(MovimientoRepository.class);
        servicio = new ProductoService(productos, movimientos);
        when(productos.save(any(Producto.class))).thenAnswer(i -> i.getArgument(0));
        when(movimientos.save(any(Movimiento.class))).thenAnswer(i -> i.getArgument(0));
    }

    private Producto producto(Long id, String nombre, int stock) {
        Producto p = new Producto(nombre, stock, new BigDecimal("10.00"), Producto.codigoQrPorDefecto(nombre));
        ReflectionTestUtils.setField(p, "id", id);
        return p;
    }

    // ---------------------------------------------------------------- CU-03
    @Test
    void crearGeneraQrPorDefectoYRegistraMovimientoAlta() {
        Producto p = servicio.crear("Cafe", 25, new BigDecimal("85"), null, "admin");

        assertEquals("PRODUCTO_CAFE", p.getCodigoQr());
        ArgumentCaptor<Movimiento> captor = ArgumentCaptor.forClass(Movimiento.class);
        verify(movimientos).save(captor.capture());
        assertEquals(TipoMovimiento.ALTA, captor.getValue().getTipo());
        assertEquals(25, captor.getValue().getCantidad());
        assertEquals("admin", captor.getValue().getUsuario());
    }

    @Test
    void crearConQrVacioTambienUsaElPorDefecto() {
        assertEquals("PRODUCTO_TE", servicio.crear("Te", 1, BigDecimal.ONE, "   ", "admin").getCodigoQr());
    }

    @Test
    void crearRespetaUnQrIndicadoPorElCliente() {
        assertEquals("MI-QR-1", servicio.crear("Cafe", 1, BigDecimal.ONE, " MI-QR-1 ", "admin").getCodigoQr());
    }

    @Test
    void crearConQrRepetidoLanzaConflictoYNoGuardaNada() {
        when(productos.existsByCodigoQr("PRODUCTO_CAFE")).thenReturn(true);
        assertThrows(ConflictoException.class, () -> servicio.crear("Cafe", 5, BigDecimal.ONE, null, "admin"));
        verify(productos, never()).save(any());
        verify(movimientos, never()).save(any());
    }

    @Test
    void crearConDatosInvalidosSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> servicio.crear(" ", 1, BigDecimal.ONE, null, "admin"));
        assertThrows(IllegalArgumentException.class, () -> servicio.crear("X", -1, BigDecimal.ONE, null, "admin"));
        assertThrows(IllegalArgumentException.class, () -> servicio.crear("X", 1, new BigDecimal("-1"), null, "admin"));
        verify(movimientos, never()).save(any());
    }

    // ---------------------------------------------------------------- CU-04
    @Test
    void listarDevuelveProductosOrdenadosPorNombreSinImportarMayusculas() {
        when(productos.findAll()).thenReturn(List.of(producto(1L, "zanahoria", 1), producto(2L, "Arroz", 1), producto(3L, "cafe", 1)));
        assertEquals(List.of("Arroz", "cafe", "zanahoria"), servicio.listar().stream().map(Producto::getNombre).toList());
    }

    @Test
    void obtenerYPorQrDevuelvenElProducto() {
        Producto p = producto(1L, "Cafe", 3);
        when(productos.findById(1L)).thenReturn(Optional.of(p));
        when(productos.findByCodigoQr("PRODUCTO_CAFE")).thenReturn(Optional.of(p));
        assertSame(p, servicio.obtener(1L));
        assertSame(p, servicio.porQr("PRODUCTO_CAFE"));
    }

    @Test
    void obtenerYPorQrInexistentesLanzanNoEncontrado() {
        when(productos.findById(99L)).thenReturn(Optional.empty());
        when(productos.findByCodigoQr("NADA")).thenReturn(Optional.empty());
        assertThrows(NoEncontradoException.class, () -> servicio.obtener(99L));
        assertThrows(NoEncontradoException.class, () -> servicio.porQr("NADA"));
    }

    // ---------------------------------------------------------------- CU-05
    @Test
    void editarCambiaNombreYPrecioSinRegistrarMovimientoSiElStockNoCambia() {
        Producto p = producto(1L, "Cafe", 10);
        when(productos.findByIdForUpdate(1L)).thenReturn(Optional.of(p));

        servicio.editar(1L, "Cafe molido", new BigDecimal("99.90"), 10, "admin");

        assertEquals("Cafe molido", p.getNombre());
        assertEquals(new BigDecimal("99.90"), p.getPrecio());
        verify(movimientos, never()).save(any());
    }

    @Test
    void editarConStockDistintoRegistraAjuste() {
        Producto p = producto(1L, "Cafe", 10);
        when(productos.findByIdForUpdate(1L)).thenReturn(Optional.of(p));

        servicio.editar(1L, null, null, 4, "admin");

        assertEquals(4, p.getStock());
        ArgumentCaptor<Movimiento> captor = ArgumentCaptor.forClass(Movimiento.class);
        verify(movimientos).save(captor.capture());
        assertEquals(TipoMovimiento.AJUSTE, captor.getValue().getTipo());
        assertEquals(4, captor.getValue().getCantidad());
    }

    @Test
    void editarConStockNegativoSeRechazaYNoCambiaNada() {
        Producto p = producto(1L, "Cafe", 10);
        when(productos.findByIdForUpdate(1L)).thenReturn(Optional.of(p));
        assertThrows(IllegalArgumentException.class, () -> servicio.editar(1L, null, null, -5, "admin"));
        assertEquals(10, p.getStock());
        verify(movimientos, never()).save(any());
    }

    @Test
    void editarProductoInexistenteLanzaNoEncontrado() {
        when(productos.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        assertThrows(NoEncontradoException.class, () -> servicio.editar(7L, "X", BigDecimal.ONE, 1, "admin"));
    }

    // ---------------------------------------------------------------- CU-06
    @Test
    void eliminarConservaElHistorialRegistraBajaYBorraElProducto() {
        Producto p = producto(5L, "Cafe", 10);
        when(productos.findById(5L)).thenReturn(Optional.of(p));

        servicio.eliminar(5L, "admin");

        verify(movimientos).desvincularProducto(5L);
        ArgumentCaptor<Movimiento> captor = ArgumentCaptor.forClass(Movimiento.class);
        verify(movimientos).save(captor.capture());
        Movimiento baja = captor.getValue();
        assertEquals(TipoMovimiento.BAJA, baja.getTipo());
        assertNull(baja.getProducto(), "la baja no apunta a un producto que ya no existe");
        assertEquals("Cafe", baja.getProductoNombre());
        assertEquals("PRODUCTO_CAFE", baja.getCodigoQr());
        verify(productos).delete(p);
    }

    @Test
    void eliminarProductoInexistenteLanzaNoEncontradoYNoBorraNada() {
        when(productos.findById(9L)).thenReturn(Optional.empty());
        assertThrows(NoEncontradoException.class, () -> servicio.eliminar(9L, "admin"));
        verify(productos, never()).delete(any());
        verify(movimientos, never()).save(any());
    }
}
