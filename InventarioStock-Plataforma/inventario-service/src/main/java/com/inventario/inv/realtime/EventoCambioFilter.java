package com.inventario.inv.realtime;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Cuando una peticion que ESCRIBE (POST/PUT/DELETE) termina bien, avisa por WebSocket a todos los
 * dispositivos. Corre despues de que el controlador y su transaccion terminaron, asi que quien recibe el
 * aviso y consulta ya ve los datos confirmados en PostgreSQL.
 */
@Component
public class EventoCambioFilter extends OncePerRequestFilter {

    private final EventosHandler eventos;

    public EventoCambioFilter(EventosHandler eventos) {
        this.eventos = eventos;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String m = request.getMethod();
        return !request.getRequestURI().startsWith("/api/")
                || !(m.equals("POST") || m.equals("PUT") || m.equals("DELETE") || m.equals("PATCH"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(request, response);
        int estado = response.getStatus();
        String entidad = entidad(request.getRequestURI());
        if (estado >= 200 && estado < 300 && entidad != null) {
            eventos.publicar(entidad);
        }
    }

    /** Entidad que cambio segun la ruta; null si la ruta no modifica datos de negocio. */
    static String entidad(String uri) {
        String ruta = uri.substring("/api/".length());
        if (ruta.startsWith("productos")) return "producto";
        if (ruta.startsWith("ventas")) return "venta";
        if (ruta.startsWith("movimientos")) return "movimiento";
        if (ruta.startsWith("sync/")) return "sync";
        return null;
    }
}
