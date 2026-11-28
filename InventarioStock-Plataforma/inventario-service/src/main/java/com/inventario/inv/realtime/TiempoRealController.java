package com.inventario.inv.realtime;

import com.inventario.inv.security.TokenVerificador.Identidad;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/ws")
public class TiempoRealController {

    private final TicketService tickets;

    public TiempoRealController(TicketService tickets) {
        this.tickets = tickets;
    }

    /**
     * Entrega un ticket de un solo uso (30 s) para abrir /ws/eventos?ticket=... desde el navegador.
     * Como cuelga de /api/**, JwtAuthFilter ya comprobo el access token y que la sesion siga activa.
     */
    @PostMapping("/ticket")
    public ResponseEntity<?> ticket(HttpServletRequest http) {
        var identidad = new Identidad((String) http.getAttribute("sesion.usuario"),
                (String) http.getAttribute("sesion.rol"), (String) http.getAttribute("sesion.sid"));
        try {
            return ResponseEntity.ok(Map.of("ticket", tickets.emitir(identidad),
                    "expiraEnSegundos", tickets.segundosDeVigencia()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("mensaje", "Demasiadas solicitudes"));
        }
    }
}
