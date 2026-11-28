package com.example.inventariostock.model

data class Producto(
    val id: Int,
    val nombre: String,
    val stock: Int,
    val precio: Double,
    val codigoQR: String
)