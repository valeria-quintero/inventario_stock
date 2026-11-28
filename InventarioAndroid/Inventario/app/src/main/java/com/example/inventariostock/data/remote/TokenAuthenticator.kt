package com.example.inventariostock.data.remote

import com.example.inventariostock.data.TokenStore
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * OkHttp la invoca cuando el servidor responde 401 (token vencido o sesion revocada): intenta renovar
 * la sesion una vez y repite la peticion con el access token nuevo. Si la renovacion no es posible
 * devuelve null y el 401 llega a la capa superior.
 */
class TokenAuthenticator(
    private val tokenStore: TokenStore,
    private val refresher: SesionRefresher
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {

        if (AuthInterceptor.esRutaDeAcceso(response.request.url.encodedPath)) return null
        if (intentosPrevios(response) >= 1) return null

        val enviado = response.request.header("Authorization")?.removePrefix("Bearer ")

        return when (refresher.renovar(enviado)) {
            SesionRefresher.Resultado.RENOVADA ->
                tokenStore.token()?.let { nuevo ->
                    response.request.newBuilder()
                        .header("Authorization", "Bearer $nuevo")
                        .build()
                }
            else -> null
        }
    }

    private fun intentosPrevios(response: Response): Int {
        var n = 0
        var anterior = response.priorResponse
        while (anterior != null) {
            n++
            anterior = anterior.priorResponse
        }
        return n
    }
}
