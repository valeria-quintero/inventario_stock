package com.example.inventariostock.model

data class Movimiento(
    val id: Int,
    val producto: String,
    val tipo: String,
    val cantidad: Int,
    val fecha: String
)