package com.example.inventariostock.data

import com.example.inventariostock.data.local.MovimientoDao
import com.example.inventariostock.data.local.MovimientoEntity
import com.example.inventariostock.data.local.ProductoDao
import com.example.inventariostock.data.local.ProductoEntity
import com.example.inventariostock.data.remote.ApiService
import com.example.inventariostock.data.remote.LoginRequest
import com.example.inventariostock.data.remote.LoginResponse
import com.example.inventariostock.data.remote.MovimientoApi
import com.example.inventariostock.data.remote.ProductoApi
import com.example.inventariostock.data.remote.SyncRequest
import com.example.inventariostock.data.remote.SyncResponse
import com.example.inventariostock.data.remote.SyncResultadoApi
import com.example.inventariostock.domain.ReglaNegocioException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

// ------------------------------------------------------------------ dobles de prueba

class FakeProductoDao : ProductoDao {
    val filas = mutableListOf<ProductoEntity>()
    private var siguiente = 1

    override suspend fun insertarProducto(producto: ProductoEntity) {
        filas.add(producto.copy(id = siguiente++))
    }

    override suspend fun actualizarProducto(producto: ProductoEntity) {
        val i = filas.indexOfFirst { it.id == producto.id }
        if (i >= 0) filas[i] = producto
    }

    override suspend fun obtenerProductos() = filas.sortedBy { it.nombre.lowercase() }
    override suspend fun buscarPorQr(codigo: String) = filas.firstOrNull { it.codigoQR == codigo }
    override suspend fun buscarPorId(id: Int) = filas.firstOrNull { it.id == id }
    override suspend fun totalProductos() = filas.size
    override suspend fun stockTotal() = filas.sumOf { it.stock }
    override suspend fun valorInventario() = filas.sumOf { it.stock * it.precio }
    override suspend fun eliminarProducto(id: Int) { filas.removeAll { it.id == id } }
    override suspend fun eliminarPorQr(codigo: String) { filas.removeAll { it.codigoQR == codigo } }

    override suspend fun actualizarStock(id: Int, nuevoStock: Int) {
        val i = filas.indexOfFirst { it.id == id }
        if (i >= 0) filas[i] = filas[i].copy(stock = nuevoStock)
    }
}

class FakeMovimientoDao : MovimientoDao {
    val filas = mutableListOf<MovimientoEntity>()
    private var siguiente = 1

    override suspend fun insertarMovimiento(movimiento: MovimientoEntity) {
        filas.add(movimiento.copy(id = siguiente++))
    }

    override suspend fun insertarMovimientos(movimientos: List<MovimientoEntity>) {
        movimientos.forEach { insertarMovimiento(it) }
    }

    override suspend fun obtenerPendientes() = filas.filter { !it.sincronizado }.sortedBy { it.id }

    override suspend fun marcarSincronizados(ids: List<Int>) {
        filas.replaceAll { if (it.id in ids) it.copy(sincronizado = true) else it }
    }

    override suspend fun borrarSincronizados() { filas.removeAll { it.sincronizado } }

    override suspend fun obtenerMovimientos() =
        filas.sortedWith(compareBy<MovimientoEntity> { it.sincronizado }.thenByDescending { it.id })

    override suspend fun contarPendientes() = filas.count { !it.sincronizado }
}

class FakeSesion(var admin: Boolean = true) : DatosSesion {
    override fun deviceId() = "dev12345"
    override fun esAdministrador() = admin
}

/** Simula la transaccion: si el bloque falla, restaura lo que habia en las "tablas". */
class TransaccionSimulada(
    private val productos: FakeProductoDao,
    private val movimientos: FakeMovimientoDao
) : Transacciones {
    override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
        val p = productos.filas.toList()
        val m = movimientos.filas.toList()
        try {
            return bloque()
        } catch (e: Throwable) {
            productos.filas.clear(); productos.filas.addAll(p)
            movimientos.filas.clear(); movimientos.filas.addAll(m)
            throw e
        }
    }
}

class FakeApi : ApiService {
    var productos = mutableListOf<ProductoApi>()
    var historial = mutableListOf<MovimientoApi>()
    var sinConexion = false
    var estadoSync = "OK"
    val enviados = mutableListOf<SyncRequest>()
    var llamadasHistorial = 0

    private fun revisar() { if (sinConexion) throw java.io.IOException("sin red") }

    override suspend fun login(request: LoginRequest): LoginResponse = throw UnsupportedOperationException()

    override suspend fun logout(request: com.example.inventariostock.data.remote.RefreshRequest): retrofit2.Response<Unit> =
        throw UnsupportedOperationException()

    override suspend fun obtenerProductos(): List<ProductoApi> { revisar(); return productos }

    override suspend fun productoPorQr(codigo: String): ProductoApi {
        revisar()
        return productos.firstOrNull { it.codigoQr == codigo } ?: throw java.io.IOException("404")
    }

    override suspend fun obtenerMovimientos(limite: Int): List<MovimientoApi> {
        revisar(); llamadasHistorial++; return historial
    }

    override suspend fun sincronizarMovimientos(request: SyncRequest): SyncResponse {
        revisar()
        enviados.add(request)
        return SyncResponse(request.movimientos.map { SyncResultadoApi(it.refCliente, estadoSync, null) })
    }
}

// ------------------------------------------------------------------------- pruebas

class ProductoRepositoryTest {

    private lateinit var productos: FakeProductoDao
    private lateinit var movimientos: FakeMovimientoDao
    private lateinit var api: FakeApi
    private lateinit var sesion: FakeSesion
    private lateinit var repo: ProductoRepository

    @Before
    fun preparar() {
        productos = FakeProductoDao()
        movimientos = FakeMovimientoDao()
        api = FakeApi()
        sesion = FakeSesion(admin = true)
        repo = ProductoRepository(productos, movimientos, api, sesion, TransaccionSimulada(productos, movimientos))
    }

    private fun rechaza(mensaje: String, accion: suspend () -> Unit) {
        try {
            runBlocking { accion() }
            fail("Debio lanzar ReglaNegocioException: $mensaje")
        } catch (e: ReglaNegocioException) {
            assertEquals(mensaje, e.message)
        }
    }

    // CU-03 / RN-02 / RN-03
    @Test
    fun `crear producto genera QR y registra movimiento ALTA`() = runBlocking {
        repo.crearProducto("  Pila AA ", 30, 12.5)

        val p = productos.filas.single()
        assertEquals("Pila AA", p.nombre)
        assertEquals("PRODUCTO_PILA AA", p.codigoQR)
        val m = movimientos.filas.single()
        assertEquals("ALTA", m.tipo)
        assertEquals(30, m.cantidad)
        assertEquals("PRODUCTO_PILA AA", m.codigoQR)
        assertFalse(m.sincronizado)
    }

    @Test
    fun `no se permite un QR o nombre repetido y no queda nada guardado`() {
        runBlocking { repo.crearProducto("Pila", 1, 1.0) }
        rechaza("Ya existe un producto con ese nombre o código QR") { repo.crearProducto("PILA", 5, 2.0) }
        assertEquals(1, productos.filas.size)
        assertEquals(1, movimientos.filas.size)
    }

    // CU-07 / RNF-07
    @Test
    fun `entrada y salida ajustan el stock y dejan movimiento`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        val id = productos.filas.single().id

        repo.registrarEntrada(id, 5)
        repo.registrarSalida(id, 3)

        assertEquals(12, productos.filas.single().stock)
        assertEquals(listOf("ALTA", "ENTRADA", "SALIDA"), movimientos.filas.map { it.tipo })
    }

    @Test
    fun `una salida que deja stock negativo se rechaza sin cambiar nada`() {
        runBlocking { repo.crearProducto("Pila", 2, 1.0) }
        val id = productos.filas.single().id
        rechaza("Stock insuficiente") { repo.registrarSalida(id, 3) }
        assertEquals(2, productos.filas.single().stock)
        assertEquals(1, movimientos.filas.size)
    }

    // CU-08 / RF-09 / RN-01
    @Test
    fun `venta descuenta stock y registra VENTA`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        val id = productos.filas.single().id

        repo.vender(id, 4)

        assertEquals(6, productos.filas.single().stock)
        assertEquals("VENTA", movimientos.filas.last().tipo)
    }

    @Test
    fun `venta mayor al stock dice Stock insuficiente y no modifica nada`() {
        runBlocking { repo.crearProducto("Pila", 3, 1.0) }
        val id = productos.filas.single().id
        rechaza("Stock insuficiente") { repo.vender(id, 4) }
        assertEquals(3, productos.filas.single().stock)
        assertEquals(1, movimientos.filas.size)
    }

    @Test
    fun `la venta usa el stock actual de la base y no el de la pantalla`() {
        runBlocking { repo.crearProducto("Pila", 5, 1.0) }
        val id = productos.filas.single().id
        runBlocking { repo.vender(id, 5) }
        rechaza("Stock insuficiente") { repo.vender(id, 1) }
    }

    // CU-05
    @Test
    fun `editar conserva el QR y registra AJUSTE con el stock final`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        val original = productos.filas.single()

        repo.editarProducto(original.id, "Pila Alcalina", 8, 2.0)

        val editado = productos.filas.single()
        assertEquals("Pila Alcalina", editado.nombre)
        assertEquals(original.codigoQR, editado.codigoQR)
        val ajuste = movimientos.filas.last()
        assertEquals("AJUSTE", ajuste.tipo)
        assertEquals(8, ajuste.cantidad)
        assertEquals(original.codigoQR, ajuste.codigoQR)
    }

    @Test
    fun `editar sin cambios no genera movimiento`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        val p = productos.filas.single()
        repo.editarProducto(p.id, "Pila", 10, 1.0)
        assertEquals(1, movimientos.filas.size)
    }

    // CU-06
    @Test
    fun `eliminar deja movimiento BAJA con el QR`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        repo.eliminarProducto(productos.filas.single().id)

        assertTrue(productos.filas.isEmpty())
        val baja = movimientos.filas.last()
        assertEquals("BAJA", baja.tipo)
        assertEquals("PRODUCTO_PILA", baja.codigoQR)
    }

    // RF-17
    @Test
    fun `el vendedor no puede administrar productos pero si vender`() {
        runBlocking { repo.crearProducto("Pila", 10, 1.0) }
        val id = productos.filas.single().id
        sesion.admin = false

        rechaza("Requiere rol ADMINISTRADOR") { repo.crearProducto("Otro", 1, 1.0) }
        rechaza("Requiere rol ADMINISTRADOR") { repo.editarProducto(id, "X", 1, 1.0) }
        rechaza("Requiere rol ADMINISTRADOR") { repo.eliminarProducto(id) }
        rechaza("Requiere rol ADMINISTRADOR") { repo.registrarEntrada(id, 1) }
        rechaza("Requiere rol ADMINISTRADOR") { repo.registrarSalida(id, 1) }

        runBlocking { repo.vender(id, 2) }
        assertEquals(8, productos.filas.single().stock)
    }

    // RF-15 / CU-13
    @Test
    fun `sincronizar envia pendientes una vez y los marca sincronizados`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.5)
        repo.vender(productos.filas.single().id, 2)

        val rechazados = repo.sincronizarProductos()

        assertEquals(0, rechazados)
        val lote = api.enviados.single().movimientos
        assertEquals(listOf("ALTA", "VENTA"), lote.map { it.tipo })
        assertEquals("dev12345-1", lote[0].refCliente)
        assertEquals("Pila", lote[0].nombre)
        assertEquals(1.5, lote[0].precio!!, 0.0)
        assertEquals(0, repo.movimientosPendientes())
    }

    // Sincronizacion automatica: cada pocos segundos mientras una pantalla esta visible
    @Test
    fun `en segundo plano sin conexion no falla y conserva lo local y lo pendiente`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        api.sinConexion = true

        assertNull(repo.sincronizarEnSegundoPlano(conHistorial = false))

        assertEquals(1, productos.filas.size)
        assertEquals(1, repo.movimientosPendientes())
    }

    @Test
    fun `en segundo plano envia pendientes, adopta el servidor y omite el historial si se pide`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        api.productos = mutableListOf(ProductoApi(1, "Pila", 10, 1.0, "PRODUCTO_PILA"))

        assertEquals(0, repo.sincronizarEnSegundoPlano(conHistorial = false))

        assertEquals(0, repo.movimientosPendientes())
        assertEquals(0, api.llamadasHistorial)

        assertEquals(0, repo.sincronizarEnSegundoPlano(conHistorial = true))
        assertEquals(1, api.llamadasHistorial)
    }

    @Test
    fun `sin conexion los datos locales y los pendientes se conservan`() {
        runBlocking { repo.crearProducto("Pila", 10, 1.0) }
        api.sinConexion = true

        try {
            runBlocking { repo.sincronizarProductos() }
            fail("Debio fallar sin conexion")
        } catch (e: java.io.IOException) {
            // esperado: el ViewModel muestra "Sin conexión. Mostrando datos locales."
        }

        assertEquals(1, productos.filas.size)
        assertEquals(1, runBlocking { repo.movimientosPendientes() })
    }

    @Test
    fun `un movimiento con ERROR se reintenta y uno IGNORADO se cuenta como rechazado`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)

        api.estadoSync = "ERROR"
        repo.sincronizarProductos()
        assertEquals(1, repo.movimientosPendientes())

        api.estadoSync = "IGNORADO"
        assertEquals(1, repo.sincronizarProductos())
        assertEquals(0, repo.movimientosPendientes())
    }

    @Test
    fun `tras sincronizar la app adopta el stock del servidor y quita lo eliminado alla`() = runBlocking {
        productos.insertarProducto(ProductoEntity(nombre = "Viejo", stock = 5, precio = 1.0, codigoQR = "PRODUCTO_VIEJO"))
        productos.insertarProducto(ProductoEntity(nombre = "Pila", stock = 99, precio = 1.0, codigoQR = "PRODUCTO_PILA"))
        api.productos = mutableListOf(
            ProductoApi(1, "Pila", 7, 2.0, "PRODUCTO_PILA"),
            ProductoApi(2, "Nuevo", 3, 9.0, "PRODUCTO_NUEVO")
        )

        repo.sincronizarProductos()

        val porQr = productos.filas.associateBy { it.codigoQR }
        assertEquals(7, porQr.getValue("PRODUCTO_PILA").stock)
        assertEquals(2.0, porQr.getValue("PRODUCTO_PILA").precio, 0.0)
        assertNotNull(porQr["PRODUCTO_NUEVO"])
        assertNull(porQr["PRODUCTO_VIEJO"])
    }

    @Test
    fun `un producto con cambios pendientes no se sobrescribe si el envio fallo`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        api.estadoSync = "ERROR"
        api.productos = mutableListOf(ProductoApi(1, "Pila", 500, 1.0, "PRODUCTO_PILA"))

        repo.sincronizarProductos()

        assertEquals(10, productos.filas.single().stock)
    }

    @Test
    fun `el vendedor solo envia ventas y deja lo demas pendiente`() = runBlocking {
        repo.crearProducto("Pila", 10, 1.0)
        repo.vender(productos.filas.single().id, 1)
        sesion.admin = false

        repo.sincronizarProductos()

        assertEquals(listOf("VENTA"), api.enviados.single().movimientos.map { it.tipo })
        assertEquals(listOf("ALTA"), repo.obtenerMovimientos().filter { !it.sincronizado }.map { it.tipo })
        assertEquals(0, api.llamadasHistorial)
    }

    @Test
    fun `el administrador baja el historial del servidor y conserva los pendientes arriba`() = runBlocking {
        api.historial = mutableListOf(
            MovimientoApi(2, "Pila", "PRODUCTO_PILA", "VENTA", 2, "2026-11-04T18:00:00Z", "vendedor"),
            MovimientoApi(1, "Pila", "PRODUCTO_PILA", "ALTA", 10, "2026-11-04T17:00:00Z", "admin")
        )
        api.productos = mutableListOf(ProductoApi(1, "Pila", 8, 1.0, "PRODUCTO_PILA"))
        productos.insertarProducto(ProductoEntity(nombre = "Pila", stock = 8, precio = 1.0, codigoQR = "PRODUCTO_PILA"))
        movimientos.insertarMovimiento(
            MovimientoEntity(producto = "Pila", tipo = "ENTRADA", cantidad = 1, fecha = "01/01/2026 10:00",
                codigoQR = "PRODUCTO_PILA", sincronizado = true)
        )

        api.estadoSync = "ERROR"
        repo.vender(productos.filas.single().id, 1) // queda pendiente porque el envio devuelve ERROR
        repo.sincronizarProductos()

        val historial = repo.obtenerMovimientos()
        assertEquals(listOf("VENTA", "VENTA", "ALTA"), historial.map { it.tipo })
        assertFalse(historial.first().sincronizado)           // el pendiente va primero
        assertEquals("Pila", repo.productoMasVendido())
    }

    // CU-12
    @Test
    fun `buscar por QR usa la copia local y si no esta consulta al servidor`() = runBlocking {
        productos.insertarProducto(ProductoEntity(nombre = "Local", stock = 1, precio = 1.0, codigoQR = "L"))
        api.productos = mutableListOf(ProductoApi(9, "Remoto", 4, 3.0, "R"))

        assertEquals("Local", repo.buscarPorQr("L")!!.nombre)
        assertEquals("Remoto", repo.buscarPorQr("R")!!.nombre)
        assertNull(repo.buscarPorQr("NO-EXISTE"))
    }

    // RF-12 / RN-07
    @Test
    fun `dashboard cuenta stock bajo y producto mas vendido`() = runBlocking {
        repo.crearProducto("A", 100, 1.0)
        repo.crearProducto("B", 15, 2.0)
        val (a, b) = productos.filas.sortedBy { it.nombre }
        repo.vender(a.id, 2)
        repo.vender(b.id, 5)

        assertEquals(2, repo.totalProductos())
        assertEquals(108, repo.stockTotal())
        assertEquals(98 * 1.0 + 10 * 2.0, repo.valorInventario(), 0.0001)
        assertEquals(1, repo.productosConStockBajo())
        assertEquals("B", repo.productoMasVendido())
    }
}
