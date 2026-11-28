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
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@HiltViewModel
class AgregarProductoViewModel @Inject constructor(
    private val repository: ProductoRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(AgregarProductoUiState())

    val uiState: StateFlow<AgregarProductoUiState> =
        _uiState.asStateFlow()

    /** CU-03: el repositorio genera el QR, valida y guarda producto y movimiento ALTA juntos. */
    fun guardarProducto(
        nombre: String,
        stock: Int,
        precio: Double
    ) {

        if (_uiState.value.guardando) return

        viewModelScope.launch {
            _uiState.value = AgregarProductoUiState(guardando = true)

            _uiState.value = try {
                repository.crearProducto(nombre, stock, precio)
                AgregarProductoUiState(guardado = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ReglaNegocioException) {
                AgregarProductoUiState(error = e.message)
            } catch (e: Exception) {
                AgregarProductoUiState(error = "No se pudo guardar el producto")
            }
        }
    }

    fun limpiarError() {
        _uiState.update { it.copy(error = null) }
    }
}
