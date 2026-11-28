package com.inventario.inv;

import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.StockInsuficienteException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ProductoTest {

    private Producto producto(int stock) {
        return new Producto("Cafe", stock, new BigDecimal("25.00"), "PRODUCTO_CAFE");
    }

    @Test
    void ventaDescuentaStock() {
        Producto p = producto(10);
        p.venderUnidades(4);
        assertEquals(6, p.getStock());
    }

    @Test
    void ventaMayorAlStockSeRechazaYNoCambiaNada() {
        Producto p = producto(3);
        assertThrows(StockInsuficienteException.class, () -> p.venderUnidades(4));
        assertEquals(3, p.getStock());
    }

    @Test
    void entradaYSalidaAjustanStock() {
        Producto p = producto(5);
        p.registrarEntrada(10);
        p.registrarSalida(3);
        assertEquals(12, p.getStock());
    }

    @Test
    void cantidadCeroONegativaEsInvalida() {
        Producto p = producto(5);
        assertThrows(IllegalArgumentException.class, () -> p.registrarEntrada(0));
        assertThrows(IllegalArgumentException.class, () -> p.venderUnidades(-1));
    }

    @Test
    void stockBajoEnElUmbral() {
        assertTrue(producto(20).esStockBajo());
        assertFalse(producto(21).esStockBajo());
    }

    @Test
    void valorEnInventarioEsStockPorPrecio() {
        assertEquals(new BigDecimal("125.00"), producto(5).valorEnInventario());
    }

    @Test
    void codigoQrPorDefectoCoincideConLaAppMovil() {
        assertEquals("PRODUCTO_LECHE ENTERA", Producto.codigoQrPorDefecto(" Leche entera "));
    }

    @Test
    void ventaDeTodoElStockDejaCero() {
        Producto p = producto(3);
        p.venderUnidades(3);
        assertEquals(0, p.getStock());
    }

    @Test
    void elConstructorValidaNombreStockYPrecio() {
        assertThrows(IllegalArgumentException.class, () -> new Producto(null, 1, BigDecimal.ONE, "QR"));
        assertThrows(IllegalArgumentException.class, () -> new Producto("  ", 1, BigDecimal.ONE, "QR"));
        assertThrows(IllegalArgumentException.class, () -> new Producto("X", -1, BigDecimal.ONE, "QR"));
        assertThrows(IllegalArgumentException.class, () -> new Producto("X", 1, null, "QR"));
        assertThrows(IllegalArgumentException.class, () -> new Producto("X", 1, new BigDecimal("-0.01"), "QR"));
    }

    @Test
    void ajustarStockFijaElValorYNoAceptaNegativos() {
        Producto p = producto(5);
        p.ajustarStock(0);
        assertEquals(0, p.getStock());
        assertThrows(IllegalArgumentException.class, () -> p.ajustarStock(-1));
        assertEquals(0, p.getStock());
    }

    @Test
    void actualizarDatosIgnoraNulosYValidaElPrecio() {
        Producto p = producto(5);
        p.actualizarDatos(null, null);
        assertEquals("Cafe", p.getNombre());
        p.actualizarDatos("  Cafe molido ", new BigDecimal("30.00"));
        assertEquals("Cafe molido", p.getNombre());
        assertEquals(new BigDecimal("30.00"), p.getPrecio());
        assertThrows(IllegalArgumentException.class, () -> p.actualizarDatos("X", new BigDecimal("-1")));
    }

    @Test
    void stockCeroEsStockBajo() {
        assertTrue(producto(0).esStockBajo());
    }

    @Test
    void salidaMayorAlStockSeRechazaIgualQueUnaVenta() {
        Producto p = producto(2);
        assertThrows(StockInsuficienteException.class, () -> p.registrarSalida(3));
        assertEquals(2, p.getStock());
    }
}
