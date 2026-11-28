package com.inventario.inv.realtime;

import com.inventario.inv.security.SesionValidador;
import com.inventario.inv.security.TokenVerificador;
import com.inventario.inv.security.TokenVerificador.Identidad;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;
import java.util.Optional;

/**
 * Autentica el apretón de manos del WebSocket, antes de que exista la conexion:
 *  - clientes moviles: cabecera Authorization: Bearer (access token);
 *  - navegadores: ?ticket= de un solo uso obtenido en POST /api/ws/ticket.
 * En ambos casos la sesion debe seguir activa (no revocada).
 */
@Component
public class HandshakeAuth implements HandshakeInterceptor {

    private final TokenVerificador verificador;
    private final SesionValidador validador;
    private final TicketService tickets;

    public HandshakeAuth(TokenVerificador verificador, SesionValidador validador, TicketService tickets) {
        this.verificador = verificador;
        this.validador = validador;
        this.tickets = tickets;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                   Map<String, Object> atributos) {
        Optional<Identidad> id = identificar(request);
        if (id.isEmpty()) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        SesionValidador.Estado estado = validador.estado(id.get().sid());
        if (estado != SesionValidador.Estado.ACTIVA) {
            response.setStatusCode(estado == SesionValidador.Estado.REVOCADA
                    ? HttpStatus.UNAUTHORIZED : HttpStatus.SERVICE_UNAVAILABLE);
            return false;
        }
        atributos.put("sid", id.get().sid());
        atributos.put("usuario", id.get().usuario());
        atributos.put("rol", id.get().rol());
        return true;
    }

    private Optional<Identidad> identificar(ServerHttpRequest request) {
        String bearer = TokenVerificador.deCabecera(request.getHeaders().getFirst("Authorization"));
        if (bearer != null) {
            return verificador.verificar(bearer);
        }
        if (request instanceof ServletServerHttpRequest servlet) {
            return tickets.canjear(servlet.getServletRequest().getParameter("ticket"));
        }
        return Optional.empty();
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception ex) {
        // nada
    }
}
