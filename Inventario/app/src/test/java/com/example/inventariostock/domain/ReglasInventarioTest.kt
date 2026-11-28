package com.example.inventariostock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ReglasInventarioTest {

    private fun rechaza(mensaje: String, accion: () -> Unit) {
        try {
            accion()
            fail("Debio lanzar ReglaNegocioException: $mensaje")
        } catch (e: ReglaNegocioException) {
            assertEquals(mensaje, e.message)
        }
    }

    @Test
    fun `RN-04 stock bajo es de 20 unidades o menos`() {
        assertTrue(ReglasInventario.esStockBajo(20))
        assertTrue(ReglasInventario.esStockBajo(0))
        assertFalse(ReglasInventario.esStockBajo(21))
    }

    @Test
    fun `RN-05 estado del inventario por stock total`() {
        assertEquals("Inventario saludable", ReglasInventario.estadoInventario(1001))
        assertEquals("Inventario medio", ReglasInventario.estadoInventario(1000))
        assertEquals("Inventario medio", ReglasInventario.estadoInventario(201))
        assertEquals("Inventario bajo", ReglasInventario.estadoInventario(200))
        assertEquals("Inventario bajo", ReglasInventario.estadoInventario(0))
    }

    @Test
    fun `RN-02 el QR se genera del nombre igual que el servidor`() {
        assertEquals("PRODUCTO_COCA COLA", ReglasInventario.codigoQrPorDefecto("  Coca Cola "))
    }

    @Test
    fun `RN-01 no se puede sacar mas que el stock`() {
        rechaza("Stock insuficiente") { ReglasInventario.validarSalida(5, 6) }
        ReglasInventario.validarSalida(5, 5)
    }

    @Test
    fun `la cantidad debe ser mayor a cero`() {
        rechaza("La cantidad debe ser mayor a cero") { ReglasInventario.validarCantidad(0) }
        rechaza("La cantidad debe ser mayor a cero") { ReglasInventario.validarSalida(5, -1) }
    }

    @Test
    fun `una entrada no puede desbordar el stock`() {
        rechaza("El stock resultante es demasiado grande") {
            ReglasInventario.validarEntrada(Int.MAX_VALUE, 1)
        }
    }

    @Test
    fun `validacion de producto`() {
        ReglasInventario.validarProducto("Pila", 0, 0.0)
        rechaza("El nombre es obligatorio") { ReglasInventario.validarProducto("  ", 1, 1.0) }
        rechaza("El stock no puede ser negativo") { ReglasInventario.validarProducto("A", -1, 1.0) }
        rechaza("El precio no puede ser negativo") { ReglasInventario.validarProducto("A", 1, -0.5) }
        rechaza("El precio no puede ser negativo") { ReglasInventario.validarProducto("A", 1, Double.NaN) }
        rechaza("El nombre no puede pasar de 90 caracteres") {
            ReglasInventario.validarProducto("x".repeat(91), 1, 1.0)
        }
    }
}
