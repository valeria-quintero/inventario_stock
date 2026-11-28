package com.example.inventariostock.data

import androidx.room.withTransaction
import com.example.inventariostock.data.local.AppDatabase

class TransaccionesRoom(
    private val db: AppDatabase
) : Transacciones {

    override suspend fun <T> ejecutar(bloque: suspend () -> T): T =
        db.withTransaction { bloque() }
}
