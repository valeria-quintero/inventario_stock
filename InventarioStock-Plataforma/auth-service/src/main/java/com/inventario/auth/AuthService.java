package com.inventario.auth;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    private final UsuarioRepository usuarios;
    private final JwtService jwt;
    private final SesionService sesiones;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(UsuarioRepository usuarios, JwtService jwt, SesionService sesiones) {
        this.usuarios = usuarios;
        this.jwt = jwt;
        this.sesiones = sesiones;
    }

    public Optional<Dtos.LoginResponse> login(String nombre, String password) {
        return login(nombre, password, null);
    }

    /** Valida credenciales y abre una sesion nueva (access token + refresh token). */
    public Optional<Dtos.LoginResponse> login(String nombre, String password, String dispositivo) {
        return usuarios.findByNombreUsuario(nombre)
                .filter(u -> encoder.matches(password, u.getContrasenaHash()))
                .map(u -> {
                    SesionService.Emitida e = sesiones.iniciar(u, dispositivo);
                    return respuesta(u, e.sesion().getId(), e.refreshToken());
                });
    }

    /** Canjea el refresh token: devuelve un access token nuevo y el refresh token rotado. */
    public Optional<Dtos.LoginResponse> refrescar(String refreshToken) {
        return sesiones.rotar(refreshToken)
                .map(r -> respuesta(r.usuario(), r.sesion().getId(), r.refreshToken()));
    }

    private Dtos.LoginResponse respuesta(Usuario u, UUID sid, String refresh) {
        return new Dtos.LoginResponse(jwt.generar(u, sid), u.getNombreUsuario(), u.getRol().name(),
                jwt.segundosDeVigencia(), refresh, sesiones.segundosRefresh());
    }

    public Usuario crear(String nombre, String password, Rol rol) {
        if (usuarios.existsByNombreUsuario(nombre)) {
            throw new IllegalStateException("El usuario ya existe");
        }
        return usuarios.save(new Usuario(nombre, encoder.encode(password), rol == null ? Rol.VENDEDOR : rol));
    }
}
