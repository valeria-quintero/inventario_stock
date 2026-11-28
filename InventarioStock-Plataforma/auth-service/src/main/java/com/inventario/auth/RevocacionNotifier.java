package com.inventario.auth;

import java.util.UUID;

/** Avisa al servicio de inventario que una sesion fue revocada para cortar sus WebSockets de inmediato. */
public interface RevocacionNotifier {
    void revocada(UUID sid);
}
