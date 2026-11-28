package com.inventario.inv.realtime;

import com.inventario.inv.security.SesionValidador;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Canal /ws/eventos. Solo lleva AVISOS de cambio ({"tipo":"cambio","entidad":"venta","ts":...}); nunca
 * datos de negocio. Al recibir un aviso cada cliente vuelve a pedir lo que necesita por REST, donde
 * se aplican los permisos por rol y PostgreSQL sigue siendo la fuente de verdad.
 *
 * Cada conexion queda ligada a la sesion (sid) con que se abrio: si la sesion se revoca, el servidor
 * cierra el socket (codigo 4401) de inmediato por el aviso de auth-service, y como respaldo la revisa
 * cada 15 s.
 */
@Component
public class EventosHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(EventosHandler.class);

    /** Codigo de cierre propio: el cliente no debe reconectar sin volver a autenticarse. */
    public static final CloseStatus SESION_REVOCADA = new CloseStatus(4401, "sesion revocada");
    static final int MAX_CONEXIONES = 500;
    static final int MAX_POR_SESION = 5;

    private record Conexion(WebSocketSession sesion, String sid, String usuario) {
    }

    private final Map<String, Conexion> conexiones = new ConcurrentHashMap<>();
    private final SesionValidador validador;

    public EventosHandler(SesionValidador validador) {
        this.validador = validador;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession original) throws Exception {
        String sid = (String) original.getAttributes().get("sid");
        String usuario = (String) original.getAttributes().get("usuario");
        long deEstaSesion = conexiones.values().stream().filter(c -> c.sid().equals(sid)).count();
        if (conexiones.size() >= MAX_CONEXIONES || deEstaSesion >= MAX_POR_SESION) {
            original.close(CloseStatus.SERVICE_OVERLOAD);
            return;
        }
        // El decorador serializa los envios (un WebSocketSession no admite escrituras concurrentes).
        WebSocketSession sesion = new ConcurrentWebSocketSessionDecorator(original, 5_000, 64 * 1024);
        conexiones.put(original.getId(), new Conexion(sesion, sid, usuario));
        enviar(sesion, "{\"tipo\":\"hola\",\"ts\":" + System.currentTimeMillis() + "}");
    }

    @Override
    protected void handleTextMessage(WebSocketSession sesion, TextMessage mensaje) {
        // Latido del cliente: mantiene viva la conexion a traves de nginx y Funnel.
        if ("ping".equals(mensaje.getPayload())) {
            Conexion c = conexiones.get(sesion.getId());
            if (c != null) enviar(c.sesion(), "{\"tipo\":\"pong\"}");
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession sesion, CloseStatus estado) {
        conexiones.remove(sesion.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession sesion, Throwable error) {
        conexiones.remove(sesion.getId());
    }

    /** Avisa a todos los dispositivos conectados que cambio {@code entidad}. */
    public void publicar(String entidad) {
        String json = "{\"tipo\":\"cambio\",\"entidad\":\"" + entidad + "\",\"ts\":" + System.currentTimeMillis() + "}";
        conexiones.values().forEach(c -> enviar(c.sesion(), json));
    }

    /** Cierra las conexiones de una sesion revocada. */
    public void cerrarPorSesion(String sid) {
        conexiones.values().stream().filter(c -> c.sid().equals(sid)).toList().forEach(c -> cerrar(c, SESION_REVOCADA));
    }

    /** Respaldo: revisa con auth-service las sesiones de los sockets abiertos. */
    @Scheduled(fixedDelay = 15_000L, initialDelay = 15_000L)
    void revisarSesiones() {
        Set<String> sids = conexiones.values().stream().map(Conexion::sid).collect(Collectors.toSet());
        for (String sid : sids) {
            if (validador.estadoFresco(sid) == SesionValidador.Estado.REVOCADA) {
                cerrarPorSesion(sid);
            }
        }
    }

    public int conexionesAbiertas() {
        return conexiones.size();
    }

    private void enviar(WebSocketSession sesion, String json) {
        try {
            if (sesion.isOpen()) sesion.sendMessage(new TextMessage(json));
        } catch (IOException | RuntimeException e) {
            log.debug("Envio fallido, se cierra la conexion {}: {}", sesion.getId(), e.toString());
            conexiones.remove(sesion.getId());
            try {
                sesion.close(CloseStatus.SESSION_NOT_RELIABLE);
            } catch (IOException | RuntimeException ignorado) {
                // ya estaba cerrada
            }
        }
    }

    private void cerrar(Conexion c, CloseStatus estado) {
        conexiones.remove(c.sesion().getId());
        try {
            c.sesion().close(estado);
        } catch (IOException | RuntimeException e) {
            log.debug("Cierre fallido de {}: {}", c.sesion().getId(), e.toString());
        }
    }
}
