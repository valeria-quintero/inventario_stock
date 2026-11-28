package com.inventario.inv.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Valida en todas las rutas /api/** el access token emitido por auth-service: firma, vigencia y que su
 * sesion no haya sido revocada. Si auth-service no se puede consultar responde 503, nunca deja pasar.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final TokenVerificador verificador;
    private final SesionValidador validador;

    public JwtAuthFilter(TokenVerificador verificador, SesionValidador validador) {
        this.verificador = verificador;
        this.validador = validador;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Las peticiones CORS preflight no llevan credenciales; las responde el CorsFilter antes de llegar aqui.
        String token = TokenVerificador.deCabecera(request.getHeader("Authorization"));
        Optional<TokenVerificador.Identidad> id = token == null ? Optional.empty() : verificador.verificar(token);
        if (id.isEmpty()) {
            rechazar(response, HttpServletResponse.SC_UNAUTHORIZED, "Token invalido o ausente");
            return;
        }
        switch (validador.estado(id.get().sid())) {
            case REVOCADA -> {
                rechazar(response, HttpServletResponse.SC_UNAUTHORIZED, "Token invalido o ausente");
                return;
            }
            case NO_VERIFICABLE -> {
                rechazar(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "No se pudo verificar la sesion, intenta de nuevo");
                return;
            }
            default -> { /* ACTIVA */ }
        }
        request.setAttribute("sesion.usuario", id.get().usuario());
        request.setAttribute("sesion.rol", id.get().rol());
        request.setAttribute("sesion.sid", id.get().sid());
        chain.doFilter(request, response);
    }

    private void rechazar(HttpServletResponse response, int estado, String mensaje) throws IOException {
        response.setStatus(estado);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"mensaje\":\"" + mensaje + "\"}");
    }
}
