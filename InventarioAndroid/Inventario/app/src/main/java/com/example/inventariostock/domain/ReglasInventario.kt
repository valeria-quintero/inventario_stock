package com.example.inventariostock.domain

/** Error de una regla de negocio: el mensaje se puede mostrar tal cual al usuario. */
class ReglaNegocioException(mensaje: String) : Exception(mensaje)

/**
 * Reglas del dominio (RN-01 a RN-07). No dependen de Android ni de la interfaz,
 * asi se prueban con pruebas unitarias normales.
 */
object ReglasInventario {

    /** RN-04: stock bajo cuando es de 20 unidades o menos. */
    const val UMBRAL_STOCK_BAJO = 20

    /**
     * El servidor guarda el QR en 100 caracteres y el QR por defecto es "PRODUCTO_" + nombre,
     * por eso el nombre se limita a 90 caracteres.
     */
    const val LIMITE_NOMBRE = 90

    /** RN-02 / proceso 8.3: el QR se genera a partir del nombre (igual que el servidor). */
    fun codigoQrPorDefecto(nombre: String): String =
        "PRODUCTO_${nombre.trim().uppercase()}"

    fun esStockBajo(stock: Int): Boolean = stock <= UMBRAL_STOCK_BAJO

    /** RN-05: mas de 1,000 saludable; de 201 a 1,000 medio; 200 o menos bajo. */
    fun estadoInventario(stockTotal: Int): String = when {
        stockTotal > 1000 -> "Inventario saludable"
        stockTotal > 200 -> "Inventario medio"
        else -> "Inventario bajo"
    }

    fun validarProducto(nombre: String, stock: Int, precio: Double) {
        if (nombre.isBlank()) {
            throw ReglaNegocioException("El nombre es obligatorio")
        }
        if (nombre.trim().length > LIMITE_NOMBRE) {
            throw ReglaNegocioException("El nombre no puede pasar de $LIMITE_NOMBRE caracteres")
        }
        if (stock < 0) {
            throw ReglaNegocioException("El stock no puede ser negativo")
        }
        if (precio.isNaN() || precio.isInfinite() || precio < 0) {
            throw ReglaNegocioException("El precio no puede ser negativo")
        }
    }

    fun validarCantidad(cantidad: Int) {
        if (cantidad <= 0) {
            throw ReglaNegocioException("La cantidad debe ser mayor a cero")
        }
    }

    /** RN-01: no se puede sacar o vender mas de lo que hay. */
    fun validarSalida(stockActual: Int, cantidad: Int) {
        validarCantidad(cantidad)
        if (cantidad > stockActual) {
            throw ReglaNegocioException("Stock insuficiente")
        }
    }

    fun validarEntrada(stockActual: Int, cantidad: Int) {
        validarCantidad(cantidad)
        if (stockActual.toLong() + cantidad > Int.MAX_VALUE) {
            throw ReglaNegocioException("El stock resultante es demasiado grande")
        }
    }
}
