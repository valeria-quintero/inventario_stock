package com.example.inventariostock.viewmodel

data class DashboardUiState(
    val totalProductos: Int = 0,
    val stockTotal: Int = 0,
    val valorInventario: Double = 0.0,
    val estadoInventario: String = "",
    val productoMasVendido: String = "Sin datos",
    val productosStockBajo: Int = 0
)