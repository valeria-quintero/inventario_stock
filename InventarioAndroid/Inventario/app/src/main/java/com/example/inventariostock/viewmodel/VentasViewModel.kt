package com.example.inventariostock.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.inventariostock.data.ProductoRepository
import com.example.inventariostock.data.local.ProductoEntity
import com.example.inventariostock.domain.ReglaNegocioException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@HiltViewModel
class VentasViewModel @Inject constructor(
    private val repository: ProductoRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(VentasUiState())

    val uiState: StateFlow<VentasUiState> =
        _uiState.asStateFlow()

    fun cargarProductos() {
        viewModelScope.launch {
            val lista = repository.obtenerProductos()
            _uiState.update { it.copy(productos = lista) }
        }
    }

    private var autoPausada = false

    fun actualizarAutomatico() {

        if (autoPausada) return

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

    /** CU-08: la validacion de stock (RN-01) vive en el dominio; aqui solo se muestra el resultado. */
    fun venderProducto(
        producto: ProductoEntity,
        cantidad: Int
    ) {
        viewModelScope.launch {
            val mensaje = try {
                repository.vender(producto.id, cantidad)
                "Venta registrada"
            } catch (e: CancellationException) {
                throw e
            } catch (e: ReglaNegocioException) {
                e.message ?: "No se pudo registrar la venta"
            } catch (e: Exception) {
                "No se pudo registrar la venta"
            }

            val lista = repository.obtenerProductos()
            _uiState.update { it.copy(productos = lista, mensaje = mensaje) }
        }
    }

    fun limpiarMensaje() {
        _uiState.update { it.copy(mensaje = null) }
    }
}
