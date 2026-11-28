package com.example.inventariostock.data

import com.example.inventariostock.data.local.MovimientoDao
import com.example.inventariostock.data.local.MovimientoEntity
import com.example.inventariostock.data.local.ProductoDao
import com.example.inventariostock.data.local.ProductoEntity
import com.example.inventariostock.data.remote.ApiService
import com.example.inventariostock.data.remote.MovimientoSyncApi
import com.example.inventariostock.data.remote.SyncRequest
import com.example.inventariostock.domain.Fechas
import com.example.inventariostock.domain.ReglaNegocioException
import com.example.inventariostock.domain.ReglasInventario
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Capa de infraestructura de la app movil.
 *
 * - Room es la fuente de datos de la app (funciona sin conexion, RNF-05).
 * - Todas las funciones son suspend, asi ninguna consulta corre en el hilo principal.
 * - Cada cambio de stock y su movimiento se guardan en una sola transaccion (RNF-07, RN-03).
 * - Al sincronizar (RF-15): se envian al servidor los movimientos pendientes (el servidor aplica
 *   el stock) y despues se descargan los productos, que es la fuente de verdad.
 */
class ProductoRepository(
    private val productoDao: ProductoDao,
    private val movimientoDao: MovimientoDao,
    private val api: ApiService,
    private val sesion: DatosSesion,
    private val transacciones: Transacciones
) {

    companion object {
        const val TIPO_ALTA = "ALTA"
        const val TIPO_ENTRADA = "ENTRADA"
        const val TIPO_SALIDA = "SALIDA"
        const val TIPO_VENTA = "VENTA"
        const val TIPO_AJUSTE = "AJUSTE"
        const val TIPO_BAJA = "BAJA"

        private const val LOTE_SYNC = 100
        private const val LIMITE_HISTORIAL = 1000
    }

    // ---------------------------------------------------------------- consultas

    fun esAdministrador(): Boolean = sesion.esAdministrador()

    suspend fun obtenerProductos(): List<ProductoEntity> =
        productoDao.obtenerProductos()

    /**
     * CU-12: busca el producto en la copia local y, si no esta, lo consulta al servidor
     * (GET /api/productos/qr/{codigo}). Devuelve null si no existe o no hay conexion.
     */
    suspend fun buscarPorQr(codigo: String): ProductoEntity? {

        productoDao.buscarPorQr(codigo)?.let { return it }

        return try {
            val remoto = api.productoPorQr(codigo)

            ProductoEntity(
                id = 0,
                nombre = remoto.nombre,
                stock = remoto.stock,
                precio = remoto.precio,
                codigoQR = remoto.codigoQr
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    suspend fun obtenerMovimientos(): List<MovimientoEntity> =
        movimientoDao.obtenerMovimientos()

    suspend fun movimientosPendientes(): Int =
        movimientoDao.contarPendientes()

    suspend fun totalProductos(): Int =
        productoDao.totalProductos()

    suspend fun stockTotal(): Int =
        productoDao.stockTotal()

    suspend fun valorInventario(): Double =
        productoDao.valorInventario()

    /** RN-07: el mas vendido es el que acumula mas unidades en movimientos de tipo VENTA. */
    suspend fun productoMasVendido(): String {

        val ventas = movimientoDao.obtenerMovimientos()
            .filter { it.tipo == TIPO_VENTA }

        if (ventas.isEmpty()) {
            return "Sin datos"
        }

        val mejor = ventas
            .groupBy { m -> m.codigoQR.ifBlank { m.producto } }
            .maxByOrNull { entry ->
                entry.value.sumOf { it.cantidad }
            }

        return mejor?.value?.firstOrNull()?.producto ?: "Sin datos"
    }

    /** RN-04: stock bajo = 20 unidades o menos. */
    suspend fun productosConStockBajo(): Int =
        productoDao.obtenerProductos()
            .count { ReglasInventario.esStockBajo(it.stock) }

    // ---------------------------------------------------- operaciones de escritura

    /** CU-03: registra el producto (con su QR unico) y el movimiento ALTA. Solo administrador. */
    suspend fun crearProducto(nombre: String, stock: Int, precio: Double) {

        requerirAdministrador()
        ReglasInventario.validarProducto(nombre, stock, precio)

        val limpio = nombre.trim()
        val qr = ReglasInventario.codigoQrPorDefecto(limpio)

        transacciones.ejecutar {

            val existentes = productoDao.obtenerProductos()

            // RN-02: cada producto tiene un codigo QR unico
            if (existentes.any {
                    it.codigoQR.equals(qr, ignoreCase = true) ||
                            it.nombre.equals(limpio, ignoreCase = true)
                }
            ) {
                throw ReglaNegocioException("Ya existe un producto con ese nombre o código QR")
            }

            productoDao.insertarProducto(
                ProductoEntity(
                    nombre = limpio,
                    stock = stock,
                    precio = precio,
                    codigoQR = qr
                )
            )

            movimientoDao.insertarMovimiento(
                nuevoMovimiento(limpio, TIPO_ALTA, stock, qr)
            )
        }
    }

    /**
     * CU-05: edita nombre, stock y precio. Queda un movimiento AJUSTE con el stock final;
     * el codigo QR no cambia aunque cambie el nombre. Solo administrador.
     */
    suspend fun editarProducto(id: Int, nombre: String, stock: Int, precio: Double) {

        requerirAdministrador()
        ReglasInventario.validarProducto(nombre, stock, precio)

        val limpio = nombre.trim()

        transacciones.ejecutar {

            val actual = productoDao.buscarPorId(id)
                ?: throw ReglaNegocioException("El producto ya no existe")

            val repetido = productoDao.obtenerProductos()
                .any { it.id != id && it.nombre.equals(limpio, ignoreCase = true) }

            if (repetido) {
                throw ReglaNegocioException("Ya existe un producto con ese nombre")
            }

            val sinCambios = actual.nombre == limpio &&
                    actual.stock == stock &&
                    actual.precio == precio

            if (!sinCambios) {

                productoDao.actualizarProducto(
                    actual.copy(
                        nombre = limpio,
                        stock = stock,
                        precio = precio
                    )
                )

                movimientoDao.insertarMovimiento(
                    nuevoMovimiento(limpio, TIPO_AJUSTE, stock, actual.codigoQR)
                )
            }
        }
    }

    /** CU-06: elimina el producto y deja un movimiento BAJA para que el servidor tambien lo elimine. */
    suspend fun eliminarProducto(id: Int) {

        requerirAdministrador()

        transacciones.ejecutar {

            val producto = productoDao.buscarPorId(id)

            if (producto != null) {

                productoDao.eliminarProducto(id)

                movimientoDao.insertarMovimiento(
                    nuevoMovimiento(producto.nombre, TIPO_BAJA, 0, producto.codigoQR)
                )
            }
        }
    }

    /** CU-07: entrada de stock. Solo administrador. */
    suspend fun registrarEntrada(id: Int, cantidad: Int) {
        requerirAdministrador()
        moverStock(id, TIPO_ENTRADA, cantidad)
    }

    /** CU-07: salida de stock; se rechaza si deja el stock en negativo. Solo administrador. */
    suspend fun registrarSalida(id: Int, cantidad: Int) {
        requerirAdministrador()
        moverStock(id, TIPO_SALIDA, cantidad)
    }

    /** CU-08: venta (administrador o vendedor). Rechaza con "Stock insuficiente" si no alcanza (RN-01). */
    suspend fun vender(id: Int, cantidad: Int) {
        moverStock(id, TIPO_VENTA, cantidad)
    }

    private suspend fun moverStock(id: Int, tipo: String, cantidad: Int) {

        ReglasInventario.validarCantidad(cantidad)

        transacciones.ejecutar {

            // Se vuelve a leer el producto: el stock de la pantalla pudo quedar viejo
            val producto = productoDao.buscarPorId(id)
                ?: throw ReglaNegocioException("El producto ya no existe")

            val nuevoStock: Int

            if (tipo == TIPO_ENTRADA) {
                ReglasInventario.validarEntrada(producto.stock, cantidad)
                nuevoStock = producto.stock + cantidad
            } else {
                ReglasInventario.validarSalida(producto.stock, cantidad)
                nuevoStock = producto.stock - cantidad
            }

            productoDao.actualizarStock(id, nuevoStock)

            movimientoDao.insertarMovimiento(
                nuevoMovimiento(producto.nombre, tipo, cantidad, producto.codigoQR)
            )
        }
    }

    // ------------------------------------------------------------ sincronizacion

    /**
     * RF-15 / CU-13. Devuelve cuantos movimientos rechazo el servidor por reglas de negocio
     * (por ejemplo, stock insuficiente o falta de permisos).
     * Lanza excepcion si no hay conexion o la sesion expiro; en ese caso los datos locales no cambian.
     */
    // Evita que la sincronizacion manual y la automatica corran al mismo tiempo
    private val mutexSync = Mutex()

    suspend fun sincronizarProductos(conHistorial: Boolean = true): Int = mutexSync.withLock {

        val rechazados = enviarPendientes()

        descargarProductos()

        // El historial del servidor solo lo puede consultar el administrador
        if (conHistorial && sesion.esAdministrador()) {
            try {
                descargarHistorial()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // El historial es secundario: si falla, los productos ya quedaron alineados
            }
        }

        rechazados
    }

    /**
     * Sincronizacion automatica (mientras una pantalla esta visible). No hace nada si ya hay una en
     * curso y no falla por falta de red: devuelve los movimientos rechazados, o null si no se pudo.
     * Solo propaga el 401 (sesion vencida) para que la pantalla lo avise una vez.
     */
    suspend fun sincronizarEnSegundoPlano(conHistorial: Boolean): Int? {

        if (mutexSync.isLocked) return null

        return try {
            sincronizarProductos(conHistorial)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 401) throw e else null
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun enviarPendientes(): Int {

        val esAdmin = sesion.esAdministrador()

        // RF-17: el vendedor solo envia ventas. Lo demas queda pendiente hasta que
        // un administrador sincronice (asi no se pierde si cambian de usuario en el dispositivo).
        val pendientes = movimientoDao.obtenerPendientes()
            .filter { esAdmin || it.tipo == TIPO_VENTA }

        if (pendientes.isEmpty()) return 0

        val device = sesion.deviceId()

        // Movimientos sin QR no se pueden identificar en el servidor: se descartan
        val (validos, sinQr) = pendientes.partition { it.codigoQR.isNotBlank() }

        if (sinQr.isNotEmpty()) {
            movimientoDao.marcarSincronizados(sinQr.map { it.id })
        }

        var rechazados = 0

        for (lote in validos.chunked(LOTE_SYNC)) {

            val items = lote.map { m ->

                val producto = productoDao.buscarPorQr(m.codigoQR)

                MovimientoSyncApi(
                    refCliente = "$device-${m.id}",
                    codigoQr = m.codigoQR,
                    nombre = producto?.nombre ?: m.producto,
                    precio = producto?.precio,
                    tipo = m.tipo,
                    cantidad = m.cantidad,
                    fecha = Fechas.desdeTexto(m.fecha)
                )
            }

            val respuesta = api.sincronizarMovimientos(SyncRequest(items))

            val confirmados = mutableListOf<Int>()

            respuesta.resultados.forEach { r ->

                val idLocal = r.refCliente.substringAfterLast("-").toIntOrNull()

                // OK, DUPLICADO e IGNORADO ya no se reintentan; ERROR queda pendiente
                if (idLocal != null && r.estado != "ERROR") {
                    confirmados.add(idLocal)
                }

                if (r.estado == "IGNORADO") rechazados++
            }

            if (confirmados.isNotEmpty()) {
                movimientoDao.marcarSincronizados(confirmados)
            }
        }

        return rechazados
    }

    /** El servidor es la fuente de verdad del stock: agrega, actualiza y quita productos locales. */
    private suspend fun descargarProductos() {

        val remotos = api.obtenerProductos()

        val locales = productoDao.obtenerProductos()

        // Productos con cambios aun sin enviar: no se sobrescriben ni se eliminan
        val qrPendientes = movimientoDao.obtenerPendientes()
            .map { it.codigoQR }
            .toSet()

        val qrRemotos = remotos.map { it.codigoQr }.toSet()

        transacciones.ejecutar {

            remotos.forEach { remoto ->

                if (remoto.codigoQr in qrPendientes) return@forEach

                val local = locales.firstOrNull { it.codigoQR == remoto.codigoQr }

                if (local == null) {

                    productoDao.insertarProducto(
                        ProductoEntity(
                            nombre = remoto.nombre,
                            stock = remoto.stock,
                            precio = remoto.precio,
                            codigoQR = remoto.codigoQr
                        )
                    )

                } else if (
                    local.nombre != remoto.nombre ||
                    local.stock != remoto.stock ||
                    local.precio != remoto.precio
                ) {

                    productoDao.actualizarProducto(
                        local.copy(
                            nombre = remoto.nombre,
                            stock = remoto.stock,
                            precio = remoto.precio
                        )
                    )
                }
            }

            // Productos eliminados en el servidor (por ejemplo desde la web)
            locales
                .filter { it.codigoQR !in qrRemotos && it.codigoQR !in qrPendientes }
                .forEach { productoDao.eliminarPorQr(it.codigoQR) }
        }
    }

    /**
     * Historial completo del servidor (incluye lo hecho desde la web). Lo ya sincronizado se
     * reemplaza por la copia central; los movimientos pendientes se conservan.
     */
    private suspend fun descargarHistorial() {

        val remotos = api.obtenerMovimientos(LIMITE_HISTORIAL)

        // El servidor los entrega del mas reciente al mas antiguo: se guardan al reves
        // para que el id local siga el orden cronologico.
        val nuevos = remotos.reversed().map { m ->
            MovimientoEntity(
                producto = m.producto.orEmpty(),
                tipo = m.tipo,
                cantidad = m.cantidad,
                fecha = Fechas.aTexto(Fechas.desdeServidor(m.fecha)),
                codigoQR = m.codigoQr.orEmpty(),
                sincronizado = true
            )
        }

        transacciones.ejecutar {
            movimientoDao.borrarSincronizados()
            movimientoDao.insertarMovimientos(nuevos)
        }
    }

    // ------------------------------------------------------------------ ayudas

    private fun requerirAdministrador() {
        if (!sesion.esAdministrador()) {
            throw ReglaNegocioException("Requiere rol ADMINISTRADOR")
        }
    }

    private fun nuevoMovimiento(
        producto: String,
        tipo: String,
        cantidad: Int,
        codigoQr: String
    ): MovimientoEntity =
        MovimientoEntity(
            producto = producto,
            tipo = tipo,
            cantidad = cantidad,
            fecha = Fechas.ahora(),
            codigoQR = codigoQr,
            sincronizado = false
        )
}
