package com.inventario.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/**
 * Llama a POST {inventario}/internal/sesiones/{sid}/revocar con la clave interna. Esa ruta no esta
 * publicada en nginx: solo se alcanza dentro de la red de Docker. Si la llamada falla no pasa nada grave:
 * inventario-service vuelve a preguntar a este servicio cada pocos segundos.
 */
@Component
public class HttpRevocacionNotifier implements RevocacionNotifier {

    private static final Logger log = LoggerFactory.getLogger(HttpRevocacionNotifier.class);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final String urlInventario;
    private final String claveInterna;

    public HttpRevocacionNotifier(@Value("${app.inventario-url}") String urlInventario,
                                  @Value("${app.internal-key}") String claveInterna) {
        this.urlInventario = urlInventario.replaceAll("/+$", "");
        this.claveInterna = claveInterna;
    }

    @Override
    public void revocada(UUID sid) {
        if (claveInterna == null || claveInterna.isBlank()) {
            return;
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(urlInventario + "/internal/sesiones/" + sid + "/revocar"))
                .timeout(Duration.ofSeconds(3))
                .header("X-Internal-Key", claveInterna)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        http.sendAsync(req, HttpResponse.BodyHandlers.discarding()).whenComplete((resp, error) -> {
            if (error != null) {
                log.warn("No se pudo avisar la revocacion de la sesion {}: {}", sid, error.toString());
            }
        });
    }
}
