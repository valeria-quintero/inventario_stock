package com.inventario.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Autenticacion. Se publica como /api/auth/** (y por compatibilidad como /auth/**).
 *
 * Dos tipos de cliente:
 *  - Web (cabecera X-Client: web): el refresh token viaja SOLO en una cookie HttpOnly + Secure + SameSite=Strict
 *    con ruta /api/auth; el JavaScript de la pagina nunca lo ve.
 *  - Movil u otros: el refresh token viaja en el cuerpo JSON y el cliente lo guarda cifrado.
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    static final String COOKIE = "refresh_token";
    static final String RUTA_COOKIE = "/api/auth";

    private final AuthService servicio;
    private final JwtService jwt;
    private final SesionService sesiones;
    private final LimitadorIntentos limitador;
    private final boolean cookieSegura;

    public AuthController(AuthService servicio, JwtService jwt, SesionService sesiones, LimitadorIntentos limitador,
                          @Value("${app.sesion.cookie-secure}") boolean cookieSegura) {
        this.servicio = servicio;
        this.jwt = jwt;
        this.sesiones = sesiones;
        this.limitador = limitador;
        this.cookieSegura = cookieSegura;
    }

    /** CU-01: iniciar sesion. */
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody Dtos.LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        long espera = limitador.segundosBloqueado(req.usuario());
        if (espera > 0) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(espera))
                    .body(new Dtos.ErrorResponse("Demasiados intentos. Espera " + espera + " segundos"));
        }
        Optional<Dtos.LoginResponse> r = servicio.login(req.usuario(), req.password(), dispositivo(http));
        if (r.isEmpty()) {
            limitador.fallo(req.usuario());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Usuario o contrasena incorrectos"));
        }
        limitador.exito(req.usuario());
        return responder(r.get(), http, res);
    }

    /** Renueva la sesion: canjea el refresh token (cookie en web, cuerpo en movil) y lo rota. */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@RequestBody(required = false) Dtos.RefreshRequest req, HttpServletRequest http,
                                     HttpServletResponse res) {
        String refresh = refreshDe(req, http);
        Optional<Dtos.LoginResponse> r = refresh == null ? Optional.empty() : servicio.refrescar(refresh);
        if (r.isEmpty()) {
            if (esWeb(http)) borrarCookie(res);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Sesion no valida o revocada"));
        }
        return responder(r.get(), http, res);
    }

    /** Cierra la sesion actual (revoca access y refresh token). Siempre responde 204 y limpia la cookie. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = "Authorization", required = false) String cabecera,
                                       @RequestBody(required = false) Dtos.RefreshRequest req,
                                       HttpServletRequest http, HttpServletResponse res) {
        Claims claims = claims(cabecera);
        if (claims != null && JwtService.sid(claims) != null) {
            sesiones.revocar(JwtService.sid(claims));
        }
        String refresh = refreshDe(req, http);
        if (refresh != null) {
            sesiones.revocarPorRefresh(refresh);
        }
        if (esWeb(http)) borrarCookie(res);
        return ResponseEntity.noContent().build();
    }

    /** Devuelve los datos de la sesion actual a partir del token. */
    @GetMapping("/me")
    public ResponseEntity<?> me(@RequestHeader(value = "Authorization", required = false) String cabecera) {
        Claims claims = claimsActivos(cabecera);
        if (claims == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Token invalido"));
        }
        return ResponseEntity.ok(new Dtos.UsuarioResponse(null, claims.getSubject(), claims.get("rol", String.class)));
    }

    /** Sesiones abiertas: las propias; el administrador ve las de todos con ?todas=true. */
    @GetMapping("/sesiones")
    public ResponseEntity<?> listar(@RequestHeader(value = "Authorization", required = false) String cabecera,
                                    @RequestParam(defaultValue = "false") boolean todas) {
        Claims claims = claimsActivos(cabecera);
        if (claims == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Token invalido"));
        }
        UUID actual = JwtService.sid(claims);
        List<SesionUsuario> lista;
        if (todas) {
            if (!esAdmin(claims)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new Dtos.ErrorResponse("Requiere rol ADMINISTRADOR"));
            }
            lista = sesiones.listarTodas();
        } else {
            lista = sesiones.buscar(actual).map(s -> sesiones.listarDe(s.getUsuarioId())).orElse(List.of());
        }
        return ResponseEntity.ok(lista.stream().map(s -> new Dtos.SesionInfo(s.getId().toString(), s.getUsuario(), s.getRol(),
                s.getCreada(), s.getUltimoUso(), s.getExpira(), s.getDispositivo(), s.getId().equals(actual))).toList());
    }

    /** Revoca una sesion: la propia o, siendo administrador, cualquiera. */
    @DeleteMapping("/sesiones/{id}")
    public ResponseEntity<?> revocar(@RequestHeader(value = "Authorization", required = false) String cabecera,
                                     @PathVariable String id) {
        Claims claims = claimsActivos(cabecera);
        if (claims == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Token invalido"));
        }
        UUID sid;
        try {
            sid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new Dtos.ErrorResponse("Identificador invalido"));
        }
        Optional<SesionUsuario> objetivo = sesiones.buscar(sid);
        if (objetivo.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Dtos.ErrorResponse("Sesion no encontrada"));
        }
        if (!esAdmin(claims) && !objetivo.get().getUsuario().equals(claims.getSubject())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new Dtos.ErrorResponse("Solo puedes cerrar tus propias sesiones"));
        }
        sesiones.revocar(sid);
        return ResponseEntity.noContent().build();
    }

    /** Alta de usuarios: solo administradores. */
    @PostMapping("/usuarios")
    public ResponseEntity<?> registrar(@RequestHeader(value = "Authorization", required = false) String cabecera,
                                       @Valid @RequestBody(required = false) Dtos.RegistroRequest req) {
        // Primero se autentica y autoriza; solo despues se mira el cuerpo (un anonimo siempre recibe 401).
        Claims claims = claimsActivos(cabecera);
        if (claims == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Token invalido"));
        }
        if (!esAdmin(claims)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new Dtos.ErrorResponse("Requiere rol ADMINISTRADOR"));
        }
        if (req == null) {
            return ResponseEntity.badRequest().body(new Dtos.ErrorResponse("Datos invalidos"));
        }
        try {
            Usuario u = servicio.crear(req.usuario(), req.password(), req.rol());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new Dtos.UsuarioResponse(u.getId(), u.getNombreUsuario(), u.getRol().name()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new Dtos.ErrorResponse(e.getMessage()));
        }
    }

    /** Cierra todas las sesiones de un usuario (administrador). */
    @DeleteMapping("/usuarios/{id}/sesiones")
    public ResponseEntity<?> revocarDeUsuario(@RequestHeader(value = "Authorization", required = false) String cabecera,
                                              @PathVariable Long id) {
        Claims claims = claimsActivos(cabecera);
        if (claims == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Dtos.ErrorResponse("Token invalido"));
        }
        if (!esAdmin(claims)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new Dtos.ErrorResponse("Requiere rol ADMINISTRADOR"));
        }
        return ResponseEntity.ok(java.util.Map.of("revocadas", sesiones.revocarTodasDe(id)));
    }

    // ---------------------------------------------------------------- utilidades

    private ResponseEntity<?> responder(Dtos.LoginResponse r, HttpServletRequest http, HttpServletResponse res) {
        if (esWeb(http)) {
            ResponseCookie cookie = ResponseCookie.from(COOKIE, r.refreshToken())
                    .httpOnly(true).secure(cookieSegura).sameSite("Strict")
                    .path(RUTA_COOKIE).maxAge(Duration.ofSeconds(r.refreshExpiraEnSegundos())).build();
            res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
            res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return ResponseEntity.ok(r.sinRefresh());
        }
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return ResponseEntity.ok(r);
    }

    private void borrarCookie(HttpServletResponse res) {
        ResponseCookie vacia = ResponseCookie.from(COOKIE, "")
                .httpOnly(true).secure(cookieSegura).sameSite("Strict").path(RUTA_COOKIE).maxAge(0).build();
        res.addHeader(HttpHeaders.SET_COOKIE, vacia.toString());
    }

    /** El web exige X-Client: web: obliga a una peticion "no simple" y complementa a SameSite contra CSRF. */
    private static boolean esWeb(HttpServletRequest http) {
        return "web".equalsIgnoreCase(http.getHeader("X-Client"));
    }

    private static String refreshDe(Dtos.RefreshRequest req, HttpServletRequest http) {
        if (esWeb(http)) {
            if (http.getCookies() != null) {
                for (Cookie c : http.getCookies()) {
                    if (COOKIE.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                        return c.getValue();
                    }
                }
            }
            return null;
        }
        return req == null ? null : req.refreshToken();
    }

    private static String dispositivo(HttpServletRequest http) {
        String d = http.getHeader("X-Device");
        if (d == null || d.isBlank()) {
            d = http.getHeader("User-Agent");
        }
        return d;
    }

    private static boolean esAdmin(Claims claims) {
        return Rol.ADMINISTRADOR.name().equals(claims.get("rol", String.class));
    }

    private Claims claims(String cabecera) {
        if (cabecera == null || !cabecera.startsWith("Bearer ")) {
            return null;
        }
        try {
            return jwt.validar(cabecera.substring(7));
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    /** Token valido Y sesion no revocada. */
    private Claims claimsActivos(String cabecera) {
        Claims claims = claims(cabecera);
        if (claims == null) return null;
        UUID sid = JwtService.sid(claims);
        return sesiones.activa(sid) ? claims : null;
    }
}
