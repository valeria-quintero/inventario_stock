package com.inventario.inv.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Busca productos en el catalogo publico Open Food Facts (https://world.openfoodfacts.org) para no
 * capturarlos a mano. La consulta la hace el servidor (el navegador no sale a Internet, asi la CSP se mantiene
 * cerrada) y solo se envia el texto buscado. El catalogo no trae precios ni existencias: los captura el administrador.
 */
@Service
public class CatalogoService {

    public record Resultado(String codigoBarras, String nombre, String marca, String cantidad) {
    }

    private static final String BASE = "https://world.openfoodfacts.org";
    private static final String CAMPOS = "code,product_name,brands,quantity";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();

    /** Busca por nombre o, si el texto son 8 a 14 digitos, por codigo de barras. */
    public List<Resultado> buscar(String texto) throws IOException {
        String q = texto == null ? "" : texto.strip();
        if (q.length() < 2 || q.length() > 80) {
            throw new IllegalArgumentException("Escribe entre 2 y 80 caracteres");
        }
        String url = q.matches("\\d{8,14}")
                ? BASE + "/api/v2/product/" + q + ".json?fields=" + CAMPOS
                : BASE + "/cgi/search.pl?search_simple=1&action=process&json=1&page_size=12&fields=" + CAMPOS
                        + "&search_terms=" + URLEncoder.encode(q, StandardCharsets.UTF_8);
        return interpretar(consultar(url));
    }

    /** El catalogo publico es lento y a veces responde 5xx: 2 intentos de hasta 15 s cada uno. */
    private String consultar(String url) throws IOException {
        IOException ultimo = null;
        for (int intento = 1; intento <= 2; intento++) {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "InventarioStock-Universidad/1.0")
                    .GET().build();
            try {
                HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (r.statusCode() == 200) return r.body();
                ultimo = new IOException("El catalogo respondio " + r.statusCode());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Consulta interrumpida", e);
            } catch (IOException e) {
                ultimo = e;
            }
        }
        throw ultimo;
    }

    /** Acepta la respuesta de busqueda ({"products":[...]}) y la de un solo producto ({"product":{...}}). */
    public List<Resultado> interpretar(String cuerpo) throws IOException {
        JsonNode raiz = json.readTree(cuerpo);
        List<Resultado> lista = new ArrayList<>();
        if (raiz.has("products")) {
            raiz.get("products").forEach(p -> agregar(lista, p));
        } else if (raiz.has("product")) {
            agregar(lista, raiz.get("product"));
        }
        return lista;
    }

    private static void agregar(List<Resultado> lista, JsonNode p) {
        String nombre = p.path("product_name").asText("").strip();
        String codigo = p.path("code").asText("").strip();
        if (nombre.isEmpty() || codigo.isEmpty()) return; // sin nombre no sirve para el inventario
        String marca = p.path("brands").asText("").split(",")[0].strip();
        lista.add(new Resultado(codigo, nombre.length() > 100 ? nombre.substring(0, 100) : nombre,
                marca, p.path("quantity").asText("").strip()));
    }
}
