package com.inventario.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class Dtos {
    private Dtos() {
    }

    public record LoginRequest(@NotBlank String usuario, @NotBlank String password) {
    }

    /**
     * token = access token (corto). refreshToken solo viaja en el cuerpo para clientes moviles; el
     * cliente web lo recibe en una cookie HttpOnly y aqui va null.
     */
    public record LoginResponse(String token, String usuario, String rol, long expiraEnSegundos,
                                String refreshToken, long refreshExpiraEnSegundos) {

        public LoginResponse(String token, String usuario, String rol, long expiraEnSegundos) {
            this(token, usuario, rol, expiraEnSegundos, null, 0);
        }

        public LoginResponse sinRefresh() {
            return new LoginResponse(token, usuario, rol, expiraEnSegundos, null, 0);
        }
    }

    /** Cuerpo opcional de /auth/refresh y /auth/logout (el web usa la cookie). */
    public record RefreshRequest(@Size(max = 200) String refreshToken) {
    }

    public record RegistroRequest(@NotBlank @Size(max = 50) String usuario,
                                  @NotBlank @Size(min = 6, max = 100) String password,
                                  Rol rol) {
    }

    public record UsuarioResponse(Long id, String usuario, String rol) {
    }

    public record SesionInfo(String id, String usuario, String rol, Instant creada, Instant ultimoUso,
                             Instant expira, String dispositivo, boolean actual) {
    }

    public record ErrorResponse(String mensaje) {
    }
}
