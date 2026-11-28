package com.example.inventariostock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.inventariostock.viewmodel.VentasViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class VentasActivity : ComponentActivity() {

    private val viewModel: VentasViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val state by viewModel.uiState.collectAsState()

            ActualizacionAutomatica(intervaloMs = 8_000L) {
                viewModel.actualizarAutomatico()
            }

            LaunchedEffect(Unit) {
                viewModel.cargarProductos()
            }

            VentasScreen(
                state = state,
                onVender = viewModel::venderProducto,
                onLimpiarMensaje = viewModel::limpiarMensaje,
                onRegresar = ::finish
            )
        }
    }
}
