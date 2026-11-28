package com.example.inventariostock.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.inventariostock.viewmodel.InventarioViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class InventarioActivity : ComponentActivity() {

    private val viewModel: InventarioViewModel by viewModels()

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

            InventarioScreen(
                state = state,
                onNuevoProducto = {
                    startActivity(
                        Intent(
                            this,
                            AgregarProductoActivity::class.java
                        )
                    )
                },
                onSincronizar = viewModel::sincronizarProductos,
                onEliminar = viewModel::eliminarProducto,
                onEditar = viewModel::editarProducto,
                onEntrada = viewModel::registrarEntrada,
                onSalida = viewModel::registrarSalida,
                onLimpiarMensaje = viewModel::limpiarMensaje,
                onRegresar = ::finish
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.cargarProductos()
    }
}
