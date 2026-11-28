package com.example.inventariostock.data.remote

import com.example.inventariostock.BuildConfig

object ApiConfig {

    /**
     * Direccion por defecto del servidor. NO esta escrita en el codigo: viene de BuildConfig.BASE_URL
     * (ver app/build.gradle.kts), y es distinta segun el tipo de compilacion:
     *
     *  - debug   -> http://10.0.2.2:8080/ (emulador de Android Studio; solo desarrollo).
     *  - release -> el valor de -PINVENTARIO_BASE_URL=https://tu-equipo.tu-red.ts.net/ al compilar
     *               (la direccion HTTPS publica de Tailscale Funnel). Sin HTTP, sin IP privadas.
     *               Si no se indica queda vacio y la app pide la direccion en "Configurar servidor".
     *
     * La pantalla de acceso permite escribir otra direccion sin recompilar y la app la recuerda
     * (ver BaseUrlInterceptor). REST y WebSocket usan siempre esta misma direccion base.
     */
    val BASE_URL: String = BuildConfig.BASE_URL

    /** Retrofit exige una URL base valida; si no hay servidor configurado se usa un marcador que nunca resuelve. */
    val BASE_URL_RETROFIT: String =
        BASE_URL.ifBlank { "https://configura-el-servidor.invalid/" }
}
