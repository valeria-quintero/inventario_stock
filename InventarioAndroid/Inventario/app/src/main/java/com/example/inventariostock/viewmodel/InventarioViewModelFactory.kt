package com.example.inventariostock.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.inventariostock.data.ProductoRepository

class InventarioViewModelFactory(
    private val repository: ProductoRepository
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(
        modelClass: Class<T>
    ): T {

        if (modelClass.isAssignableFrom(
                InventarioViewModel::class.java
            )
        ) {
            return InventarioViewModel(repository) as T
        }

        throw IllegalArgumentException()
    }
}