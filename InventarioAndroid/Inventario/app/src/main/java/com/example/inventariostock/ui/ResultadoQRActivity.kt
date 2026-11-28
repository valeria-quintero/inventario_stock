package com.example.inventariostock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.inventariostock.viewmodel.QrViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class ResultadoQRActivity : ComponentActivity() {

    private val viewModel: QrViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val codigo = intent.getStringExtra("codigo").orEmpty()

        setContent {
            val state by viewModel.uiState.collectAsState()

            LaunchedEffect(codigo) {
                viewModel.buscar(codigo)
            }

            ResultadoQrScreen(
                codigo = codigo,
                cargando = state.cargando,
                producto = state.producto,
                onRegresar = ::finish
            )
        }
    }
}
