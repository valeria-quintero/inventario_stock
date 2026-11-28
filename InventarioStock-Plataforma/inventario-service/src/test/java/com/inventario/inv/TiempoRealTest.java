package com.inventario.inv;

import com.inventario.inv.realtime.EventoCambioFilter;
import com.inventario.inv.realtime.EventosHandler;
import com.inventario.inv.realtime.HandshakeAuth;
import com.inventario.inv.realtime.InternalController;
import com.inventario.inv.realtime.TicketService;
import com.inventario.inv.security.SesionValidador;
import com.inventario.inv.security.SesionValidador.Estado;
import com.inventario.inv.security.TokenVerificador;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Sincronizacion en tiempo real: tickets, autenticacion del handshake, avisos de cambio y corte por revocacion. */
class TiempoRealTest {

    private static final String SECRETO = "un-secreto-de-prueba-con-mas-de-32-caracteres-ok";
    private static final String CLAVE_INTERNA = "clave-interna-de-prueba";

    private final AtomicReference<Estado> estado = new AtomicReference<>(Estado.ACTIVA);
    private final Map<String, Boolean> revocadas = new HashMap<>();
    private final SesionValidador validador = new SesionValidador() {
        public Estado estado(String sid) { return revocadas.containsKey(sid) ? Estado.REVOCADA : estado.get(); }
        public Estado estadoFresco(String sid) { return estado(sid); }
        public void marcarRevocada(String sid) { revocadas.put(sid, true); }
    };
    private TokenVerificador verificador;
    private TicketService tickets;
    private EventosHandler handler;
    private HandshakeAuth handshake;
    private final String sid = UUID.randomUUID().toString();

    @BeforeEach
    void preparar() {
        verificador = new TokenVerificador(SECRETO);
        tickets = new TicketService();
        handler = new EventosHandler(validador);
        handshake = new HandshakeAuth(verificador, validador, tickets);
    }

    private String token(String sidToken, long venceEnMs) {
        return Jwts.builder().subject("ana").claim("rol", "VENDEDOR").claim("sid", sidToken)
                .expiration(new Date(System.currentTimeMillis() + venceEnMs))
                .signWith(Keys.hmacShaKeyFor(SECRETO.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private boolean intentar(MockHttpServletRequest req, MockHttpServletResponse res, Map<String, Object> atributos) {
        return handshake.beforeHandshake(new ServletServerHttpRequest(req), new ServletServerHttpResponse(res), null, atributos);
    }

    private WebSocketSession socket(String id, String sidSocket) throws Exception {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn(id);
        when(s.isOpen()).thenReturn(true);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("sid", sidSocket);
        attrs.put("usuario", "ana");
        when(s.getAttributes()).thenReturn(attrs);
        handler.afterConnectionEstablished(s);
        return s;
    }

    // ------------------------------------------------------------ tickets
    @Test
    void unTicketSoloSirveUnaVez() {
        var id = new TokenVerificador.Identidad("ana", "VENDEDOR", sid);
        String t = tickets.emitir(id);
        assertEquals(id, tickets.canjear(t).orElseThrow());
        assertTrue(tickets.canjear(t).isEmpty(), "segundo uso rechazado");
    }

    @Test
    void unTicketInventadoONuloNoSirve() {
        assertTrue(tickets.canjear("inventado").isEmpty());
        assertTrue(tickets.canjear(null).isEmpty());
    }

    @Test
    void dosTicketsSonDistintos() {
        var id = new TokenVerificador.Identidad("ana", "VENDEDOR", sid);
        assertNotEquals(tickets.emitir(id), tickets.emitir(id));
    }

    // ------------------------------------------------------------ handshake
    @Test
    void conUnTicketValidoSeAbreElSocketConLaIdentidadDeLaSesion() {
        String t = tickets.emitir(new TokenVerificador.Identidad("ana", "VENDEDOR", sid));
        var req = new MockHttpServletRequest("GET", "/ws/eventos");
        req.setParameter("ticket", t);
        Map<String, Object> attrs = new HashMap<>();

        assertTrue(intentar(req, new MockHttpServletResponse(), attrs));
        assertEquals(sid, attrs.get("sid"));
        assertEquals("ana", attrs.get("usuario"));
    }

    @Test
    void sinTicketNiTokenElHandshakeDa401() {
        var res = new MockHttpServletResponse();
        assertFalse(intentar(new MockHttpServletRequest("GET", "/ws/eventos"), res, new HashMap<>()));
        assertEquals(401, res.getStatus());
    }

    @Test
    void unTicketReutilizadoDa401() {
        String t = tickets.emitir(new TokenVerificador.Identidad("ana", "VENDEDOR", sid));
        var req = new MockHttpServletRequest("GET", "/ws/eventos");
        req.setParameter("ticket", t);
        assertTrue(intentar(req, new MockHttpServletResponse(), new HashMap<>()));
        var res = new MockHttpServletResponse();
        assertFalse(intentar(req, res, new HashMap<>()));
        assertEquals(401, res.getStatus());
    }

    @Test
    void conBearerValidoDeUnClienteMovilSeAbre() {
        var req = new MockHttpServletRequest("GET", "/ws/eventos");
        req.addHeader("Authorization", "Bearer " + token(sid, 60_000));
        assertTrue(intentar(req, new MockHttpServletResponse(), new HashMap<>()));
    }

    @Test
    void conBearerVencidoOFalsoDa401() {
        var req = new MockHttpServletRequest("GET", "/ws/eventos");
        req.addHeader("Authorization", "Bearer " + token(sid, -1_000));
        var res = new MockHttpServletResponse();
        assertFalse(intentar(req, res, new HashMap<>()));
        assertEquals(401, res.getStatus());

        var req2 = new MockHttpServletRequest("GET", "/ws/eventos");
        req2.addHeader("Authorization", "Bearer basura");
        assertFalse(intentar(req2, new MockHttpServletResponse(), new HashMap<>()));
    }

    @Test
    void conUnaSesionRevocadaNoSeAbreElSocket() {
        validador.marcarRevocada(sid);
        var req = new MockHttpServletRequest("GET", "/ws/eventos");
        req.addHeader("Authorization", "Bearer " + token(sid, 60_000));
        var res = new MockHttpServletResponse();
        assertFalse(intentar(req, res, new HashMap<>()));
        assertEquals(HttpStatus.UNAUTHORIZED.value(), res.getStatus());
    }

    @Test
    void siAuthNoResponde503() {
        estado.set(Estado.NO_VERIFICABLE);
        var req = new MockHttpServletRequest("GET", "/ws/eventos");
        req.addHeader("Authorization", "Bearer " + token(sid, 60_000));
        var res = new MockHttpServletResponse();
        assertFalse(intentar(req, res, new HashMap<>()));
        assertEquals(503, res.getStatus());
    }

    // ------------------------------------------------------------ avisos
    @Test
    void alConectarsePublicaUnSaludoYLosCambiosLlegarAATodos() throws Exception {
        WebSocketSession a = socket("a", sid);
        WebSocketSession b = socket("b", UUID.randomUUID().toString());

        handler.publicar("venta");

        ArgumentCaptor<TextMessage> msj = ArgumentCaptor.forClass(TextMessage.class);
        verify(a, times(2)).sendMessage(msj.capture()); // hola + cambio
        assertTrue(msj.getAllValues().get(0).getPayload().contains("\"hola\""));
        assertTrue(msj.getAllValues().get(1).getPayload().contains("\"cambio\""));
        assertTrue(msj.getAllValues().get(1).getPayload().contains("\"venta\""));
        verify(b, times(2)).sendMessage(any(TextMessage.class));
    }

    @Test
    void elAvisoNoLlevaDatosDeNegocio() throws Exception {
        WebSocketSession a = socket("a", sid);
        handler.publicar("producto");
        ArgumentCaptor<TextMessage> msj = ArgumentCaptor.forClass(TextMessage.class);
        verify(a, times(2)).sendMessage(msj.capture());
        String cambio = msj.getAllValues().get(1).getPayload();
        assertFalse(cambio.contains("precio") || cambio.contains("stock") || cambio.contains("ana"));
    }

    @Test
    void elPingDelClienteSeResponde() throws Exception {
        WebSocketSession a = socket("a", sid);
        handler.handleMessage(a, new TextMessage("ping"));
        ArgumentCaptor<TextMessage> msj = ArgumentCaptor.forClass(TextMessage.class);
        verify(a, times(2)).sendMessage(msj.capture());
        assertTrue(msj.getAllValues().get(1).getPayload().contains("pong"));
    }

    @Test
    void unSocketCerradoDejaDeRecibirAvisos() throws Exception {
        WebSocketSession a = socket("a", sid);
        handler.afterConnectionClosed(a, CloseStatus.NORMAL);
        handler.publicar("venta");
        verify(a, times(1)).sendMessage(any(TextMessage.class)); // solo el saludo
        assertEquals(0, handler.conexionesAbiertas());
    }

    // ------------------------------------------------------------ revocacion
    @Test
    void alRevocarseUnaSesionSusSocketsSeCierranYLosDeOtrasSesionesSiguen() throws Exception {
        WebSocketSession revocado = socket("a", sid);
        WebSocketSession otro = socket("b", UUID.randomUUID().toString());

        handler.cerrarPorSesion(sid);

        verify(revocado).close(EventosHandler.SESION_REVOCADA);
        verify(otro, never()).close(any(CloseStatus.class));
        handler.publicar("venta");
        verify(revocado, times(1)).sendMessage(any(TextMessage.class)); // solo el saludo, nada despues
        verify(otro, times(2)).sendMessage(any(TextMessage.class));
    }

    @Test
    void elRespaldoPeriodicoCierraLosSocketsDeSesionesRevocadasAunSinAviso() throws Exception {
        WebSocketSession a = socket("a", sid);
        // auth-service reporta la sesion como revocada pero el aviso push se perdio
        var revocadoSoloEnAuth = new SesionValidador() {
            public Estado estado(String s) { return Estado.REVOCADA; }
            public Estado estadoFresco(String s) { return Estado.REVOCADA; }
            public void marcarRevocada(String s) { }
        };
        EventosHandler h = new EventosHandler(revocadoSoloEnAuth);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("sid", sid);
        attrs.put("usuario", "ana");
        WebSocketSession s2 = mock(WebSocketSession.class);
        when(s2.getId()).thenReturn("z");
        when(s2.isOpen()).thenReturn(true);
        when(s2.getAttributes()).thenReturn(attrs);
        h.afterConnectionEstablished(s2);

        var m = EventosHandler.class.getDeclaredMethod("revisarSesiones");
        m.setAccessible(true);
        m.invoke(h);

        verify(s2).close(EventosHandler.SESION_REVOCADA);
        assertEquals(0, h.conexionesAbiertas());
        assertNotNull(a);
    }

    @Test
    void elAvisoInternoDeAuthRevocaYCierraPeroSoloConLaClaveCorrecta() throws Exception {
        WebSocketSession a = socket("a", sid);
        var interno = new InternalController(validador, handler, CLAVE_INTERNA);

        assertEquals(403, interno.revocar(sid, "otra").getStatusCode().value());
        assertEquals(403, interno.revocar(sid, null).getStatusCode().value());
        verify(a, never()).close(any(CloseStatus.class));

        assertEquals(204, interno.revocar(sid, CLAVE_INTERNA).getStatusCode().value());
        verify(a).close(EventosHandler.SESION_REVOCADA);
        assertEquals(Estado.REVOCADA, validador.estado(sid));
        assertEquals(400, interno.revocar("no-es-uuid", CLAVE_INTERNA).getStatusCode().value());
    }

    @Test
    void sinClaveInternaConfiguradaLasRutasInternasRechazanTodo() {
        var interno = new InternalController(validador, handler, "");
        assertEquals(403, interno.revocar(sid, "").getStatusCode().value());
    }

    // ------------------------------------------------------------ filtro de cambios
    private int llamarFiltro(String metodo, String uri, int estadoRespuesta) throws Exception {
        EventosHandler eventos = mock(EventosHandler.class);
        var filtro = new EventoCambioFilter(eventos);
        var req = new MockHttpServletRequest(metodo, uri);
        var res = new MockHttpServletResponse();
        MockFilterChain cadena = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest rq, jakarta.servlet.ServletResponse rs) {
                ((MockHttpServletResponse) rs).setStatus(estadoRespuesta);
            }
        };
        filtro.doFilter(req, res, cadena);
        return mockingDetails(eventos).getInvocations().size();
    }

    @Test
    void unaVentaExitosaPublicaUnCambio() throws Exception {
        assertEquals(1, llamarFiltro("POST", "/api/ventas", 201));
    }

    @Test
    void productosMovimientosYSyncTambienPublican() throws Exception {
        assertEquals(1, llamarFiltro("POST", "/api/productos", 201));
        assertEquals(1, llamarFiltro("PUT", "/api/productos/3", 200));
        assertEquals(1, llamarFiltro("DELETE", "/api/productos/3", 204));
        assertEquals(1, llamarFiltro("POST", "/api/movimientos", 201));
        assertEquals(1, llamarFiltro("POST", "/api/sync/movimientos", 200));
    }

    @Test
    void unaVentaRechazadaPorStockNoPublicaNada() throws Exception {
        assertEquals(0, llamarFiltro("POST", "/api/ventas", 409));
        assertEquals(0, llamarFiltro("POST", "/api/ventas", 403));
    }

    @Test
    void lasConsultasYElTicketNoPublican() throws Exception {
        assertEquals(0, llamarFiltro("GET", "/api/productos", 200));
        assertEquals(0, llamarFiltro("POST", "/api/ws/ticket", 200));
    }
}
