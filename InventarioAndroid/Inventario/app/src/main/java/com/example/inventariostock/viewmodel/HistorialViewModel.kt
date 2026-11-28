package com.example.inventariostock.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.inventariostock.data.ProductoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@HiltViewModel
class HistorialViewModel @Inject constructor(
    private val repository: ProductoRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(HistorialUiState())

    val uiState: StateFlow<HistorialUiState> =
        _uiState.asStateFlow()

    /** Sincroniza en silencio (productos e historial) y recarga la lista. */
    fun actualizarAutomatico() {
        viewModelScope.launch {
            try {
                repository.sincronizarEnSegundoPlano(conHistorial = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sesion vencida: se sigue mostrando lo local
            }
            val lista = repository.obtenerMovimientos()
            _uiState.value = _uiState.value.copy(movimientos = lista)
        }
    }

    fun cargarMovimientos() {
        viewModelScope.launch {
            val lista = repository.obtenerMovimientos()
            _uiState.value = _uiState.value.copy(movimientos = lista)
        }
    }
}
