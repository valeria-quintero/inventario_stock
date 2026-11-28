package com.example.inventariostock.data.remote

import android.os.Build
import com.example.inventariostock.data.TokenStore
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Renueva el access token con el refresh token (POST /api/auth/refresh).
 *
 * Distingue lo que importa para la experiencia sin conexion:
 *  - RENOVADA: listo, hay un access token nuevo.
 *  - RECHAZADA: el servidor dijo que la sesion fue revocada o vencio -> se borra la sesion local y se
 *    avisa por [sesionRevocada] para volver al inicio de sesion.
 *  - SIN_RED: el servidor no respondio. La sesion NO se toca (la app sigue funcionando con Room).
 *
 * Todas las renovaciones pasan por un unico candado: varias peticiones que reciben 401 a la vez
 * provocan una sola renovacion (el refresh token rota, usarlo dos veces lo invalidaria).
 */
class SesionRefresher(
    private val tokenStore: TokenStore,
    private val cliente: OkHttpClient
) {

    enum class Resultado { RENOVADA, RECHAZADA, SIN_RED, SIN_SESION }

    private val _sesionRevocada = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sesionRevocada: SharedFlow<Unit> = _sesionRevocada.asSharedFlow()

    private val candado = Any()
    private val gson = Gson()

    @Volatile
    private var ultimoFalloDeRed = 0L

    /**
     * @param tokenUsado access token con el que fallo la peticion (null si aun no se habia enviado uno).
     *   Si otro hilo ya lo renovo mientras esperabamos el candado, no se vuelve a renovar.
     */
    fun renovar(tokenUsado: String? = null): Resultado = synchronized(candado) {
        val refresh = tokenStore.refreshToken() ?: return Resultado.SIN_SESION

        val actual = tokenStore.token()
        if (actual != null && actual != tokenUsado && !tokenStore.venceEnMenosDe(60)) {
            return Resultado.RENOVADA
        }
        // Tras un fallo de red no se insiste durante unos segundos (evita demorar cada peticion sin conexion).
        if (System.currentTimeMillis() - ultimoFalloDeRed < PAUSA_TRAS_FALLO_MS) return Resultado.SIN_RED

        val direccion = tokenStore.servidor() + "api/auth/refresh"
        val peticion = try {
            Request.Builder()
                .url(direccion)
                .header("X-Device", nombreDispositivo())
                .post(gson.toJson(RefreshRequest(refresh)).toRequestBody(JSON))
                .build()
        } catch (e: IllegalArgumentException) {
            return Resultado.SIN_RED // aun no hay un servidor valido configurado
        }

        try {
            cliente.newCall(peticion).execute().use { resp ->
                when {
                    resp.isSuccessful -> {
                        val nueva = gson.fromJson(resp.body?.string(), LoginResponse::class.java)
                        if (nueva?.token.isNullOrBlank()) {
                            ultimoFalloDeRed = System.currentTimeMillis()
                            return Resultado.SIN_RED
                        }
                        tokenStore.guardar(
                            nueva.token, nueva.usuario, nueva.rol, nueva.expiraEnSegundos, nueva.refreshToken
                        )
                        Resultado.RENOVADA
                    }
                    resp.code == 401 || resp.code == 403 -> {
                        tokenStore.limpiar()
                        _sesionRevocada.tryEmit(Unit)
                        Resultado.RECHAZADA
                    }
                    else -> {
                        ultimoFalloDeRed = System.currentTimeMillis()
                        Resultado.SIN_RED
                    }
                }
            }
        } catch (e: IOException) {
            ultimoFalloDeRed = System.currentTimeMillis()
            Resultado.SIN_RED
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val PAUSA_TRAS_FALLO_MS = 15_000L

        /** Nombre legible del equipo para la lista de sesiones (solo ASCII: va en una cabecera HTTP). */
        fun nombreDispositivo(): String =
            "Android ${Build.MODEL}".filter { it.code in 32..126 }.take(100)
    }
}
