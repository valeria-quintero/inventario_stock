package com.inventario.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Sesiones persistentes: rotacion del refresh token, deteccion de reutilizacion y revocacion. */
class SesionServiceTest {

    private SesionRepository repo;
    private UsuarioRepository usuarios;
    private RevocacionNotifier notificador;
    private SesionService servicio;
    private Usuario ana;

    /** Repositorio en memoria sobre el mock: guarda lo que se persiste y lo busca por hash. */
    private final Map<UUID, SesionUsuario> tabla = new HashMap<>();

    @BeforeEach
    void preparar() {
        repo = mock(SesionRepository.class);
        usuarios = mock(UsuarioRepository.class);
        notificador = mock(RevocacionNotifier.class);
        servicio = new SesionService(repo, usuarios, notificador, 7);
        ana = mock(Usuario.class);
        when(ana.getId()).thenReturn(1L);
        when(ana.getNombreUsuario()).thenReturn("ana");
        when(ana.getRol()).thenReturn(Rol.VENDEDOR);
        when(usuarios.findById(1L)).thenReturn(Optional.of(ana));

        when(repo.save(any(SesionUsuario.class))).thenAnswer(i -> {
            SesionUsuario s = i.getArgument(0);
            tabla.put(s.getId(), s);
            return s;
        });
        when(repo.findById(any(UUID.class))).thenAnswer(i -> Optional.ofNullable(tabla.get(i.<UUID>getArgument(0))));
        when(repo.findByRefreshHash(any())).thenAnswer(i ->
                tabla.values().stream().filter(s -> s.getRefreshHash().equals(i.getArgument(0))).findFirst());
        when(repo.findByAnteriorHash(any())).thenAnswer(i ->
                tabla.values().stream().filter(s -> i.getArgument(0).equals(s.getAnteriorHash())).findFirst());
    }

    @Test
    void elRefreshTokenSeGuardaSoloComoHash() {
        var e = servicio.iniciar(ana, "Pixel");
        assertNotEquals(e.refreshToken(), e.sesion().getRefreshHash());
        assertEquals(64, e.sesion().getRefreshHash().length(), "SHA-256 en hexadecimal");
        assertEquals(SesionService.hash(e.refreshToken()), e.sesion().getRefreshHash());
    }

    @Test
    void dosSesionesTienenRefreshTokensDistintos() {
        assertNotEquals(servicio.iniciar(ana, null).refreshToken(), servicio.iniciar(ana, null).refreshToken());
    }

    @Test
    void rotarEntregaUnTokenNuevoYElAnteriorYaNoSirve() {
        var e = servicio.iniciar(ana, null);
        var r = servicio.rotar(e.refreshToken());

        assertTrue(r.isPresent());
        assertNotEquals(e.refreshToken(), r.get().refreshToken());
        assertEquals(e.sesion().getId(), r.get().sesion().getId(), "la sesion es la misma");
        assertTrue(servicio.rotar(r.get().refreshToken()).isPresent(), "el nuevo funciona");
    }

    @Test
    void elTokenAnteriorDentroDeLaGraciaSePuedeReintentar() {
        var e = servicio.iniciar(ana, null);
        var primera = servicio.rotar(e.refreshToken()).orElseThrow();
        // La respuesta se perdio: el cliente reintenta con el token viejo al instante.
        var reintento = servicio.rotar(e.refreshToken());
        assertTrue(reintento.isPresent());
        assertNotEquals(primera.refreshToken(), reintento.get().refreshToken());
        assertFalse(e.sesion().isRevocada());
    }

    @Test
    void elTokenAnteriorFueraDeLaGraciaRevocaLaSesionYAvisa() {
        var e = servicio.iniciar(ana, null);
        String viejo = e.refreshToken();
        servicio.rotar(viejo).orElseThrow();
        SesionUsuario s = tabla.get(e.sesion().getId());
        // La rotacion ocurrio hace 2 minutos: ya no es un reintento legitimo.
        ReflectionTestUtils.setField(s, "rotadaEn", Instant.now().minusSeconds(120));

        assertTrue(servicio.rotar(viejo).isEmpty());

        assertTrue(s.isRevocada(), "reutilizacion = posible robo: se cierra la sesion");
        verify(notificador).revocada(s.getId());
    }

    @Test
    void unRefreshInexistenteOVacioNoSirve() {
        assertTrue(servicio.rotar("no-existe").isEmpty());
        assertTrue(servicio.rotar("").isEmpty());
        assertTrue(servicio.rotar(null).isEmpty());
    }

    @Test
    void unaSesionRevocadaNoPuedeRotar() {
        var e = servicio.iniciar(ana, null);
        servicio.revocar(e.sesion().getId());
        assertTrue(servicio.rotar(e.refreshToken()).isEmpty());
    }

    @Test
    void revocarMarcaLaSesionYNotificaAInventario() {
        var e = servicio.iniciar(ana, null);
        assertTrue(servicio.activa(e.sesion().getId()));

        servicio.revocar(e.sesion().getId());

        assertFalse(servicio.activa(e.sesion().getId()));
        verify(notificador).revocada(e.sesion().getId());
    }

    @Test
    void revocarPorRefreshCierraLaSesion() {
        var e = servicio.iniciar(ana, null);
        assertTrue(servicio.revocarPorRefresh(e.refreshToken()));
        assertFalse(servicio.activa(e.sesion().getId()));
        assertFalse(servicio.revocarPorRefresh("desconocido"));
    }

    @Test
    void unUsuarioEliminadoNoPuedeRenovarLaSesion() {
        var e = servicio.iniciar(ana, null);
        when(usuarios.findById(1L)).thenReturn(Optional.empty());
        assertTrue(servicio.rotar(e.refreshToken()).isEmpty());
        assertFalse(servicio.activa(e.sesion().getId()));
    }

    @Test
    void unaSesionVencidaNoEstaActivaYNoRota() {
        var e = servicio.iniciar(ana, null);
        SesionUsuario vencida = new SesionUsuario(e.sesion().getId(), ana, e.sesion().getRefreshHash(),
                Instant.now().minusSeconds(100), Instant.now().minusSeconds(1), null);
        tabla.put(vencida.getId(), vencida);
        assertFalse(servicio.activa(vencida.getId()));
        assertTrue(servicio.rotar(e.refreshToken()).isEmpty());
    }

    @Test
    void elDispositivoSeRecortaA200Caracteres() {
        var e = servicio.iniciar(ana, "x".repeat(500));
        assertEquals(200, e.sesion().getDispositivo().length());
    }
}
