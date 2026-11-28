package com.inventario.auth;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private final UsuarioRepository repo = mock(UsuarioRepository.class);
    private final JwtService jwt = new JwtService("un-secreto-de-prueba-con-mas-de-32-caracteres-ok", 1);
    private final SesionService sesiones = mock(SesionService.class);
    private final AuthService servicio = new AuthService(repo, jwt, sesiones);

    {
        when(sesiones.iniciar(any(), any())).thenAnswer(i -> new SesionService.Emitida(
                new SesionUsuario(java.util.UUID.randomUUID(), i.getArgument(0), "h", java.time.Instant.now(),
                        java.time.Instant.now().plusSeconds(60), null), "refresh-en-claro"));
        when(sesiones.segundosRefresh()).thenReturn(604800L);
    }

    @Test
    void loginCorrectoDevuelveToken() {
        when(repo.existsByNombreUsuario("ana")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        Usuario creado = servicio.crear("ana", "secreta1", Rol.ADMINISTRADOR);
        when(repo.findByNombreUsuario("ana")).thenReturn(Optional.of(creado));

        var respuesta = servicio.login("ana", "secreta1");
        assertTrue(respuesta.isPresent());
        assertEquals("ADMINISTRADOR", respuesta.get().rol());
    }

    @Test
    void loginConContrasenaIncorrectaFalla() {
        when(repo.existsByNombreUsuario("ana")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        Usuario creado = servicio.crear("ana", "secreta1", Rol.VENDEDOR);
        when(repo.findByNombreUsuario("ana")).thenReturn(Optional.of(creado));

        assertTrue(servicio.login("ana", "otra").isEmpty());
    }

    @Test
    void contrasenaSeGuardaCifrada() {
        when(repo.existsByNombreUsuario("bob")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        servicio.crear("bob", "secreta1", Rol.VENDEDOR);
        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(repo).save(captor.capture());
        assertNotEquals("secreta1", captor.getValue().getContrasenaHash());
    }

    @Test
    void noPermiteUsuarioDuplicado() {
        when(repo.existsByNombreUsuario("ana")).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> servicio.crear("ana", "secreta1", Rol.VENDEDOR));
    }

    @Test
    void usuarioInexistenteNoPuedeEntrar() {
        when(repo.findByNombreUsuario("nadie")).thenReturn(Optional.empty());
        assertTrue(servicio.login("nadie", "x").isEmpty());
    }

    @Test
    void sinRolSeCreaComoVendedor() {
        when(repo.existsByNombreUsuario("sin-rol")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        assertEquals(Rol.VENDEDOR, servicio.crear("sin-rol", "secreta1", null).getRol());
    }

    @Test
    void elHashEsBcryptYDosUsuariosConLaMismaContrasenaTienenHashDistinto() {
        when(repo.existsByNombreUsuario(anyString())).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        String h1 = servicio.crear("u1", "misma-clave", Rol.VENDEDOR).getContrasenaHash();
        String h2 = servicio.crear("u2", "misma-clave", Rol.VENDEDOR).getContrasenaHash();
        assertTrue(h1.startsWith("$2"), "formato BCrypt");
        assertNotEquals(h1, h2, "cada hash lleva su propia sal");
    }

    @Test
    void laContrasenaEsSensibleAMayusculas() {
        when(repo.existsByNombreUsuario("ana")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        Usuario creado = servicio.crear("ana", "Secreta1", Rol.VENDEDOR);
        when(repo.findByNombreUsuario("ana")).thenReturn(Optional.of(creado));
        assertTrue(servicio.login("ana", "secreta1").isEmpty());
        assertTrue(servicio.login("ana", "Secreta1").isPresent());
    }

    @Test
    void elLoginDevuelveLaVigenciaDelToken() {
        when(repo.existsByNombreUsuario("ana")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        Usuario creado = servicio.crear("ana", "secreta1", Rol.ADMINISTRADOR);
        when(repo.findByNombreUsuario("ana")).thenReturn(Optional.of(creado));
        assertEquals(60, servicio.login("ana", "secreta1").get().expiraEnSegundos());
    }

    @Test
    void elLoginEntregaUnRefreshTokenYLaVigenciaDeLaSesion() {
        when(repo.existsByNombreUsuario("ana")).thenReturn(false);
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        Usuario creado = servicio.crear("ana", "secreta1", Rol.VENDEDOR);
        when(repo.findByNombreUsuario("ana")).thenReturn(Optional.of(creado));
        var r = servicio.login("ana", "secreta1", "Pixel 8").get();
        assertEquals("refresh-en-claro", r.refreshToken());
        assertEquals(604800L, r.refreshExpiraEnSegundos());
        verify(sesiones).iniciar(creado, "Pixel 8");
    }

    @Test
    void unLoginFallidoNoCreaSesion() {
        when(repo.findByNombreUsuario("nadie")).thenReturn(Optional.empty());
        servicio.login("nadie", "x");
        verify(sesiones, never()).iniciar(any(), any());
    }

    @Test
    void refrescarConTokenInvalidoNoDevuelveNada() {
        when(sesiones.rotar("malo")).thenReturn(Optional.empty());
        assertTrue(servicio.refrescar("malo").isEmpty());
    }
}
