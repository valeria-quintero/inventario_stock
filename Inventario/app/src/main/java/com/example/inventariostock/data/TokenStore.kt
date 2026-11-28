package com.example.inventariostock.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.inventariostock.BuildConfig
import com.example.inventariostock.data.remote.ApiConfig
import java.util.UUID

/**
 * Sesion del usuario en el telefono.
 *
 *  - access token, refresh token, usuario, rol y vencimiento se guardan CIFRADOS
 *    (EncryptedSharedPreferences, clave AES-256 en el Android Keystore): no se leen en claro ni
 *    desde un respaldo ni con el telefono con root sin la clave del hardware.
 *  - la direccion del servidor y el identificador del dispositivo no son secretos y van en preferencias normales.
 */
class TokenStore(context: Context) : DatosSesion {

    private val app = context.applicationContext

    private val prefs: SharedPreferences =
        app.getSharedPreferences("auth", Context.MODE_PRIVATE)

    private val segura: SharedPreferences = prefsSeguras(app)

    init {
        // Versiones anteriores guardaban el token en claro: se elimina.
        if (prefs.contains("token")) {
            prefs.edit().remove("token").remove("usuario").remove("rol").remove("expira").apply()
        }
    }

    /** Guarda la sesion que entrego el servidor (login o renovacion). */
    fun guardar(
        token: String,
        usuario: String,
        rol: String,
        expiraEnSegundos: Long,
        refreshToken: String? = null
    ) {
        val editor = segura.edit()
            .putString("token", token)
            .putString("usuario", usuario)
            .putString("rol", rol)
            .putLong("expira", System.currentTimeMillis() + expiraEnSegundos * 1000)
        if (refreshToken != null) editor.putString("refresh", refreshToken)
        editor.apply()
    }

    /** Access token para enviar al servidor; null si no hay o ya vencio. */
    fun token(): String? =
        if (vigente()) segura.getString("token", null) else null

    fun vigente(): Boolean =
        segura.getString("token", null) != null &&
                segura.getLong("expira", 0L) > System.currentTimeMillis()

    /** true si el access token falta o vence en menos de [segundos]. */
    fun venceEnMenosDe(segundos: Long): Boolean =
        segura.getLong("expira", 0L) - System.currentTimeMillis() < segundos * 1000

    fun refreshToken(): String? = segura.getString("refresh", null)

    /**
     * Hay una sesion guardada aunque el access token ya haya vencido. Mientras exista el refresh
     * token la app puede renovarlo sola, y sin conexion sigue mostrando los datos locales (RNF-05).
     * Solo desaparece al cerrar sesion o si el servidor revoca la sesion.
     */
    fun haySesion(): Boolean =
        segura.getString("refresh", null) != null || segura.getString("token", null) != null

    fun usuario(): String? = segura.getString("usuario", null)

    fun rol(): String? = segura.getString("rol", null)

    override fun esAdministrador(): Boolean = rol() == "ADMINISTRADOR"

    /** Direccion del servidor: la que escribio el usuario o, si no, la de compilacion (ApiConfig). */
    fun servidor(): String {
        val guardado = prefs.getString("servidor", null)
        // En release nunca se usa una direccion http:// (p. ej. guardada por una version de pruebas).
        if (guardado != null && (BuildConfig.DEBUG || guardado.startsWith("https://"))) return guardado
        return ApiConfig.BASE_URL
    }

    fun guardarServidor(url: String) {
        prefs.edit().putString("servidor", url).apply()
    }

    fun limpiar() {
        segura.edit()
            .remove("token")
            .remove("refresh")
            .remove("usuario")
            .remove("rol")
            .remove("expira")
            .apply()
    }

    override fun deviceId(): String {
        val actual = prefs.getString("device", null)
        if (actual != null) return actual
        val nuevo = UUID.randomUUID().toString().substring(0, 8)
        prefs.edit().putString("device", nuevo).apply()
        return nuevo
    }

    companion object {

        private const val ARCHIVO_SEGURO = "auth_segura"

        @Volatile
        private var cache: SharedPreferences? = null

        /** Una sola instancia por proceso: crear las preferencias cifradas es costoso. */
        private fun prefsSeguras(context: Context): SharedPreferences =
            cache ?: synchronized(this) {
                cache ?: abrir(context).also { cache = it }
            }

        private fun abrir(context: Context): SharedPreferences =
            try {
                crear(context)
            } catch (e: Exception) {
                // Archivo o clave danados (p. ej. tras restaurar el telefono): se empieza de cero.
                // Es seguro: lo unico que se pierde es la sesion y se vuelve a iniciar.
                context.deleteSharedPreferences(ARCHIVO_SEGURO)
                crear(context)
            }

        private fun crear(context: Context): SharedPreferences {
            val clave = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                ARCHIVO_SEGURO,
                clave,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
    }
}
