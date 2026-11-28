package com.inventario.inv.web;

import com.inventario.inv.security.Sesion;
import com.inventario.inv.service.ProductoService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/productos")
public class ProductoController {

    private final ProductoService servicio;

    public ProductoController(ProductoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public List<Dtos.ProductoResponse> listar() {
        return servicio.listar().stream().map(Dtos.ProductoResponse::de).toList();
    }

    @GetMapping("/{id}")
    public Dtos.ProductoResponse obtener(@PathVariable Long id) {
        return Dtos.ProductoResponse.de(servicio.obtener(id));
    }

    @GetMapping("/qr/{codigo}")
    public Dtos.ProductoResponse porQr(@PathVariable String codigo) {
        return Dtos.ProductoResponse.de(servicio.porQr(codigo));
    }

    @PostMapping
    public ResponseEntity<Dtos.ProductoResponse> crear(@Valid @RequestBody Dtos.ProductoRequest req, HttpServletRequest http) {
        Sesion s = Sesion.de(http);
        s.requerirAdministrador();
        var p = servicio.crear(req.nombre(), req.stock(), req.precio(), req.codigoQr(), s.usuario());
        return ResponseEntity.status(HttpStatus.CREATED).body(Dtos.ProductoResponse.de(p));
    }

    @PutMapping("/{id}")
    public Dtos.ProductoResponse editar(@PathVariable Long id, @Valid @RequestBody Dtos.ProductoEdicion req, HttpServletRequest http) {
        Sesion s = Sesion.de(http);
        s.requerirAdministrador();
        return Dtos.ProductoResponse.de(servicio.editar(id, req.nombre(), req.precio(), req.stock(), s.usuario()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Long id, HttpServletRequest http) {
        Sesion s = Sesion.de(http);
        s.requerirAdministrador();
        servicio.eliminar(id, s.usuario());
        return ResponseEntity.noContent().build();
    }
}
