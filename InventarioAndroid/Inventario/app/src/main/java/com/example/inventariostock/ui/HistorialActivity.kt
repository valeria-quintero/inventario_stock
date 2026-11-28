package com.example.inventariostock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.inventariostock.viewmodel.HistorialViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class HistorialActivity : ComponentActivity() {

    private val viewModel: HistorialViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val state by viewModel.uiState.collectAsState()

            ActualizacionAutomatica(intervaloMs = 15_000L) {
                viewModel.actualizarAutomatico()
            }

            LaunchedEffect(Unit) {
                viewModel.cargarMovimientos()
            }

            HistorialScreen(
                state = state,
                onRegresar = ::finish
            )
        }
    }
}
