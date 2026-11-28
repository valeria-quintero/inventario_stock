package com.example.inventariostock.data

/** Lo que el repositorio necesita saber de la sesion (permite probarlo sin Android). */
interface DatosSesion {

    /** Identificador de este dispositivo; evita duplicados al sincronizar. */
    fun deviceId(): String

    /** RF-17: solo el administrador puede administrar productos y existencias. */
    fun esAdministrador(): Boolean
}
