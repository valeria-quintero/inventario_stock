package com.example.inventariostock.viewmodel

import com.example.inventariostock.data.local.ProductoEntity

data class VentasUiState(
    val productos: List<ProductoEntity> = emptyList(),
    val mensaje: String? = null
)