package com.inventario.auth;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String SECRETO = "un-secreto-de-prueba-con-mas-de-32-caracteres-ok";
    private static final java.util.UUID SID = java.util.UUID.randomUUID();

    @Test
    void tokenGeneradoSeValidaYContieneRol() {
        JwtService jwt = new JwtService(SECRETO, 1);
        String token = jwt.generar(new Usuario("ana", "hash", Rol.VENDEDOR), SID);
        var claims = jwt.validar(token);
        assertEquals("ana", claims.getSubject());
        assertEquals("VENDEDOR", claims.get("rol", String.class));
    }

    @Test
    void tokenFirmadoConOtraClaveSeRechaza() {
        String token = new JwtService(SECRETO, 1).generar(new Usuario("ana", "hash", Rol.VENDEDOR), SID);
        JwtService otro = new JwtService("otro-secreto-distinto-de-mas-de-32-caracteres!!", 1);
        assertThrows(JwtException.class, () -> otro.validar(token));
    }

    @Test
    void laVigenciaSeExpresaEnSegundos() {
        assertEquals(15 * 60, new JwtService(SECRETO, 15).segundosDeVigencia());
    }

    @Test
    void elTokenLlevaElIdentificadorDeSesion() {
        JwtService jwt = new JwtService(SECRETO, 1);
        var claims = jwt.validar(jwt.generar(new Usuario("ana", "hash", Rol.VENDEDOR), SID));
        assertEquals(SID, JwtService.sid(claims));
    }

    @Test
    void tokenVencidoSeRechaza() {
        JwtService instantaneo = new JwtService(SECRETO, 0);
        String token = instantaneo.generar(new Usuario("ana", "hash", Rol.ADMINISTRADOR), SID);
        assertThrows(JwtException.class, () -> instantaneo.validar(token));
    }

    @Test
    void tokenAlteradoSeRechaza() {
        JwtService jwt = new JwtService(SECRETO, 1);
        String token = jwt.generar(new Usuario("ana", "hash", Rol.VENDEDOR), SID);
        String[] partes = token.split("\\.");
        String alterado = partes[0] + "." + partes[1] + "x." + partes[2];
        assertThrows(JwtException.class, () -> jwt.validar(alterado));
    }

    @Test
    void elTokenNoContieneLaContrasena() {
        JwtService jwt = new JwtService(SECRETO, 1);
        String token = jwt.generar(new Usuario("ana", "HASH-SECRETO", Rol.VENDEDOR), SID);
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertFalse(payload.contains("HASH-SECRETO"));
    }
}
