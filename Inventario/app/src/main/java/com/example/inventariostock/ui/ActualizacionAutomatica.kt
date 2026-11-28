package com.example.inventariostock.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.inventariostock.data.remote.TiempoReal
import com.example.inventariostock.data.remote.TiempoRealEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mantiene la pantalla al dia mientras esta visible (STARTED):
 *
 *  - Tiempo real: abre el WebSocket (compartido por todas las pantallas) y ejecuta [accion] cada vez
 *    que otro dispositivo registra una venta, un producto o un movimiento, y tambien al reconectarse.
 *  - Respaldo: ejecuta [accion] al abrir y cada [intervaloMs] (4 veces mas espaciado si el WebSocket esta
 *    conectado). Si el tiempo real falla, la app sigue actualizandose igual.
 *
 * Al salir de la pantalla o enviar la app a segundo plano se cierra el canal y se detiene todo:
 * no gasta bateria ni datos.
 */
@Composable
fun ActualizacionAutomatica(
    intervaloMs: Long = 8_000L,
    accion: () -> Unit
) {
    val propietario = LocalLifecycleOwner.current
    val contexto = LocalContext.current.applicationContext
    val tiempoReal: TiempoReal = remember {
        EntryPointAccessors.fromApplication(contexto, TiempoRealEntryPoint::class.java).tiempoReal()
    }
    val accionActual by rememberUpdatedState(accion)

    LaunchedEffect(propietario) {
        propietario.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            tiempoReal.adquirir()
            try {
                launch { tiempoReal.eventos.collect { accionActual() } }
                while (true) {
                    accionActual()
                    delay(if (tiempoReal.conectado.value) intervaloMs * 4 else intervaloMs)
                }
            } finally {
                tiempoReal.liberar()
            }
        }
    }
}
