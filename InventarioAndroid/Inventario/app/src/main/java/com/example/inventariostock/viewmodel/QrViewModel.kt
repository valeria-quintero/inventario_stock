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

@HiltViewModel
class QrViewModel @Inject constructor(
    private val repository: ProductoRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(QrUiState())

    val uiState: StateFlow<QrUiState> =
        _uiState.asStateFlow()

    private var codigoBuscado: String? = null

    /** CU-12: busca el producto del codigo escaneado (local y, si no esta, en el servidor). */
    fun buscar(codigo: String) {

        // Evita repetir la consulta al girar la pantalla
        if (codigoBuscado == codigo) return
        codigoBuscado = codigo

        viewModelScope.launch {
            _uiState.value = QrUiState(cargando = true)
            val producto = repository.buscarPorQr(codigo)
            _uiState.value = QrUiState(cargando = false, producto = producto)
        }
    }
}
