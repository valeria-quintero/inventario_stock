package com.example.inventariostock.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {

    // Autenticacion (nginx la publica en /api/auth/*)
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    /** Cierra la sesion en el servidor: revoca el access token y el refresh token. */
    @POST("api/auth/logout")
    suspend fun logout(@Body request: RefreshRequest): Response<Unit>

    @GET("api/productos")
    suspend fun obtenerProductos(): List<ProductoApi>

    /** CU-12 / proceso 8.4: busca un producto por su codigo QR. */
    @GET("api/productos/qr/{codigo}")
    suspend fun productoPorQr(@Path("codigo") codigo: String): ProductoApi

    /** Historial (solo administrador); el servidor lo entrega del mas reciente al mas antiguo. */
    @GET("api/movimientos")
    suspend fun obtenerMovimientos(@Query("limite") limite: Int): List<MovimientoApi>

    @POST("api/sync/movimientos")
    suspend fun sincronizarMovimientos(@Body request: SyncRequest): SyncResponse
}
