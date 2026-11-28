package com.inventario.inv.web;

import com.inventario.inv.security.Sesion;
import com.inventario.inv.service.CatalogoService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
@RequestMapping("/api/catalogo")
public class CatalogoController {

    private static final Logger log = LoggerFactory.getLogger(CatalogoController.class);
    private final CatalogoService catalogo;

    public CatalogoController(CatalogoService catalogo) {
        this.catalogo = catalogo;
    }

    /** Busca en el catalogo externo (solo administrador). No modifica el inventario: para anadir se usa POST /api/productos. */
    @GetMapping("/buscar")
    public ResponseEntity<?> buscar(@RequestParam("q") String q, HttpServletRequest http) {
        Sesion.de(http).requerirAdministrador();
        try {
            return ResponseEntity.ok(catalogo.buscar(q));
        } catch (IOException e) {
            log.warn("Catalogo externo no disponible: {}", e.toString());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new Dtos.ErrorResponse("El catalogo externo no responde, intenta de nuevo"));
        }
    }
}
