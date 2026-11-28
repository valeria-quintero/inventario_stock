package com.example.inventariostock.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Formato de fecha del historial local ("dd/MM/yyyy HH:mm") y conversion desde el servidor. */
object Fechas {

    private const val FORMATO_LOCAL = "dd/MM/yyyy HH:mm"

    fun ahora(): String = aTexto(System.currentTimeMillis())

    fun aTexto(millis: Long): String =
        SimpleDateFormat(FORMATO_LOCAL, Locale.getDefault()).format(Date(millis))

    fun desdeTexto(texto: String): Long =
        try {
            SimpleDateFormat(FORMATO_LOCAL, Locale.getDefault()).parse(texto)?.time
                ?: System.currentTimeMillis()
        } catch (e: Exception) {
            System.currentTimeMillis()
        }

    /**
     * El servidor entrega la fecha en ISO-8601 UTC (por ejemplo 2026-11-04T18:22:11.123Z).
     * Se lee a mano porque java.time.Instant exige Android 8 y la app admite Android 7 (API 24).
     */
    fun desdeServidor(texto: String?): Long {
        if (texto.isNullOrBlank()) return System.currentTimeMillis()
        val limpio = texto.trim()

        if (limpio.length >= 19 && limpio[10] == 'T') {
            return try {
                val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
                formato.timeZone = TimeZone.getTimeZone("UTC")
                formato.parse(limpio.substring(0, 19))?.time ?: System.currentTimeMillis()
            } catch (e: Exception) {
                System.currentTimeMillis()
            }
        }

        // Si algun dia el servidor envia segundos (con decimales) desde 1970
        val segundos = limpio.toDoubleOrNull()
        return if (segundos != null) (segundos * 1000).toLong() else System.currentTimeMillis()
    }
}
