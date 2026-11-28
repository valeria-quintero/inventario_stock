package com.example.inventariostock.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.example.inventariostock.data.SessionManager
import com.example.inventariostock.data.TokenStore
import com.example.inventariostock.data.remote.ApiService
import com.example.inventariostock.data.remote.RefreshRequest
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@AndroidEntryPoint
class MenuActivity : ComponentActivity() {

    @Inject
    lateinit var api: ApiService

    @Inject
    lateinit var tokenStore: TokenStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sessionManager = SessionManager(this)

        setContent {
            MenuScreen(
                usuario = tokenStore.usuario().orEmpty(),
                rol = tokenStore.rol().orEmpty().lowercase(),
                // RF-17: el vendedor no ve Dashboard ni Historial
                esAdmin = tokenStore.esAdministrador(),
                onInventario = {
                    startActivity(Intent(this, InventarioActivity::class.java))
                },
                onVentas = {
                    startActivity(Intent(this, VentasActivity::class.java))
                },
                onDashboard = {
                    startActivity(Intent(this, DashboardActivity::class.java))
                },
                onHistorial = {
                    startActivity(Intent(this, HistorialActivity::class.java))
                },
                onQr = {
                    startActivity(Intent(this, ScannerActivity::class.java))
                },
                onLogout = {
                    lifecycleScope.launch {
                        // Revoca la sesion en el servidor (access y refresh token). Sin conexion el cierre
                        // local se hace igual: el refresh token solo vive en este telefono y se borra.
                        withTimeoutOrNull(4_000L) {
                            try {
                                api.logout(RefreshRequest(tokenStore.refreshToken()))
                            } catch (e: Exception) {
                                null
                            }
                        }

                        sessionManager.cerrarSesion()

                        val intent = Intent(
                            this@MenuActivity,
                            MainActivity::class.java
                        )
                        intent.flags =
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TASK

                        startActivity(intent)
                        finish()
                    }
                }
            )
        }
    }
}
