package com.example.inventariostock.data.remote

import com.example.inventariostock.BuildConfig
import com.example.inventariostock.data.TokenStore
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Permite cambiar la direccion del servidor sin recompilar la app: Retrofit se crea con
 * ApiConfig.BASE_URL_RETROFIT y este interceptor reemplaza esquema, host y puerto por los que el
 * usuario capturo en el inicio de sesion (se guardan en TokenStore).
 */
class BaseUrlInterceptor(
    private val tokenStore: TokenStore
) : Interceptor {

    override fun intercept(
        chain: Interceptor.Chain
    ): Response {

        var request = chain.request()

        val destino = tokenStore.servidor().toHttpUrlOrNull()

        if (destino != null) {
            val nuevaUrl = request.url.newBuilder()
                .scheme(destino.scheme)
                .host(destino.host)
                .port(destino.port)
                .build()

            request = request.newBuilder().url(nuevaUrl).build()
        }

        return chain.proceed(request)
    }
}

/**
 * Convierte lo que escribe el usuario en una direccion valida; devuelve null si no se puede interpretar
 * (o si en release se intenta usar HTTP sin cifrar).
 *
 *  - Vacio = direccion por defecto de la compilacion (ApiConfig.BASE_URL), si existe.
 *  - Sin esquema: en debug se asume http:// (emulador o telefono en la misma Wi-Fi); en release https://.
 *  - Con http:// explicito: solo se acepta en debug.
 */
fun normalizarServidor(texto: String, permitirHttp: Boolean = BuildConfig.DEBUG): String? {

    val limpio = texto.trim()

    if (limpio.isEmpty()) return ApiConfig.BASE_URL.ifBlank { null }

    val conEsquema = when {
        limpio.startsWith("http://") || limpio.startsWith("https://") -> limpio
        permitirHttp -> "http://$limpio"
        else -> "https://$limpio"
    }

    val url = conEsquema.toHttpUrlOrNull() ?: return null

    if (url.scheme == "http" && !permitirHttp) return null

    return "${url.scheme}://${url.host}:${url.port}/"
}

/** Direccion del WebSocket: la misma que REST, con esquema ws:// o wss://. */
fun urlWebSocket(servidor: String): String? {
    val base = servidor.toHttpUrlOrNull() ?: return null
    return base.newBuilder().encodedPath("/ws/eventos").build().toString()
}
