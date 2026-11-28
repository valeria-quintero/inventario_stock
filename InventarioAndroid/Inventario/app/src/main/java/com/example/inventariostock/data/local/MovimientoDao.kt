package com.example.inventariostock.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface MovimientoDao {

    @Insert
    suspend fun insertarMovimiento(movimiento: MovimientoEntity)

    @Insert
    suspend fun insertarMovimientos(movimientos: List<MovimientoEntity>)

    /** Movimientos que todavia no se han enviado al servidor, del mas antiguo al mas nuevo. */
    @Query("SELECT * FROM movimientos WHERE sincronizado = 0 ORDER BY id ASC")
    suspend fun obtenerPendientes(): List<MovimientoEntity>

    @Query("UPDATE movimientos SET sincronizado = 1 WHERE id IN (:ids)")
    suspend fun marcarSincronizados(ids: List<Int>)

    /** Se usa al bajar el historial del servidor: lo ya sincronizado se reemplaza por la copia central. */
    @Query("DELETE FROM movimientos WHERE sincronizado = 1")
    suspend fun borrarSincronizados()

    /** Primero los pendientes (los mas nuevos) y despues lo ya sincronizado, del mas reciente al mas antiguo. */
    @Query("SELECT * FROM movimientos ORDER BY sincronizado ASC, id DESC")
    suspend fun obtenerMovimientos(): List<MovimientoEntity>

    @Query("SELECT COUNT(*) FROM movimientos WHERE sincronizado = 0")
    suspend fun contarPendientes(): Int
}
