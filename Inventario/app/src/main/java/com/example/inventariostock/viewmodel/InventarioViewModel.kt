package com.example.inventariostock.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.inventariostock.data.ProductoRepository
import com.example.inventariostock.domain.ReglaNegocioException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@HiltViewModel
class InventarioViewModel @Inject constructor(
    private val repository: ProductoRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(InventarioUiState(esAdmin = repository.esAdministrador()))

    val uiState: StateFlow<InventarioUiState> =
        _uiState.asStateFlow()

    fun cargarProductos() {
        viewModelScope.launch {
            refrescar()
        }
    }

    private suspend fun refrescar() {
        val lista = repository.obtenerProductos()
        _uiState.update {
            it.copy(productos = lista, esAdmin = repository.esAdministrador())
        }
    }

    fun eliminarProducto(id: Int) =
        ejecutar("Producto eliminado") { repository.eliminarProducto(id) }

    fun registrarEntrada(id: Int, cantidad: Int) =
        ejecutar("Entrada registrada") { repository.registrarEntrada(id, cantidad) }

    fun registrarSalida(id: Int, cantidad: Int) =
        ejecutar("Salida registrada") { repository.registrarSalida(id, cantidad) }

    fun editarProducto(id: Int, nombre: String, stock: Int, precio: Double) =
        ejecutar("Producto actualizado") { repository.editarProducto(id, nombre, stock, precio) }

    /** Ejecuta una operacion de escritura, avisa el resultado y vuelve a leer los productos. */
    private fun ejecutar(exito: String, accion: suspend () -> Unit) {
        viewModelScope.launch {
            val mensaje = try {
                accion()
                exito
            } catch (e: CancellationException) {
                throw e
            } catch (e: ReglaNegocioException) {
                e.message ?: "Operación no permitida"
            } catch (e: Exception) {
                "No se pudo completar la operación"
            }

            refrescar()
            _uiState.update { it.copy(mensaje = mensaje) }
        }
    }

    private var autoPausada = false

    /** Sincronizacion silenciosa cada pocos segundos: sin mensajes salvo rechazos o sesion vencida. */
    fun actualizarAutomatico() {

        if (autoPausada || _uiState.value.cargando) return

        viewModelScope.launch {
            val rechazados = try {
                repository.sincronizarEnSegundoPlano(conHistorial = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                autoPausada = true
                _uiState.update { it.copy(mensaje = "Sesión expirada. Cierra sesión e inicia de nuevo.") }
                return@launch
            }

            val lista = repository.obtenerProductos()

            _uiState.update {
                it.copy(
                    productos = lista,
                    mensaje = if (rechazados != null && rechazados > 0) {
                        "El servidor rechazó $rechazados movimiento(s)."
                    } else {
                        it.mensaje
                    }
                )
            }
        }
    }

    fun sincronizarProductos() {

        if (_uiState.value.cargando) return

        autoPausada = false

        viewModelScope.launch {
            _uiState.update { it.copy(cargando = true) }

            val mensaje = try {
                val rechazados = repository.sincronizarProductos()
                if (rechazados > 0) {
                    "Sincronización completada. El servidor rechazó $rechazados movimiento(s)."
                } else {
                    "Sincronización completada"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code() == 401) {
                    "Sesión expirada. Cierra sesión e inicia de nuevo."
                } else {
                    "Error del servidor (${e.code()})."
                }
            } catch (e: Exception) {
                "Sin conexión. Mostrando datos locales."
            }

            val lista = repository.obtenerProductos()

            _uiState.update {
                it.copy(productos = lista, cargando = false, mensaje = mensaje)
            }
        }
    }

    fun limpiarMensaje() {
        _uiState.update { it.copy(mensaje = null) }
    }
}
