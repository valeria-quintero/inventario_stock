package com.example.inventariostock.data

/**
 * RNF-07: un movimiento y su ajuste de stock se guardan juntos o no se guardan.
 * Es una interfaz para poder sustituirla en las pruebas unitarias.
 */
interface Transacciones {
    suspend fun <T> ejecutar(bloque: suspend () -> T): T
}
