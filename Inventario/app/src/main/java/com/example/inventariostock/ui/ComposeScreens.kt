package com.example.inventariostock.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.inventariostock.data.local.ProductoEntity
import com.example.inventariostock.domain.ReglasInventario
import com.example.inventariostock.viewmodel.DashboardUiState
import com.example.inventariostock.viewmodel.HistorialUiState
import com.example.inventariostock.viewmodel.InventarioUiState
import com.example.inventariostock.viewmodel.VentasUiState
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private val AppColors = lightColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFF006D77),
    secondary = androidx.compose.ui.graphics.Color(0xFF8D6E63),
    tertiary = androidx.compose.ui.graphics.Color(0xFFB3261E)
)

@Composable
private fun InventarioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColors,
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScaffold(
    titulo: String,
    onRegresar: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (PaddingValues) -> Unit
) {
    InventarioTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(titulo) },
                    navigationIcon = {
                        if (onRegresar != null) {
                            TextButton(onClick = onRegresar) {
                                Text("Volver")
                            }
                        }
                    }
                )
            },
            snackbarHost = {
                SnackbarHost(snackbarHostState)
            },
            content = content
        )
    }
}

@Composable
fun LoginScreen(
    servidorInicial: String,
    onLogin: (String, String, String, (String) -> Unit) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var usuario by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var servidor by rememberSaveable { mutableStateOf(servidorInicial) }
    var verServidor by rememberSaveable { mutableStateOf(false) }
    var cargando by remember { mutableStateOf(false) }

    AppScaffold(
        titulo = "Inventario empresarial",
        snackbarHostState = snackbarHostState
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Acceso seguro",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = usuario,
                onValueChange = { usuario = it },
                label = { Text("Usuario") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Contraseña") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
            Spacer(Modifier.height(12.dp))
            if (verServidor) {
                OutlinedTextField(
                    value = servidor,
                    onValueChange = { servidor = it },
                    label = { Text("Servidor (https://mi-equipo.mi-red.ts.net)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))
            } else {
                TextButton(onClick = { verServidor = true }) {
                    Text("Configurar servidor")
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !cargando,
                onClick = {
                    if (usuario.isBlank() || password.isEmpty()) {
                        scope.launch {
                            snackbarHostState.showSnackbar("Captura usuario y contraseña")
                        }
                    } else {
                        cargando = true
                        onLogin(usuario, password, servidor) { mensaje ->
                            cargando = false
                            scope.launch {
                                snackbarHostState.showSnackbar(mensaje)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (cargando) "Entrando..." else "Iniciar sesión")
            }
        }
    }
}

@Composable
fun MenuScreen(
    usuario: String,
    rol: String,
    esAdmin: Boolean,
    onInventario: () -> Unit,
    onVentas: () -> Unit,
    onDashboard: () -> Unit,
    onHistorial: () -> Unit,
    onQr: () -> Unit,
    onLogout: () -> Unit
) {
    AppScaffold(titulo = "Panel de operación") { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "InventarioStock",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text("Sesión: $usuario ($rol)", style = MaterialTheme.typography.bodyMedium)
            }
            if (esAdmin) {
                item { MenuCard("Inventario", "Alta, edición, entradas, salidas y sincronización.", onInventario) }
            } else {
                item { MenuCard("Inventario", "Consulta de productos, códigos QR y sincronización.", onInventario) }
            }
            item { MenuCard("Ventas", "Registra ventas con validación de stock.", onVentas) }
            if (esAdmin) {
                item { MenuCard("Dashboard", "Indicadores de inventario, valor y productos críticos.", onDashboard) }
                item { MenuCard("Historial", "Auditoría de movimientos.", onHistorial) }
            }
            item { MenuCard("Escanear QR", "Consulta productos con cámara.", onQr) }
            item {
                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar sesión")
                }
            }
        }
    }
}

@Composable
private fun MenuCard(
    titulo: String,
    detalle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(detalle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun InventarioScreen(
    state: InventarioUiState,
    onNuevoProducto: () -> Unit,
    onSincronizar: () -> Unit,
    onEliminar: (Int) -> Unit,
    onEditar: (Int, String, Int, Double) -> Unit,
    onEntrada: (Int, Int) -> Unit,
    onSalida: (Int, Int) -> Unit,
    onLimpiarMensaje: () -> Unit,
    onRegresar: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.mensaje) {
        state.mensaje?.let {
            snackbarHostState.showSnackbar(it)
            onLimpiarMensaje()
        }
    }

    AppScaffold(
        titulo = "Inventario",
        onRegresar = onRegresar,
        snackbarHostState = snackbarHostState
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.esAdmin) {
                    Button(onClick = onNuevoProducto, modifier = Modifier.weight(1f)) {
                        Text("Nuevo")
                    }
                }
                OutlinedButton(onClick = onSincronizar, modifier = Modifier.weight(1f)) {
                    Text("Sincronizar")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (state.cargando) {
                CircularProgressIndicator()
            }
            if (state.productos.isEmpty() && !state.cargando) {
                Text("Aún no hay productos. Usa Sincronizar para traerlos del servidor.")
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.productos, key = { it.id }) { producto ->
                    ProductoCard(
                        producto = producto,
                        esAdmin = state.esAdmin,
                        onEliminar = { onEliminar(producto.id) },
                        onEditar = onEditar,
                        onEntrada = onEntrada,
                        onSalida = onSalida
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductoCard(
    producto: ProductoEntity,
    esAdmin: Boolean,
    onEliminar: () -> Unit,
    onEditar: (Int, String, Int, Double) -> Unit,
    onEntrada: (Int, Int) -> Unit,
    onSalida: (Int, Int) -> Unit
) {
    var editando by rememberSaveable { mutableStateOf(false) }
    var mostrandoQr by rememberSaveable { mutableStateOf(false) }
    var confirmandoEliminar by rememberSaveable { mutableStateOf(false) }
    // null = sin dialogo; "ENTRADA" o "SALIDA" = pidiendo la cantidad
    var movimiento by rememberSaveable { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(producto.nombre, style = MaterialTheme.typography.titleLarge)
            Text("Stock: ${producto.stock}")
            if (ReglasInventario.esStockBajo(producto.stock)) {
                Text("Stock bajo", color = MaterialTheme.colorScheme.tertiary)
            }
            Text("Precio: ${currency(producto.precio)}")
            Text("QR: ${producto.codigoQR}")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (esAdmin) {
                    Button(onClick = { editando = true }) {
                        Text("Editar")
                    }
                }
                OutlinedButton(onClick = { mostrandoQr = true }) {
                    Text("Ver QR")
                }
            }
            if (esAdmin) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { movimiento = "SALIDA" }) {
                        Text("Salida")
                    }
                    OutlinedButton(onClick = { movimiento = "ENTRADA" }) {
                        Text("Entrada")
                    }
                    TextButton(onClick = { confirmandoEliminar = true }) {
                        Text("Eliminar")
                    }
                }
            }
        }
    }

    if (mostrandoQr) {
        QrProductoDialog(
            producto = producto,
            onDismiss = { mostrandoQr = false }
        )
    }

    if (esAdmin && editando) {
        EditarProductoDialog(
            producto = producto,
            onDismiss = { editando = false },
            onGuardar = { nombre, stock, precio ->
                onEditar(producto.id, nombre, stock, precio)
                editando = false
            }
        )
    }

    val tipoMovimiento = movimiento
    if (esAdmin && tipoMovimiento != null) {
        CantidadDialog(
            titulo = if (tipoMovimiento == "ENTRADA") "Registrar entrada" else "Registrar salida",
            producto = producto,
            onDismiss = { movimiento = null },
            onConfirmar = { cantidad ->
                if (tipoMovimiento == "ENTRADA") {
                    onEntrada(producto.id, cantidad)
                } else {
                    onSalida(producto.id, cantidad)
                }
                movimiento = null
            }
        )
    }

    if (esAdmin && confirmandoEliminar) {
        AlertDialog(
            onDismissRequest = { confirmandoEliminar = false },
            title = { Text("Eliminar producto") },
            text = { Text("¿Eliminar ${producto.nombre}? Su historial se conserva.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmandoEliminar = false
                        onEliminar()
                    }
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmandoEliminar = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CantidadDialog(
    titulo: String,
    producto: ProductoEntity,
    onDismiss: () -> Unit,
    onConfirmar: (Int) -> Unit
) {
    var cantidad by rememberSaveable { mutableStateOf("1") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${producto.nombre} · stock actual: ${producto.stock}")
                OutlinedTextField(
                    value = cantidad,
                    onValueChange = { cantidad = it },
                    label = { Text("Cantidad") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val numero = cantidad.toIntOrNull()
                    if (numero == null || numero <= 0) {
                        error = "Captura una cantidad mayor a cero"
                    } else {
                        onConfirmar(numero)
                    }
                }
            ) {
                Text("Registrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun EditarProductoDialog(
    producto: ProductoEntity,
    onDismiss: () -> Unit,
    onGuardar: (String, Int, Double) -> Unit
) {
    var nombre by rememberSaveable { mutableStateOf(producto.nombre) }
    var stock by rememberSaveable { mutableStateOf(producto.stock.toString()) }
    var precio by rememberSaveable { mutableStateOf(producto.precio.toString()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar producto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") })
                OutlinedTextField(
                    value = stock,
                    onValueChange = { stock = it },
                    label = { Text("Stock") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = precio,
                    onValueChange = { precio = it },
                    label = { Text("Precio") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val stockNumero = stock.toIntOrNull()
                    val precioNumero = precio.toDoubleOrNull()
                    if (nombre.isNotBlank() && stockNumero != null && precioNumero != null) {
                        onGuardar(nombre.trim(), stockNumero, precioNumero)
                    } else {
                        error = "Completa nombre, stock y precio con valores válidos"
                    }
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun QrProductoDialog(
    producto: ProductoEntity,
    onDismiss: () -> Unit
) {
    val qrBitmap = remember(producto.codigoQR) {
        generarQrBitmap(producto.codigoQR)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("QR del producto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(producto.nombre, style = MaterialTheme.typography.titleMedium)
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "Codigo QR de ${producto.nombre}",
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Codigo: ${producto.codigoQR}")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Cerrar")
            }
        }
    )
}

@Composable
fun AgregarProductoScreen(
    guardando: Boolean,
    errorExterno: String?,
    onGuardar: (String, Int, Double) -> Unit,
    onCancelar: () -> Unit
) {
    var nombre by rememberSaveable { mutableStateOf("") }
    var stock by rememberSaveable { mutableStateOf("") }
    var precio by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AppScaffold(titulo = "Nuevo producto", onRegresar = onCancelar) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it },
                label = { Text("Nombre") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = stock,
                onValueChange = { stock = it },
                label = { Text("Stock") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true
            )
            OutlinedTextField(
                value = precio,
                onValueChange = { precio = it },
                label = { Text("Precio") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true
            )
            Text("El código QR se genera automáticamente a partir del nombre.")
            (error ?: errorExterno)?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Button(
                enabled = !guardando,
                onClick = {
                    val stockNumero = stock.toIntOrNull()
                    val precioNumero = precio.toDoubleOrNull()
                    if (nombre.isBlank() || stockNumero == null || precioNumero == null) {
                        error = "Completa nombre, stock y precio con valores válidos"
                    } else {
                        error = null
                        onGuardar(nombre.trim(), stockNumero, precioNumero)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (guardando) "Guardando..." else "Guardar producto")
            }
            OutlinedButton(
                onClick = onCancelar,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancelar")
            }
        }
    }
}

@Composable
fun VentasScreen(
    state: VentasUiState,
    onVender: (ProductoEntity, Int) -> Unit,
    onLimpiarMensaje: () -> Unit,
    onRegresar: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.mensaje) {
        state.mensaje?.let {
            snackbarHostState.showSnackbar(it)
            onLimpiarMensaje()
        }
    }

    AppScaffold(
        titulo = "Ventas",
        onRegresar = onRegresar,
        snackbarHostState = snackbarHostState
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.productos, key = { it.id }) { producto ->
                VentaCard(producto, onVender)
            }
        }
    }
}

@Composable
private fun VentaCard(
    producto: ProductoEntity,
    onVender: (ProductoEntity, Int) -> Unit
) {
    var cantidad by rememberSaveable { mutableStateOf("1") }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(producto.nombre, style = MaterialTheme.typography.titleLarge)
            Text("Disponible: ${producto.stock} · Precio: ${currency(producto.precio)}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cantidad,
                    onValueChange = { cantidad = it },
                    label = { Text("Cantidad") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                Button(
                    onClick = {
                        cantidad.toIntOrNull()?.let {
                            if (it > 0) {
                                onVender(producto, it)
                            }
                        }
                    }
                ) {
                    Text("Vender")
                }
            }
        }
    }
}

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onRegresar: () -> Unit
) {
    AppScaffold(titulo = "Dashboard", onRegresar = onRegresar) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { MetricCard("Productos registrados", state.totalProductos.toString()) }
            item { MetricCard("Stock total", state.stockTotal.toString()) }
            item { MetricCard("Valor del inventario", currency(state.valorInventario)) }
            item { MetricCard("Estado", state.estadoInventario.ifBlank { "Sin datos" }) }
            item { MetricCard("Producto mas vendido", state.productoMasVendido) }
            item { MetricCard("Productos con stock bajo", state.productosStockBajo.toString()) }
        }
    }
}

@Composable
private fun MetricCard(
    titulo: String,
    valor: String
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(titulo, style = MaterialTheme.typography.labelLarge)
            Text(valor, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
fun HistorialScreen(
    state: HistorialUiState,
    onRegresar: () -> Unit
) {
    AppScaffold(titulo = "Historial", onRegresar = onRegresar) { padding ->
        if (state.movimientos.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
            ) {
                Text("Aún no hay movimientos registrados.")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.movimientos, key = { it.id }) { movimiento ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(movimiento.tipo, style = MaterialTheme.typography.titleMedium)
                            Text(movimiento.producto)
                            Text("Cantidad: ${movimiento.cantidad}")
                            Text(movimiento.fecha)
                            if (!movimiento.sincronizado) {
                                Text("Pendiente de sincronizar", color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ResultadoQrScreen(
    codigo: String,
    cargando: Boolean,
    producto: ProductoEntity?,
    onRegresar: () -> Unit
) {
    AppScaffold(titulo = "Resultado QR", onRegresar = onRegresar) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Código escaneado", style = MaterialTheme.typography.labelLarge)
            Text(codigo.ifBlank { "Sin código" }, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (cargando) {
                CircularProgressIndicator()
            } else if (producto == null) {
                Text("Producto no encontrado", color = MaterialTheme.colorScheme.error)
            } else {
                MetricCard("Producto", producto.nombre)
                MetricCard("Stock", producto.stock.toString())
                MetricCard("Precio", currency(producto.precio))
            }
            OutlinedButton(
                onClick = onRegresar,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Regresar")
            }
        }
    }
}

private fun currency(valor: Double): String =
    NumberFormat.getCurrencyInstance(
        Locale("es", "MX")
    ).format(valor)

private fun generarQrBitmap(
    contenido: String,
    size: Int = 512
): Bitmap {
    val bitMatrix = QRCodeWriter().encode(
        contenido,
        BarcodeFormat.QR_CODE,
        size,
        size
    )

    return Bitmap.createBitmap(
        size,
        size,
        Bitmap.Config.RGB_565
    ).also { bitmap ->
        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(
                    x,
                    y,
                    if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
                )
            }
        }
    }
}
