package com.inventario.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

/**
 * Consulta entre servicios (inventario-service pregunta si una sesion sigue activa). La ruta /internal
 * NO esta publicada en nginx y ademas exige la clave compartida INTERNAL_KEY.
 */
@RestController
@RequestMapping("/internal")
public class InternalController {

    private final SesionService sesiones;
    private final String claveInterna;

    public InternalController(SesionService sesiones, @Value("${app.internal-key}") String claveInterna) {
        this.sesiones = sesiones;
        this.claveInterna = claveInterna;
    }

    @GetMapping("/sesiones/{sid}/activa")
    public ResponseEntity<?> activa(@PathVariable String sid,
                                    @RequestHeader(value = "X-Internal-Key", required = false) String clave) {
        if (!autorizado(clave)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new Dtos.ErrorResponse("Clave interna invalida"));
        }
        UUID id;
        try {
            id = UUID.fromString(sid);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.ok(Map.of("activa", false));
        }
        return ResponseEntity.ok(Map.of("activa", sesiones.activa(id)));
    }

    boolean autorizado(String clave) {
        if (claveInterna == null || claveInterna.isBlank() || clave == null) {
            return false;
        }
        return MessageDigest.isEqual(claveInterna.getBytes(StandardCharsets.UTF_8), clave.getBytes(StandardCharsets.UTF_8));
    }
}
