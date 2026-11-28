package com.example.inventariostock.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

/**
 * Todas las funciones son suspend: Room las ejecuta fuera del hilo principal
 * y participan correctamente en una transaccion (withTransaction).
 */
@Dao
interface ProductoDao {

    @Insert
    suspend fun insertarProducto(producto: ProductoEntity)

    @Update
    suspend fun actualizarProducto(producto: ProductoEntity)

    @Query("SELECT * FROM productos ORDER BY nombre COLLATE NOCASE ASC")
    suspend fun obtenerProductos(): List<ProductoEntity>

    @Query("SELECT * FROM productos WHERE codigoQR = :codigo LIMIT 1")
    suspend fun buscarPorQr(codigo: String): ProductoEntity?

    @Query("SELECT * FROM productos WHERE id = :id LIMIT 1")
    suspend fun buscarPorId(id: Int): ProductoEntity?

    @Query("SELECT COUNT(*) FROM productos")
    suspend fun totalProductos(): Int

    @Query("SELECT IFNULL(SUM(stock), 0) FROM productos")
    suspend fun stockTotal(): Int

    @Query("SELECT IFNULL(SUM(stock * precio), 0) FROM productos")
    suspend fun valorInventario(): Double

    @Query("DELETE FROM productos WHERE id = :id")
    suspend fun eliminarProducto(id: Int)

    @Query("DELETE FROM productos WHERE codigoQR = :codigo")
    suspend fun eliminarPorQr(codigo: String)

    @Query("UPDATE productos SET stock = :nuevoStock WHERE id = :id")
    suspend fun actualizarStock(id: Int, nuevoStock: Int)
}
