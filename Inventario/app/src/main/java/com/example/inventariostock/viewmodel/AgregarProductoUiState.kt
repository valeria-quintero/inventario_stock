package com.example.inventariostock.viewmodel

data class AgregarProductoUiState(
    val guardando: Boolean = false,
    val error: String? = null,
    val guardado: Boolean = false
)
