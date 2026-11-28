package com.inventario.auth;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** CU-01, sesiones persistentes y alta de usuarios: codigos HTTP del servicio de autenticacion. */
class AuthControllerTest {

    private static final String SECRETO = "un-secreto-de-prueba-con-mas-de-32-caracteres-ok";

    private AuthService servicio;
    private SesionService sesiones;
    private LimitadorIntentos limitador;
    private JwtService jwt;
    private AuthController controlador;
    private final UUID sid = UUID.randomUUID();

    @BeforeEach
    void preparar() {
        servicio = mock(AuthService.class);
        sesiones = mock(SesionService.class);
        limitador = new LimitadorIntentos();
        jwt = new JwtService(SECRETO, 1);
        controlador = new AuthController(servicio, jwt, sesiones, limitador, true);
        when(sesiones.activa(sid)).thenReturn(true);
    }

    private String bearer(Rol rol) {
        return "Bearer " + jwt.generar(new Usuario("ana", "hash", rol), sid);
    }

    private static Dtos.LoginResponse conRefresh() {
        return new Dtos.LoginResponse("tok", "ana", "ADMINISTRADOR", 900, "refresh-secreto", 604800);
    }

    private static MockHttpServletRequest web() {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.addHeader("X-Client", "web");
        return r;
    }

    // ---- POST /auth/login
    @Test
    void loginMovilDevuelveElRefreshTokenEnElCuerpoYNoPoneCookie() {
        when(servicio.login(eq("ana"), eq("secreta1"), any())).thenReturn(Optional.of(conRefresh()));
        var res = new MockHttpServletResponse();

        ResponseEntity<?> r = controlador.login(new Dtos.LoginRequest("ana", "secreta1"), new MockHttpServletRequest(), res);

        assertEquals(200, r.getStatusCode().value());
        assertEquals("refresh-secreto", ((Dtos.LoginResponse) r.getBody()).refreshToken());
        assertNull(res.getHeader("Set-Cookie"));
    }

    @Test
    void loginWebGuardaElRefreshEnCookieHttpOnlySecureSameSiteYLoQuitaDelCuerpo() {
        when(servicio.login(eq("ana"), eq("secreta1"), any())).thenReturn(Optional.of(conRefresh()));
        var res = new MockHttpServletResponse();

        ResponseEntity<?> r = controlador.login(new Dtos.LoginRequest("ana", "secreta1"), web(), res);

        assertEquals(200, r.getStatusCode().value());
        assertNull(((Dtos.LoginResponse) r.getBody()).refreshToken(), "el JavaScript no debe ver el refresh token");
        String cookie = res.getHeader("Set-Cookie");
        assertNotNull(cookie);
        assertTrue(cookie.startsWith("refresh_token=refresh-secreto"));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=Strict"));
        assertTrue(cookie.contains("Path=/api/auth"));
        assertEquals("no-store", res.getHeader("Cache-Control"));
    }

    @Test
    void loginIncorrectoDevuelve401ConMensaje() {
        when(servicio.login(anyString(), anyString(), any())).thenReturn(Optional.empty());

        ResponseEntity<?> r = controlador.login(new Dtos.LoginRequest("ana", "mala"), new MockHttpServletRequest(), new MockHttpServletResponse());

        assertEquals(401, r.getStatusCode().value());
        assertEquals("Usuario o contrasena incorrectos", ((Dtos.ErrorResponse) r.getBody()).mensaje());
    }

    @Test
    void tras5FallosElUsuarioQuedaBloqueadoConRetryAfter() {
        when(servicio.login(anyString(), anyString(), any())).thenReturn(Optional.empty());
        for (int i = 0; i < LimitadorIntentos.MAX_FALLOS; i++) {
            controlador.login(new Dtos.LoginRequest("ana", "mala"), new MockHttpServletRequest(), new MockHttpServletResponse());
        }
        ResponseEntity<?> r = controlador.login(new Dtos.LoginRequest("ana", "mala"), new MockHttpServletRequest(), new MockHttpServletResponse());
        assertEquals(429, r.getStatusCode().value());
        assertNotNull(r.getHeaders().getFirst("Retry-After"));
        // Con la clave correcta tampoco entra mientras dura el bloqueo.
        when(servicio.login(eq("ana"), eq("buena1"), any())).thenReturn(Optional.of(conRefresh()));
        assertEquals(429, controlador.login(new Dtos.LoginRequest("ana", "buena1"), new MockHttpServletRequest(), new MockHttpServletResponse())
                .getStatusCode().value());
    }

    // ---- POST /auth/refresh
    @Test
    void refreshMovilUsaElTokenDelCuerpo() {
        when(servicio.refrescar("viejo")).thenReturn(Optional.of(conRefresh()));
        ResponseEntity<?> r = controlador.refresh(new Dtos.RefreshRequest("viejo"), new MockHttpServletRequest(), new MockHttpServletResponse());
        assertEquals(200, r.getStatusCode().value());
        assertEquals("refresh-secreto", ((Dtos.LoginResponse) r.getBody()).refreshToken());
    }

    @Test
    void refreshWebLeeLaCookieYRotaLaCookie() {
        when(servicio.refrescar("de-la-cookie")).thenReturn(Optional.of(conRefresh()));
        var req = web();
        req.setCookies(new Cookie("refresh_token", "de-la-cookie"));
        var res = new MockHttpServletResponse();

        ResponseEntity<?> r = controlador.refresh(null, req, res);

        assertEquals(200, r.getStatusCode().value());
        assertTrue(res.getHeader("Set-Cookie").contains("refresh_token=refresh-secreto"));
    }

    @Test
    void refreshWebIgnoraLaCookieSiFaltaLaCabeceraXClient() {
        var req = new MockHttpServletRequest(); // sin X-Client: peticion "simple" (posible CSRF)
        req.setCookies(new Cookie("refresh_token", "de-la-cookie"));
        ResponseEntity<?> r = controlador.refresh(null, req, new MockHttpServletResponse());
        assertEquals(401, r.getStatusCode().value());
        verify(servicio, never()).refrescar(anyString());
    }

    @Test
    void refreshInvalidoDa401YBorraLaCookieWeb() {
        when(servicio.refrescar(anyString())).thenReturn(Optional.empty());
        var req = web();
        req.setCookies(new Cookie("refresh_token", "revocado"));
        var res = new MockHttpServletResponse();

        assertEquals(401, controlador.refresh(null, req, res).getStatusCode().value());
        assertTrue(res.getHeader("Set-Cookie").contains("Max-Age=0"));
    }

    // ---- POST /auth/logout
    @Test
    void logoutRevocaLaSesionDelAccessTokenYElRefreshYLimpiaLaCookie() {
        var req = web();
        req.setCookies(new Cookie("refresh_token", "r1"));
        var res = new MockHttpServletResponse();

        ResponseEntity<Void> r = controlador.logout(bearer(Rol.VENDEDOR), null, req, res);

        assertEquals(204, r.getStatusCode().value());
        verify(sesiones).revocar(sid);
        verify(sesiones).revocarPorRefresh("r1");
        assertTrue(res.getHeader("Set-Cookie").contains("Max-Age=0"));
    }

    @Test
    void logoutSinAccessTokenVigentePeroConRefreshTambienCierraLaSesion() {
        controlador.logout(null, new Dtos.RefreshRequest("r2"), new MockHttpServletRequest(), new MockHttpServletResponse());
        verify(sesiones).revocarPorRefresh("r2");
        verify(sesiones, never()).revocar(any());
    }

    // ---- GET /auth/me
    @Test
    void meDevuelveUsuarioYRolDelToken() {
        ResponseEntity<?> r = controlador.me(bearer(Rol.VENDEDOR));
        assertEquals(200, r.getStatusCode().value());
        var cuerpo = (Dtos.UsuarioResponse) r.getBody();
        assertEquals("ana", cuerpo.usuario());
        assertEquals("VENDEDOR", cuerpo.rol());
    }

    @Test
    void meSinTokenOConTokenInvalidoDa401() {
        assertEquals(401, controlador.me(null).getStatusCode().value());
        assertEquals(401, controlador.me("Bearer basura").getStatusCode().value());
        assertEquals(401, controlador.me(jwt.generar(new Usuario("ana", "h", Rol.VENDEDOR), sid)).getStatusCode().value(), "sin prefijo Bearer");
    }

    @Test
    void meConTokenDeOtraClaveDa401() {
        String ajeno = new JwtService("otro-secreto-distinto-de-mas-de-32-caracteres!!", 1)
                .generar(new Usuario("ana", "h", Rol.ADMINISTRADOR), sid);
        assertEquals(401, controlador.me("Bearer " + ajeno).getStatusCode().value());
    }

    @Test
    void unTokenFirmadoCorrectamentePeroDeUnaSesionRevocadaDa401() {
        when(sesiones.activa(sid)).thenReturn(false);
        assertEquals(401, controlador.me(bearer(Rol.ADMINISTRADOR)).getStatusCode().value());
    }

    // ---- sesiones
    @Test
    void soloElAdministradorVeLasSesionesDeTodos() {
        assertEquals(403, controlador.listar(bearer(Rol.VENDEDOR), true).getStatusCode().value());
        when(sesiones.listarTodas()).thenReturn(List.of());
        assertEquals(200, controlador.listar(bearer(Rol.ADMINISTRADOR), true).getStatusCode().value());
    }

    @Test
    void unVendedorNoPuedeRevocarLaSesionDeOtroUsuario() {
        UUID ajena = UUID.randomUUID();
        var sesionAjena = new SesionUsuario(ajena, usuarioConId("pedro"), "h", Instant.now(), Instant.now().plusSeconds(60), null);
        when(sesiones.buscar(ajena)).thenReturn(Optional.of(sesionAjena));

        assertEquals(403, controlador.revocar(bearer(Rol.VENDEDOR), ajena.toString()).getStatusCode().value());
        verify(sesiones, never()).revocar(ajena);
    }

    @Test
    void unAdministradorPuedeRevocarCualquierSesion() {
        UUID ajena = UUID.randomUUID();
        var sesionAjena = new SesionUsuario(ajena, usuarioConId("pedro"), "h", Instant.now(), Instant.now().plusSeconds(60), null);
        when(sesiones.buscar(ajena)).thenReturn(Optional.of(sesionAjena));

        assertEquals(204, controlador.revocar(bearer(Rol.ADMINISTRADOR), ajena.toString()).getStatusCode().value());
        verify(sesiones).revocar(ajena);
    }

    private static Usuario usuarioConId(String nombre) {
        return new Usuario(nombre, "h", Rol.VENDEDOR);
    }

    // ---- POST /auth/usuarios
    @Test
    void soloUnAdministradorPuedeCrearUsuarios() {
        var req = new Dtos.RegistroRequest("nuevo", "secreta1", Rol.VENDEDOR);
        assertEquals(401, controlador.registrar(null, req).getStatusCode().value());
        assertEquals(403, controlador.registrar(bearer(Rol.VENDEDOR), req).getStatusCode().value());
        verify(servicio, never()).crear(anyString(), anyString(), any());
    }

    @Test
    void administradorCreaUsuarioYDevuelve201SinExponerLaContrasena() {
        when(servicio.crear("nuevo", "secreta1", Rol.VENDEDOR)).thenReturn(new Usuario("nuevo", "$2a$hash", Rol.VENDEDOR));

        ResponseEntity<?> r = controlador.registrar(bearer(Rol.ADMINISTRADOR), new Dtos.RegistroRequest("nuevo", "secreta1", Rol.VENDEDOR));

        assertEquals(201, r.getStatusCode().value());
        var cuerpo = (Dtos.UsuarioResponse) r.getBody();
        assertEquals("nuevo", cuerpo.usuario());
        assertFalse(cuerpo.toString().contains("hash"), "la respuesta no debe incluir el hash");
    }

    @Test
    void usuarioDuplicadoDa409() {
        when(servicio.crear(eq("ana"), anyString(), any())).thenThrow(new IllegalStateException("El usuario ya existe"));
        ResponseEntity<?> r = controlador.registrar(bearer(Rol.ADMINISTRADOR), new Dtos.RegistroRequest("ana", "secreta1", Rol.VENDEDOR));
        assertEquals(409, r.getStatusCode().value());
        assertEquals("El usuario ya existe", ((Dtos.ErrorResponse) r.getBody()).mensaje());
    }
}
