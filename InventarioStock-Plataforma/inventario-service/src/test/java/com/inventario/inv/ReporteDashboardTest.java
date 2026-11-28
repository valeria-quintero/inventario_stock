package com.inventario.inv;

import com.inventario.inv.domain.Producto;
import com.inventario.inv.repo.MovimientoRepository;
import com.inventario.inv.repo.ProductoRepository;
import com.inventario.inv.service.ReporteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** CU-10 / RF-12: indicadores del dashboard (RN-04 a RN-07). */
class ReporteDashboardTest {

    private ProductoRepository productos;
    private MovimientoRepository movimientos;
    private ReporteService servicio;

    @BeforeEach
    void preparar() {
        productos = mock(ProductoRepository.class);
        movimientos = mock(MovimientoRepository.class);
        servicio = new ReporteService(productos, movimientos);
    }

    private Producto p(String nombre, int stock, String precio) {
        return new Producto(nombre, stock, new BigDecimal(precio), "PRODUCTO_" + nombre.toUpperCase());
    }

    @Test
    void calculaTotalesValorYEstadoDelInventario() {
        when(productos.findAll()).thenReturn(List.of(p("Cafe", 60, "85.00"), p("Te", 10, "42.50"), p("Leche", 105, "26.50")));
        when(productos.countByStockLessThanEqual(Producto.UMBRAL_STOCK_BAJO)).thenReturn(1L);
        when(movimientos.masVendidos(any())).thenReturn(List.<Object[]>of(new Object[]{"Leche", 65L}));

        var d = servicio.dashboard();

        assertEquals(3, d.totalProductos());
        assertEquals(175, d.stockTotal());
        // 60*85 + 10*42.50 + 105*26.50 = 5100 + 425 + 2782.50
        assertEquals(0, new BigDecimal("8307.50").compareTo(d.valorInventario()));
        assertEquals("Bajo", d.estadoInventario());
        assertEquals("Leche", d.productoMasVendido());
        assertEquals(1, d.productosStockBajo());
    }

    @Test
    void sinProductosNiVentasDevuelveCerosYSinDatos() {
        when(productos.findAll()).thenReturn(List.of());
        when(productos.countByStockLessThanEqual(anyInt())).thenReturn(0L);
        when(movimientos.masVendidos(any())).thenReturn(List.of());

        var d = servicio.dashboard();

        assertEquals(0, d.totalProductos());
        assertEquals(0, d.stockTotal());
        assertEquals(0, BigDecimal.ZERO.compareTo(d.valorInventario()));
        assertEquals("Bajo", d.estadoInventario());
        assertEquals("Sin datos", d.productoMasVendido());
    }

    @Test
    void elUmbralDeStockBajoSeConsultaConElValorDeLaRegla() {
        when(productos.findAll()).thenReturn(List.of());
        when(productos.countByStockLessThanEqual(20)).thenReturn(7L);
        when(movimientos.masVendidos(any())).thenReturn(List.of());
        assertEquals(7, servicio.dashboard().productosStockBajo());
    }
}
