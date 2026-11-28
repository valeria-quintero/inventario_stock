package com.example.inventariostock.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.inventariostock.data.ProductoRepository
import com.example.inventariostock.domain.ReglasInventario
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repository: ProductoRepository
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(DashboardUiState())

    val uiState: StateFlow<DashboardUiState> =
        _uiState.asStateFlow()

    fun cargarDashboard() {
        viewModelScope.launch {
            calcular()
        }
    }

    /** Sincroniza en silencio (productos e historial) y recalcula los indicadores. */
    fun actualizarAutomatico() {
        viewModelScope.launch {
            try {
                repository.sincronizarEnSegundoPlano(conHistorial = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sesion vencida: se sigue mostrando lo local; el aviso lo da Inventario al sincronizar
            }
            calcular()
        }
    }

    private suspend fun calcular() {
        val stock = repository.stockTotal()

        _uiState.value =
            DashboardUiState(
                totalProductos = repository.totalProductos(),
                stockTotal = stock,
                valorInventario = repository.valorInventario(),
                estadoInventario = ReglasInventario.estadoInventario(stock),
                productoMasVendido = repository.productoMasVendido(),
                productosStockBajo = repository.productosConStockBajo()
            )
    }
}
