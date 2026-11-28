package com.example.inventariostock.viewmodel

import com.example.inventariostock.data.local.ProductoEntity

data class InventarioUiState(
    val productos: List<ProductoEntity> = emptyList(),
    val mensaje: String? = null,
    val cargando: Boolean = false,
    // RF-17: solo el administrador ve las acciones de administracion
    val esAdmin: Boolean = false
)
