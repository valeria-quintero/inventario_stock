package com.inventario.inv.realtime;

import com.inventario.inv.security.SesionValidador;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

/**
 * Aviso de auth-service: "esta sesion fue revocada". Corta sus WebSockets al instante. La ruta /internal
 * NO esta publicada en nginx y exige la clave compartida INTERNAL_KEY.
 */
@RestController
@RequestMapping("/internal")
public class InternalController {

    private final SesionValidador validador;
    private final EventosHandler eventos;
    private final String claveInterna;

    public InternalController(SesionValidador validador, EventosHandler eventos, @Value("${app.internal-key}") String claveInterna) {
        this.validador = validador;
        this.eventos = eventos;
        this.claveInterna = claveInterna;
    }

    @PostMapping("/sesiones/{sid}/revocar")
    public ResponseEntity<?> revocar(@PathVariable String sid,
                                     @RequestHeader(value = "X-Internal-Key", required = false) String clave) {
        if (!autorizado(clave)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("mensaje", "Clave interna invalida"));
        }
        try {
            UUID.fromString(sid);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("mensaje", "sid invalido"));
        }
        validador.marcarRevocada(sid);
        eventos.cerrarPorSesion(sid);
        return ResponseEntity.noContent().build();
    }

    boolean autorizado(String clave) {
        if (claveInterna == null || claveInterna.isBlank() || clave == null) {
            return false;
        }
        return MessageDigest.isEqual(claveInterna.getBytes(StandardCharsets.UTF_8), clave.getBytes(StandardCharsets.UTF_8));
    }
}
