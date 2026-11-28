package com.example.inventariostock.viewmodel

import com.example.inventariostock.data.local.ProductoEntity

data class QrUiState(
    val cargando: Boolean = true,
    val producto: ProductoEntity? = null
)
