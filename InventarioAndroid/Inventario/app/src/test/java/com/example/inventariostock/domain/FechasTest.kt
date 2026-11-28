package com.example.inventariostock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FechasTest {

    @Test
    fun `lee la fecha ISO del servidor en UTC`() {
        assertEquals(1_700_000_000_000L, Fechas.desdeServidor("2023-11-14T22:13:20.123456Z"))
    }

    @Test
    fun `ida y vuelta del formato local conserva el minuto`() {
        val texto = Fechas.aTexto(1_700_000_000_000L)
        assertEquals(texto, Fechas.aTexto(Fechas.desdeTexto(texto)))
    }

    @Test
    fun `acepta segundos con decimales`() {
        assertEquals(1_700_000_000_500L, Fechas.desdeServidor("1700000000.5"))
    }
}
