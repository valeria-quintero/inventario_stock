package com.example.inventariostock.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.example.inventariostock.data.SessionManager
import com.example.inventariostock.data.TokenStore
import com.example.inventariostock.data.remote.ApiService
import com.example.inventariostock.data.remote.LoginRequest
import com.example.inventariostock.data.remote.normalizarServidor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import retrofit2.HttpException
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var api: ApiService

    @Inject
    lateinit var tokenStore: TokenStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sessionManager = SessionManager(this)

        // CU-01 flujo alterno: si ya hay una sesion guardada se omite el login
        lifecycleScope.launch {
            if (sessionManager.estaLogueado()) {
                startActivity(
                    Intent(
                        this@MainActivity,
                        MenuActivity::class.java
                    )
                )
                finish()
            }
        }

        setContent {
            LoginScreen(
                servidorInicial = tokenStore.servidor(),
                onLogin = { usuario, password, servidor, mostrarMensaje ->

                    val direccion = normalizarServidor(servidor)

                    if (direccion == null) {
                        mostrarMensaje("La dirección del servidor no es válida (usa https://…)")
                    } else {
                        lifecycleScope.launch {
                            try {
                                tokenStore.guardarServidor(direccion)

                                // CU-01: las credenciales se validan en el servicio de autenticacion
                                val respuesta = api.login(
                                    LoginRequest(usuario.trim(), password)
                                )

                                tokenStore.guardar(
                                    respuesta.token,
                                    respuesta.usuario,
                                    respuesta.rol,
                                    respuesta.expiraEnSegundos,
                                    respuesta.refreshToken
                                )

                                sessionManager.guardarSesion()
                                mostrarMensaje("Bienvenido")

                                startActivity(
                                    Intent(
                                        this@MainActivity,
                                        MenuActivity::class.java
                                    )
                                )
                                finish()

                            } catch (e: HttpException) {
                                if (e.code() == 401) {
                                    mostrarMensaje("Usuario o contraseña incorrectos")
                                } else {
                                    mostrarMensaje("Error del servidor (${e.code()})")
                                }
                            } catch (e: Exception) {
                                mostrarMensaje("No se pudo conectar con el servidor")
                            }
                        }
                    }
                }
            )
        }
    }
}
