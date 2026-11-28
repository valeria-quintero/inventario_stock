package com.inventario.inv.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/** Verifica la firma y vigencia de un access token JWT emitido por auth-service. */
@Component
public class TokenVerificador {

    /** Datos de la sesion que lleva el token. */
    public record Identidad(String usuario, String rol, String sid) {
    }

    private final SecretKey clave;

    public TokenVerificador(@Value("${app.jwt.secret}") String secreto) {
        this.clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
    }

    /** Vacio si el token esta mal firmado, vencido, o no trae un identificador de sesion (sid) valido. */
    public Optional<Identidad> verificar(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(clave).build().parseSignedClaims(token).getPayload();
            String sid = c.get("sid", String.class);
            if (c.getSubject() == null || sid == null) {
                return Optional.empty();
            }
            UUID.fromString(sid); // formato valido; evita colar texto arbitrario en URLs internas
            return Optional.of(new Identidad(c.getSubject(), c.get("rol", String.class), sid));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Extrae el token de una cabecera "Authorization: Bearer ...". */
    public static String deCabecera(String cabecera) {
        return cabecera != null && cabecera.startsWith("Bearer ") ? cabecera.substring(7) : null;
    }
}
