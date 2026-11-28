package com.example.inventariostock.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La direccion del servidor: en produccion solo HTTPS, y REST y WebSocket comparten la misma base. */
class ServidorTest {

    @Test
    fun enProduccionUnaDireccionSinEsquemaSeInterpretaComoHttps() {
        assertEquals(
            "https://mi-equipo.mi-red.ts.net:443/",
            normalizarServidor("mi-equipo.mi-red.ts.net", permitirHttp = false)
        )
    }

    @Test
    fun enProduccionSeAceptaHttpsExplicito() {
        assertEquals(
            "https://mi-equipo.mi-red.ts.net:443/",
            normalizarServidor("https://mi-equipo.mi-red.ts.net/", permitirHttp = false)
        )
    }

    @Test
    fun enProduccionSeRechazaHttpSinCifrar() {
        assertNull(normalizarServidor("http://192.168.1.20:8080", permitirHttp = false))
        assertNull(normalizarServidor("http://mi-equipo.mi-red.ts.net", permitirHttp = false))
    }

    @Test
    fun enDesarrolloUnaIpSinEsquemaUsaHttp() {
        assertEquals("http://192.168.1.20:8080/", normalizarServidor("192.168.1.20:8080", permitirHttp = true))
    }

    @Test
    fun enDesarrolloTambienSeAceptaHttps() {
        assertEquals(
            "https://mi-equipo.mi-red.ts.net:443/",
            normalizarServidor("https://mi-equipo.mi-red.ts.net", permitirHttp = true)
        )
    }

    @Test
    fun unaDireccionInvalidaDevuelveNull() {
        assertNull(normalizarServidor("http://", permitirHttp = true))
        assertNull(normalizarServidor("https://exa mple.com", permitirHttp = false))
    }

    @Test
    fun elWebSocketUsaLaMismaDireccionQueRestConEsquemaWss() {
        val ws = urlWebSocket("https://mi-equipo.mi-red.ts.net:443/")
        assertEquals("https://mi-equipo.mi-red.ts.net/ws/eventos", ws)
        assertTrue(ws!!.endsWith("/ws/eventos"))
    }

    @Test
    fun elWebSocketConservaElPuertoDeDesarrollo() {
        assertEquals("http://192.168.1.20:8080/ws/eventos", urlWebSocket("http://192.168.1.20:8080/"))
    }

    @Test
    fun lasRutasDeAccesoNoLlevanToken() {
        assertTrue(AuthInterceptor.esRutaDeAcceso("/api/auth/login"))
        assertTrue(AuthInterceptor.esRutaDeAcceso("/api/auth/refresh"))
        assertTrue(AuthInterceptor.esRutaDeAcceso("/auth/login"))
        assertTrue(!AuthInterceptor.esRutaDeAcceso("/api/auth/logout"))
        assertTrue(!AuthInterceptor.esRutaDeAcceso("/api/productos"))
    }
}
