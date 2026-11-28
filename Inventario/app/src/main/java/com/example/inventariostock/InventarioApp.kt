package com.example.inventariostock

import android.app.Application
import android.content.Intent
import android.widget.Toast
import com.example.inventariostock.data.SessionManager
import com.example.inventariostock.data.remote.SesionRefresher
import com.example.inventariostock.ui.MainActivity
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class InventarioApp : Application() {

    @Inject
    lateinit var refresher: SesionRefresher

    override fun onCreate() {
        super.onCreate()

        // Si el servidor revoca la sesion (cierre desde otro dispositivo, administrador, sesion vencida),
        // la app borra los datos de sesion y vuelve al inicio de sesion sin quedarse con una sesion "zombi".
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            refresher.sesionRevocada.collect {
                SessionManager(this@InventarioApp).cerrarSesion()
                Toast.makeText(
                    this@InventarioApp,
                    "Tu sesión fue cerrada. Inicia sesión de nuevo.",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(
                    Intent(this@InventarioApp, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            }
        }
    }
}
