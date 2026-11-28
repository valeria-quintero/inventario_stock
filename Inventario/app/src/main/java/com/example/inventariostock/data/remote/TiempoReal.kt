package com.example.inventariostock.data.remote

import com.example.inventariostock.data.TokenStore
import com.google.gson.JsonParser
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.random.Random

/**
 * Sincronizacion en tiempo real por WebSocket (wss://servidor/ws/eventos).
 *
 * El servidor solo avisa "algo cambio" ({"tipo":"cambio","entidad":"venta"}); las pantallas vuelven a
 * pedir sus datos por REST/sincronizacion, asi PostgreSQL sigue siendo la fuente de verdad y los permisos
 * por rol se aplican en el servidor.
 *
 *  - Autenticacion: cabecera Authorization: Bearer <access token> en el apreton de manos.
 *  - La conexion vive solo mientras alguna pantalla esta visible ([adquirir]/[liberar]): no gasta bateria
 *    en segundo plano.
 *  - Reconexion automatica con espera exponencial (1 s a 30 s). Cada reconexion emite un evento para que
 *    las pantallas se pongan al dia con lo ocurrido mientras no habia conexion (y se reenvian los
 *    movimientos pendientes al sincronizar).
 *  - Si el servidor cierra con 4401 (sesion revocada) o rechaza el token con 401, se intenta renovar la
 *    sesion; si el servidor la rechaza, SesionRefresher borra la sesion y la app vuelve al login.
 */
@Singleton
class TiempoReal @Inject constructor(
    private val tokenStore: TokenStore,
    private val refresher: SesionRefresher
) {

    // pingInterval: OkHttp envia ping de protocolo cada 25 s (mantiene viva la conexion por nginx y Funnel).
    private val cliente = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _eventos = MutableSharedFlow<Unit>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emite cuando hay algo que actualizar: un cambio de otro dispositivo o una reconexion. */
    val eventos: SharedFlow<Unit> = _eventos.asSharedFlow()

    private val _conectado = MutableStateFlow(false)
    val conectado: StateFlow<Boolean> = _conectado.asStateFlow()

    private val candado = Any()
    private var pantallas = 0
    private var generacion = 0
    private var socket: WebSocket? = null
    private var intentos = 0
    private var huboConexion = false
    private var tareaConexion: Job? = null
    private var tareaAviso: Job? = null

    /** Una pantalla visible necesita el canal. */
    fun adquirir() = synchronized(candado) {
        pantallas++
        if (pantallas == 1) conectar()
    }

    fun liberar() = synchronized(candado) {
        if (pantallas > 0) pantallas--
        if (pantallas == 0) desconectar()
    }

    private fun conectar() = synchronized(candado) {
        generacion++
        val miGeneracion = generacion
        tareaConexion?.cancel()
        tareaConexion = ambito.launch {
            if (!tokenStore.haySesion()) return@launch

            if (tokenStore.token() == null || tokenStore.venceEnMenosDe(60)) {
                if (refresher.renovar() == SesionRefresher.Resultado.RECHAZADA) return@launch
            }
            val token = tokenStore.token()
            val url = urlWebSocket(tokenStore.servidor())
            if (token == null || url == null) {
                reintentar(miGeneracion)
                return@launch
            }
            val peticion = try {
                Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            } catch (e: IllegalArgumentException) {
                reintentar(miGeneracion)
                return@launch
            }
            synchronized(candado) {
                if (miGeneracion == generacion) socket = cliente.newWebSocket(peticion, Escucha(miGeneracion))
            }
        }
    }

    private fun desconectar() {
        generacion++
        tareaConexion?.cancel()
        tareaAviso?.cancel()
        socket?.close(1000, null)
        socket = null
        intentos = 0
        huboConexion = false
        _conectado.value = false
    }

    private fun reintentar(miGeneracion: Int) {
        val espera: Long
        synchronized(candado) {
            if (miGeneracion != generacion || pantallas == 0) return
            val base = min(30_000L, 1_000L shl min(intentos, 5))
            intentos++
            espera = base / 2 + Random.nextLong(base / 2 + 1)
            tareaConexion?.cancel()
            tareaConexion = ambito.launch {
                delay(espera)
                synchronized(candado) { if (miGeneracion != generacion || pantallas == 0) return@launch }
                conectar()
            }
        }
    }

    /** Agrupa rafagas de avisos (p. ej. una sincronizacion con varios movimientos) en un solo evento. */
    private fun avisar() {
        synchronized(candado) {
            if (tareaAviso?.isActive == true) return
            tareaAviso = ambito.launch {
                delay(150)
                _eventos.emit(Unit)
            }
        }
    }

    private inner class Escucha(private val miGeneracion: Int) : WebSocketListener() {

        private fun vigente() = synchronized(candado) { miGeneracion == generacion }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!vigente()) return
            _conectado.value = true
            val reconexion = synchronized(candado) {
                intentos = 0
                val r = huboConexion
                huboConexion = true
                r
            }
            if (reconexion) avisar() // ponerse al dia tras haber perdido la conexion
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!vigente()) return
            val tipo = try {
                JsonParser.parseString(text).asJsonObject.get("tipo")?.asString
            } catch (e: Exception) {
                null
            }
            if (tipo == "cambio") avisar()
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!vigente()) return
            _conectado.value = false
            ambito.launch { recuperar(code == CODIGO_SESION_REVOCADA) }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!vigente()) return
            _conectado.value = false
            ambito.launch { recuperar(response?.code == 401) }
        }

        private fun recuperar(sesionPosiblementeInvalida: Boolean) {
            if (sesionPosiblementeInvalida) {
                // Token vencido o sesion revocada: la renovacion lo aclara.
                if (refresher.renovar() == SesionRefresher.Resultado.RECHAZADA) return
            }
            reintentar(miGeneracion)
        }
    }

    companion object {
        /** Codigo de cierre que usa el servidor cuando la sesion fue revocada. */
        const val CODIGO_SESION_REVOCADA = 4401
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TiempoRealEntryPoint {
    fun tiempoReal(): TiempoReal
}
