package com.example.inventariostock.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "movimientos")
data class MovimientoEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,

    val producto: String,
    val tipo: String,
    val cantidad: Int,
    val fecha: String,

    // Codigo QR del producto afectado (clave para sincronizar con el servidor)
    @ColumnInfo(defaultValue = "''")
    val codigoQR: String = "",

    // false = pendiente de enviar al servidor
    @ColumnInfo(defaultValue = "0")
    val sincronizado: Boolean = false
)
