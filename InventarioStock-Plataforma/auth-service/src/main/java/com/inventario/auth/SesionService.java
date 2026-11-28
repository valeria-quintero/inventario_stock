package com.inventario.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Sesiones persistentes: alta, rotacion del refresh token, consulta y revocacion. */
@Service
public class SesionService {

    /** Tolerancia para reintentos legitimos cuando la respuesta de una rotacion se perdio en la red. */
    static final Duration GRACIA_REUTILIZACION = Duration.ofSeconds(30);

    public record Emitida(SesionUsuario sesion, String refreshToken) {
    }

    public record Rotada(SesionUsuario sesion, Usuario usuario, String refreshToken) {
    }

    private final SesionRepository sesiones;
    private final UsuarioRepository usuarios;
    private final RevocacionNotifier notificador;
    private final Duration vigenciaRefresh;
    private final SecureRandom azar = new SecureRandom();

    public SesionService(SesionRepository sesiones, UsuarioRepository usuarios, RevocacionNotifier notificador,
                         @Value("${app.sesion.refresh-dias}") long refreshDias) {
        this.sesiones = sesiones;
        this.usuarios = usuarios;
        this.notificador = notificador;
        this.vigenciaRefresh = Duration.ofDays(refreshDias);
    }

    public long segundosRefresh() {
        return vigenciaRefresh.toSeconds();
    }

    @Transactional
    public Emitida iniciar(Usuario usuario, String dispositivo) {
        Instant ahora = Instant.now();
        String refresh = nuevoToken();
        SesionUsuario s = new SesionUsuario(UUID.randomUUID(), usuario, hash(refresh), ahora,
                ahora.plus(vigenciaRefresh), recortar(dispositivo));
        return new Emitida(sesiones.save(s), refresh);
    }

    /**
     * Canjea un refresh token por uno nuevo. Un token ya rotado que se vuelve a presentar fuera de la
     * ventana de gracia indica robo o copia: se revoca la sesion completa.
     */
    @Transactional
    public Optional<Rotada> rotar(String refreshPlano) {
        if (refreshPlano == null || refreshPlano.isBlank() || refreshPlano.length() > 200) {
            return Optional.empty();
        }
        Instant ahora = Instant.now();
        String h = hash(refreshPlano);

        Optional<SesionUsuario> actual = sesiones.findByRefreshHash(h);
        if (actual.isEmpty()) {
            Optional<SesionUsuario> rotada = sesiones.findByAnteriorHash(h);
            if (rotada.isEmpty()) {
                return Optional.empty();
            }
            SesionUsuario s = rotada.get();
            boolean enGracia = s.getRotadaEn() != null && s.getRotadaEn().plus(GRACIA_REUTILIZACION).isAfter(ahora);
            if (enGracia && s.vigente(ahora)) {
                // El cliente no recibio la respuesta de la rotacion anterior: se le emite otro token.
                return emitirRotacion(s, ahora);
            }
            if (!s.isRevocada()) {
                revocarInterno(s); // token ya rotado reutilizado fuera de la ventana: posible robo
            }
            return Optional.empty();
        }
        SesionUsuario s = actual.get();
        if (!s.vigente(ahora)) {
            return Optional.empty();
        }
        return emitirRotacion(s, ahora);
    }

    private Optional<Rotada> emitirRotacion(SesionUsuario s, Instant ahora) {
        Optional<Usuario> usuario = usuarios.findById(s.getUsuarioId());
        if (usuario.isEmpty()) {
            revocarInterno(s);
            return Optional.empty();
        }
        String nuevo = nuevoToken();
        s.rotar(hash(nuevo), ahora, ahora.plus(vigenciaRefresh), usuario.get().getRol().name());
        sesiones.save(s);
        return Optional.of(new Rotada(s, usuario.get(), nuevo));
    }

    /** true si la sesion existe, no fue revocada y no vencio. */
    @Transactional(readOnly = true)
    public boolean activa(UUID sid) {
        return sid != null && sesiones.findById(sid).map(s -> s.vigente(Instant.now())).orElse(false);
    }

    @Transactional
    public void revocar(UUID sid) {
        sesiones.findById(sid).ifPresent(this::revocarInterno);
    }

    @Transactional
    public boolean revocarPorRefresh(String refreshPlano) {
        if (refreshPlano == null || refreshPlano.isBlank()) {
            return false;
        }
        String h = hash(refreshPlano);
        Optional<SesionUsuario> s = sesiones.findByRefreshHash(h);
        if (s.isEmpty()) {
            s = sesiones.findByAnteriorHash(h);
        }
        s.ifPresent(this::revocarInterno);
        return s.isPresent();
    }

    /** Cierra todas las sesiones de un usuario; devuelve cuantas estaban vigentes. */
    @Transactional
    public int revocarTodasDe(Long usuarioId) {
        List<UUID> ids = sesiones.idsVigentesDe(usuarioId, Instant.now());
        ids.forEach(this::revocar);
        return ids.size();
    }

    @Transactional(readOnly = true)
    public Optional<SesionUsuario> buscar(UUID sid) {
        return sesiones.findById(sid);
    }

    @Transactional(readOnly = true)
    public List<SesionUsuario> listarDe(Long usuarioId) {
        return sesiones.findByUsuarioIdAndRevocadaFalseAndExpiraAfterOrderByUltimoUsoDesc(usuarioId, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<SesionUsuario> listarTodas() {
        return sesiones.findByRevocadaFalseAndExpiraAfterOrderByUltimoUsoDesc(Instant.now());
    }

    /** Borra sesiones vencidas o revocadas hace mas de 30 dias. */
    @Transactional
    public int limpiar() {
        return sesiones.borrarAntiguas(Instant.now().minus(Duration.ofDays(30)));
    }

    private void revocarInterno(SesionUsuario s) {
        if (!s.isRevocada()) {
            s.revocar();
            sesiones.save(s);
        }
        UUID sid = s.getId();
        despuesDeCommit(() -> notificador.revocada(sid));
    }

    private static void despuesDeCommit(Runnable accion) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accion.run();
                }
            });
        } else {
            accion.run();
        }
    }

    private String nuevoToken() {
        byte[] bytes = new byte[32];
        azar.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String recortar(String texto) {
        if (texto == null) return null;
        String t = texto.strip();
        return t.length() > 200 ? t.substring(0, 200) : t;
    }
}
