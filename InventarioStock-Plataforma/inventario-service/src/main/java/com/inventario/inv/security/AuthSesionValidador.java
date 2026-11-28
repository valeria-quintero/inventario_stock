package com.inventario.inv.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Consulta a auth-service (GET /internal/sesiones/{sid}/activa). Una sesion ACTIVA se recuerda unos
 * segundos; una REVOCADA se recuerda para siempre (nunca resucita). Si auth-service no responde se tolera
 * hasta {@value #GRACIA_SEGUNDOS} s con el ultimo dato bueno, y despues se rechaza (503) en vez de dejar pasar.
 */
@Component
public class AuthSesionValidador implements SesionValidador {

    private static final Logger log = LoggerFactory.getLogger(AuthSesionValidador.class);
    static final long VIGENCIA_CACHE_SEGUNDOS = 5;
    static final long GRACIA_SEGUNDOS = 120;

    private record Entrada(Estado estado, long instanteMs) {
    }

    private final ConcurrentHashMap<String, Entrada> cache = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final String urlAuth;
    private final String claveInterna;

    public AuthSesionValidador(@Value("${app.auth-url}") String urlAuth, @Value("${app.internal-key}") String claveInterna) {
        this.urlAuth = urlAuth.replaceAll("/+$", "");
        this.claveInterna = claveInterna;
    }

    @Override
    public Estado estado(String sid) {
        Entrada e = cache.get(sid);
        if (e != null) {
            if (e.estado() == Estado.REVOCADA) return Estado.REVOCADA;
            if (System.currentTimeMillis() - e.instanteMs() < VIGENCIA_CACHE_SEGUNDOS * 1000) return Estado.ACTIVA;
        }
        return consultar(sid);
    }

    @Override
    public Estado estadoFresco(String sid) {
        Entrada e = cache.get(sid);
        if (e != null && e.estado() == Estado.REVOCADA) return Estado.REVOCADA;
        return consultar(sid);
    }

    @Override
    public void marcarRevocada(String sid) {
        cache.put(sid, new Entrada(Estado.REVOCADA, System.currentTimeMillis()));
    }

    private Estado consultar(String sid) {
        try {
            UUID.fromString(sid);
            HttpRequest req = HttpRequest.newBuilder(URI.create(urlAuth + "/internal/sesiones/" + sid + "/activa"))
                    .timeout(Duration.ofSeconds(3))
                    .header("X-Internal-Key", claveInterna == null ? "" : claveInterna)
                    .GET().build();
            HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 200) {
                JsonNode n = json.readTree(r.body());
                Estado nuevo = n.path("activa").asBoolean(false) ? Estado.ACTIVA : Estado.REVOCADA;
                cache.put(sid, new Entrada(nuevo, System.currentTimeMillis()));
                return nuevo;
            }
            log.warn("auth-service respondio {} al validar la sesion", r.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("No se pudo validar la sesion con auth-service: {}", e.toString());
        }
        Entrada previa = cache.get(sid);
        if (previa != null && previa.estado() == Estado.ACTIVA
                && System.currentTimeMillis() - previa.instanteMs() < GRACIA_SEGUNDOS * 1000) {
            return Estado.ACTIVA;
        }
        return Estado.NO_VERIFICABLE;
    }

    /** Olvida entradas viejas para que la memoria no crezca. */
    @Scheduled(fixedDelay = 600_000L, initialDelay = 600_000L)
    void purgar() {
        long limite = System.currentTimeMillis() - Duration.ofHours(24).toMillis();
        cache.entrySet().removeIf(e -> e.getValue().instanteMs() < limite);
    }
}
