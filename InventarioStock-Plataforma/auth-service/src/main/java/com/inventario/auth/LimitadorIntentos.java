package com.inventario.auth;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Frena la fuerza bruta contra /auth/login: tras 5 fallos seguidos de un mismo usuario se bloquea
 * ese usuario durante un minuto (el bloqueo se duplica en cada racha, hasta 15 minutos).
 * Se basa en el nombre de usuario y no en la IP: detras de Tailscale Funnel todas las IP parecen locales.
 */
@Component
public class LimitadorIntentos {

    static final int MAX_FALLOS = 5;
    private static final Duration BASE = Duration.ofMinutes(1);
    private static final Duration TOPE = Duration.ofMinutes(15);

    private static final class Estado {
        int fallos;
        int rachas;
        Instant bloqueadoHasta = Instant.EPOCH;
    }

    private final ConcurrentHashMap<String, Estado> estados = new ConcurrentHashMap<>();

    /** Segundos que faltan para poder reintentar; 0 si no esta bloqueado. */
    public long segundosBloqueado(String usuario) {
        Estado e = estados.get(clave(usuario));
        if (e == null) return 0;
        synchronized (e) {
            if (!e.bloqueadoHasta.isAfter(Instant.now())) return 0;
            return Duration.between(Instant.now(), e.bloqueadoHasta).toSeconds() + 1;
        }
    }

    public void fallo(String usuario) {
        if (estados.size() > 10_000) estados.clear(); // evita crecer sin limite con nombres inventados
        Estado e = estados.computeIfAbsent(clave(usuario), k -> new Estado());
        synchronized (e) {
            if (++e.fallos >= MAX_FALLOS) {
                Duration d = BASE.multipliedBy(1L << Math.min(e.rachas, 4));
                e.bloqueadoHasta = Instant.now().plus(d.compareTo(TOPE) > 0 ? TOPE : d);
                e.rachas++;
                e.fallos = 0;
            }
        }
    }

    public void exito(String usuario) {
        estados.remove(clave(usuario));
    }

    private static String clave(String usuario) {
        return usuario == null ? "" : usuario.strip().toLowerCase();
    }
}
