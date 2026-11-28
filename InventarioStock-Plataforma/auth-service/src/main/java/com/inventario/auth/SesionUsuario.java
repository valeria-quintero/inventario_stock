package com.inventario.auth;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Sesion de un dispositivo. El identificador (sid) viaja dentro del access token; el refresh token
 * nunca se guarda en claro: solo su hash SHA-256. Revocarla invalida el access token y el refresh token.
 */
@Entity
@Table(name = "sesiones")
public class SesionUsuario {

    @Id
    private UUID id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "usuario", nullable = false, length = 50)
    private String usuario;

    @Column(name = "rol", nullable = false, length = 20)
    private String rol;

    @Column(name = "refresh_hash", nullable = false, unique = true, length = 64)
    private String refreshHash;

    /** Hash del refresh token anterior: permite detectar que alguien reutiliza un token ya rotado. */
    @Column(name = "anterior_hash", length = 64)
    private String anteriorHash;

    @Column(name = "rotada_en")
    private Instant rotadaEn;

    @Column(nullable = false)
    private Instant creada;

    @Column(name = "ultimo_uso", nullable = false)
    private Instant ultimoUso;

    @Column(nullable = false)
    private Instant expira;

    @Column(nullable = false)
    private boolean revocada;

    @Column(length = 200)
    private String dispositivo;

    @Version
    private long version;

    protected SesionUsuario() {
    }

    public SesionUsuario(UUID id, Usuario usuario, String refreshHash, Instant ahora, Instant expira, String dispositivo) {
        this.id = id;
        this.usuarioId = usuario.getId();
        this.usuario = usuario.getNombreUsuario();
        this.rol = usuario.getRol().name();
        this.refreshHash = refreshHash;
        this.creada = ahora;
        this.ultimoUso = ahora;
        this.expira = expira;
        this.dispositivo = dispositivo;
    }

    /** Sustituye el refresh token por uno nuevo (rotacion). */
    public void rotar(String nuevoHash, Instant ahora, Instant nuevaExpiracion, String rolActual) {
        this.anteriorHash = this.refreshHash;
        this.refreshHash = nuevoHash;
        this.rotadaEn = ahora;
        this.ultimoUso = ahora;
        this.expira = nuevaExpiracion;
        this.rol = rolActual;
    }

    public void revocar() {
        this.revocada = true;
    }

    public boolean vigente(Instant ahora) {
        return !revocada && expira.isAfter(ahora);
    }

    public UUID getId() { return id; }
    public Long getUsuarioId() { return usuarioId; }
    public String getUsuario() { return usuario; }
    public String getRol() { return rol; }
    public String getRefreshHash() { return refreshHash; }
    public String getAnteriorHash() { return anteriorHash; }
    public Instant getRotadaEn() { return rotadaEn; }
    public Instant getCreada() { return creada; }
    public Instant getUltimoUso() { return ultimoUso; }
    public Instant getExpira() { return expira; }
    public boolean isRevocada() { return revocada; }
    public String getDispositivo() { return dispositivo; }
}
