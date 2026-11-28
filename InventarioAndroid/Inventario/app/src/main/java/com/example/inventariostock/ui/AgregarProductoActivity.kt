package com.example.inventariostock.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.inventariostock.viewmodel.AgregarProductoViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AgregarProductoActivity : ComponentActivity() {

    private val viewModel: AgregarProductoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val state by viewModel.uiState.collectAsState()

            // CU-03 paso 6: solo se regresa al inventario cuando el producto se guardo
            LaunchedEffect(state.guardado) {
                if (state.guardado) finish()
            }

            AgregarProductoScreen(
                guardando = state.guardando,
                errorExterno = state.error,
                onGuardar = { nombre, stock, precio ->
                    viewModel.guardarProducto(nombre, stock, precio)
                },
                onCancelar = ::finish
            )
        }
    }
}
