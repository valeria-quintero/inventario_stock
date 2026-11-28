package com.inventario.inv;

import com.inventario.inv.security.JwtAuthFilter;
import com.inventario.inv.security.SesionValidador;
import com.inventario.inv.security.TokenVerificador;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

/** RNF-04: todas las rutas /api/** exigen un token JWT valido emitido por auth-service. */
class JwtAuthFilterTest {

    private static final String SECRETO = "un-secreto-de-prueba-con-mas-de-32-caracteres-ok";
    private static final String SID = java.util.UUID.randomUUID().toString();
    private SesionValidador.Estado estadoSesion = SesionValidador.Estado.ACTIVA;
    private final SesionValidador validador = new SesionValidador() {
        public Estado estado(String sid) { return estadoSesion; }
        public Estado estadoFresco(String sid) { return estadoSesion; }
        public void marcarRevocada(String sid) { }
    };
    private final JwtAuthFilter filtro = new JwtAuthFilter(new TokenVerificador(SECRETO), validador);

    private String token(String secreto, String usuario, String rol, long venceEnMs) {
        SecretKey clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject(usuario).claim("rol", rol).claim("sid", SID)
                .expiration(new Date(System.currentTimeMillis() + venceEnMs)).signWith(clave).compact();
    }

    private MockHttpServletResponse llamar(String uri, String cabecera, MockFilterChain cadena) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", uri);
        if (cabecera != null) req.addHeader("Authorization", cabecera);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filtro.doFilter(req, res, cadena);
        return res;
    }

    @Test
    void tokenValidDejaPasarYColocaUsuarioYRolEnLaPeticion() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/productos");
        req.addHeader("Authorization", "Bearer " + token(SECRETO, "ana", "VENDEDOR", 60_000));
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain cadena = new MockFilterChain();

        filtro.doFilter(req, res, cadena);

        assertEquals(200, res.getStatus());
        assertNotNull(cadena.getRequest(), "la peticion debe llegar al controlador");
        assertEquals("ana", req.getAttribute("sesion.usuario"));
        assertEquals("VENDEDOR", req.getAttribute("sesion.rol"));
    }

    @Test
    void sinEncabezadoAuthorizationDa401() throws Exception {
        MockFilterChain cadena = new MockFilterChain();
        MockHttpServletResponse res = llamar("/api/productos", null, cadena);
        assertEquals(401, res.getStatus());
        assertNull(cadena.getRequest(), "no debe llegar al controlador");
        assertTrue(res.getContentAsString().contains("Token invalido"));
    }

    @Test
    void encabezadoSinPrefijoBearerDa401() throws Exception {
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(401, llamar("/api/productos", token(SECRETO, "ana", "VENDEDOR", 60_000), cadena).getStatus());
        assertNull(cadena.getRequest());
    }

    @Test
    void tokenBasuraDa401() throws Exception {
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(401, llamar("/api/productos", "Bearer esto.no.es.un.jwt", cadena).getStatus());
        assertNull(cadena.getRequest());
    }

    @Test
    void tokenFirmadoConOtraClaveDa401() throws Exception {
        String falso = token("otro-secreto-distinto-de-mas-de-32-caracteres!!", "ana", "ADMINISTRADOR", 60_000);
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(401, llamar("/api/productos", "Bearer " + falso, cadena).getStatus());
        assertNull(cadena.getRequest());
    }

    @Test
    void tokenVencidoDa401() throws Exception {
        String vencido = token(SECRETO, "ana", "VENDEDOR", -1_000);
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(401, llamar("/api/productos", "Bearer " + vencido, cadena).getStatus());
        assertNull(cadena.getRequest());
    }

    @Test
    void rutasFueraDeApiNoPidenToken() throws Exception {
        MockFilterChain cadena = new MockFilterChain();
        MockHttpServletResponse res = llamar("/health", null, cadena);
        assertEquals(200, res.getStatus());
        assertNotNull(cadena.getRequest());
    }

    @Test
    void laRespuestaDe401EsJson() throws Exception {
        MockHttpServletResponse res = llamar("/api/ventas", null, new MockFilterChain());
        assertTrue(res.getContentType().startsWith("application/json"));
    }

    @Test
    void sesionRevocadaDa401AunqueElTokenEsteBienFirmado() throws Exception {
        estadoSesion = SesionValidador.Estado.REVOCADA;
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(401, llamar("/api/productos", "Bearer " + token(SECRETO, "ana", "VENDEDOR", 60_000), cadena).getStatus());
        assertNull(cadena.getRequest(), "no debe llegar al controlador");
    }

    @Test
    void siNoSePuedeVerificarLaSesionResponde503YNoDejaPasar() throws Exception {
        estadoSesion = SesionValidador.Estado.NO_VERIFICABLE;
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(503, llamar("/api/productos", "Bearer " + token(SECRETO, "ana", "VENDEDOR", 60_000), cadena).getStatus());
        assertNull(cadena.getRequest());
    }

    @Test
    void unTokenSinIdentificadorDeSesionSeRechaza() throws Exception {
        SecretKey clave = Keys.hmacShaKeyFor(SECRETO.getBytes(StandardCharsets.UTF_8));
        String sinSid = Jwts.builder().subject("ana").claim("rol", "ADMINISTRADOR")
                .expiration(new Date(System.currentTimeMillis() + 60_000)).signWith(clave).compact();
        MockFilterChain cadena = new MockFilterChain();
        assertEquals(401, llamar("/api/productos", "Bearer " + sinSid, cadena).getStatus());
        assertNull(cadena.getRequest());
    }

    @Test
    void elIdentificadorDeSesionQuedaDisponibleParaLosControladores() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/productos");
        req.addHeader("Authorization", "Bearer " + token(SECRETO, "ana", "VENDEDOR", 60_000));
        filtro.doFilter(req, new MockHttpServletResponse(), new MockFilterChain());
        assertEquals(SID, req.getAttribute("sesion.sid"));
    }
}
