package com.example.inventariostock.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(
    name = "session"
)

class SessionManager(
    private val context: Context
) {

    companion object {

        val LOGGED_IN =
            booleanPreferencesKey("logged_in")
    }

    suspend fun guardarSesion() {

        context.dataStore.edit {

            it[LOGGED_IN] = true
        }
    }

    suspend fun cerrarSesion() {

        context.dataStore.edit {

            it[LOGGED_IN] = false
        }

        TokenStore(context).limpiar()
    }

    suspend fun estaLogueado(): Boolean {

        val preferences =
            context.dataStore.data.first()

        // RF-02: la sesion se conserva hasta que el usuario la cierre. Basta con que exista
        // la sesion del servidor; si el token vencio, la app sigue funcionando sin conexion.
        return (preferences[LOGGED_IN] ?: false) &&
                TokenStore(context).haySesion()
    }
}
