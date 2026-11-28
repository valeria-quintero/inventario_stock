package com.example.inventariostock.data.remote

data class LoginRequest(
    val usuario: String,
    val password: String
)

/**
 * token = access token (vida corta, ~15 min). refreshToken permite renovarlo sin pedir la contrasena;
 * se guarda cifrado (ver TokenStore) y se rota en cada renovacion.
 */
data class LoginResponse(
    val token: String,
    val usuario: String,
    val rol: String,
    val expiraEnSegundos: Long,
    val refreshToken: String? = null,
    val refreshExpiraEnSegundos: Long = 0
)

data class RefreshRequest(
    val refreshToken: String?
)

/** Producto tal como lo entrega el servicio de inventario. */
data class ProductoApi(
    val id: Long,
    val nombre: String,
    val stock: Int,
    val precio: Double,
    val codigoQr: String,
    val stockBajo: Boolean = false
)

/** Movimiento del historial del servidor (solo lo puede consultar el administrador). */
data class MovimientoApi(
    val id: Long?,
    val producto: String?,
    val codigoQr: String?,
    val tipo: String,
    val cantidad: Int,
    val fecha: String?,
    val usuario: String?
)

/** Movimiento pendiente que la app envia al servidor. */
data class MovimientoSyncApi(
    val refCliente: String,
    val codigoQr: String,
    val nombre: String?,
    val precio: Double?,
    val tipo: String,
    val cantidad: Int,
    val fecha: Long
)

data class SyncRequest(
    val movimientos: List<MovimientoSyncApi>
)

data class SyncResultadoApi(
    val refCliente: String,
    val estado: String,
    val detalle: String?
)

data class SyncResponse(
    val resultados: List<SyncResultadoApi>
)
