package com.inventario.inv.security;

/** Pregunta si la sesion (sid) de un access token sigue activa, es decir, no fue revocada. */
public interface SesionValidador {

    enum Estado {
        ACTIVA,
        REVOCADA,
        /** auth-service no responde y no hay un dato reciente: no se puede afirmar nada. */
        NO_VERIFICABLE
    }

    /** Usa una cache de pocos segundos. */
    Estado estado(String sid);

    /** Ignora la cache (para revisar conexiones WebSocket ya abiertas). */
    Estado estadoFresco(String sid);

    /** Aviso inmediato de auth-service: la sesion fue revocada. */
    void marcarRevocada(String sid);
}
