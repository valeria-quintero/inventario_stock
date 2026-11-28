package com.example.inventariostock.viewmodel

import com.example.inventariostock.data.local.MovimientoEntity

data class HistorialUiState(
    val movimientos: List<MovimientoEntity> = emptyList()
)