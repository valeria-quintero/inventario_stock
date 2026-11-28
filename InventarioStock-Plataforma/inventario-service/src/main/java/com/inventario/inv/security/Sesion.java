package com.inventario.inv.security;

import jakarta.servlet.http.HttpServletRequest;

/** Usuario autenticado de la peticion actual (lo coloca JwtAuthFilter). */
public record Sesion(String usuario, String rol) {

    public static Sesion de(HttpServletRequest request) {
        return new Sesion((String) request.getAttribute("sesion.usuario"), (String) request.getAttribute("sesion.rol"));
    }

    public boolean esAdministrador() {
        return "ADMINISTRADOR".equals(rol);
    }

    public void requerirAdministrador() {
        if (!esAdministrador()) throw new ProhibidoException("Requiere rol ADMINISTRADOR");
    }
}
