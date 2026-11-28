package com.inventario.inv.realtime;

import com.inventario.inv.security.TokenVerificador.Identidad;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tickets de un solo uso para abrir el WebSocket desde el navegador: el API de WebSocket de los
 * navegadores no permite enviar la cabecera Authorization, y poner el access token en la URL lo dejaria
 * en los registros de acceso. El ticket vive 30 s, se canjea una vez y no sirve para nada mas.
 */
@Service
public class TicketService {

    static final Duration VIGENCIA = Duration.ofSeconds(30);
    private static final int MAX_PENDIENTES = 5_000;

    private record Entrada(Identidad identidad, long venceMs) {
    }

    private final ConcurrentHashMap<String, Entrada> tickets = new ConcurrentHashMap<>();
    private final SecureRandom azar = new SecureRandom();

    public String emitir(Identidad identidad) {
        long ahora = System.currentTimeMillis();
        if (tickets.size() >= MAX_PENDIENTES) {
            tickets.values().removeIf(e -> e.venceMs() < ahora);
            if (tickets.size() >= MAX_PENDIENTES) {
                throw new IllegalStateException("Demasiados tickets pendientes");
            }
        }
        byte[] bytes = new byte[24];
        azar.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tickets.put(ticket, new Entrada(identidad, ahora + VIGENCIA.toMillis()));
        return ticket;
    }

    /** Devuelve la identidad si el ticket existe y no vencio; lo elimina (un solo uso). */
    public Optional<Identidad> canjear(String ticket) {
        if (ticket == null) return Optional.empty();
        Entrada e = tickets.remove(ticket);
        if (e == null || e.venceMs() < System.currentTimeMillis()) return Optional.empty();
        return Optional.of(e.identidad());
    }

    public long segundosDeVigencia() {
        return VIGENCIA.toSeconds();
    }
}
