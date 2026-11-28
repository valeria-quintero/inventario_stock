package com.example.inventariostock.data.remote

import com.example.inventariostock.data.TokenStore
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Agrega el access token a cada peticion. Si esta por vencer (o ya vencio) y hay un refresh token,
 * lo renueva antes de enviar. Las rutas de login y refresh no llevan token.
 */
class AuthInterceptor(
    private val tokenStore: TokenStore,
    private val refresher: SesionRefresher
) : Interceptor {

    override fun intercept(
        chain: Interceptor.Chain
    ): Response {

        val original = chain.request()
        val ruta = original.url.encodedPath

        if (esRutaDeAcceso(ruta)) {
            return chain.proceed(
                original.newBuilder().header("X-Device", SesionRefresher.nombreDispositivo()).build()
            )
        }

        if (tokenStore.refreshToken() != null &&
            (tokenStore.token() == null || tokenStore.venceEnMenosDe(60))
        ) {
            refresher.renovar()
        }

        val token = tokenStore.token()

        val request = original.newBuilder()
            .header("X-Device", SesionRefresher.nombreDispositivo())
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()

        return chain.proceed(request)
    }

    companion object {
        fun esRutaDeAcceso(ruta: String): Boolean =
            ruta.endsWith("/auth/login") || ruta.endsWith("/auth/refresh")
    }
}
