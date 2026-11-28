package com.inventario.inv;

import com.inventario.inv.domain.StockInsuficienteException;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.service.ConflictoException;
import com.inventario.inv.service.NoEncontradoException;
import com.inventario.inv.web.ApiExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Contrato de errores de la API (seccion 7.2): 409 stock insuficiente, 404, 403, 400. */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler h = new ApiExceptionHandler();

    @Test
    void stockInsuficienteDa409ConElMensaje() {
        var r = h.stock(new StockInsuficienteException("Cafe", 3, 5));
        assertEquals(409, r.getStatusCode().value());
        assertTrue(r.getBody().mensaje().startsWith("Stock insuficiente"));
    }

    @Test
    void conflictoYViolacionDeIntegridadDan409() {
        assertEquals(409, h.conflicto(new ConflictoException("QR repetido")).getStatusCode().value());
        assertEquals(409, h.integridad(new DataIntegrityViolationException("dup")).getStatusCode().value());
    }

    @Test
    void productoInexistenteDa404() {
        var r = h.noEncontrado(new NoEncontradoException("Producto no encontrado"));
        assertEquals(404, r.getStatusCode().value());
        assertEquals("Producto no encontrado", r.getBody().mensaje());
    }

    @Test
    void faltaDePermisoDa403() {
        assertEquals(403, h.prohibido(new ProhibidoException("Requiere rol ADMINISTRADOR")).getStatusCode().value());
    }

    @Test
    void datosInvalidosDan400() {
        var r = h.invalido(new IllegalArgumentException("La cantidad debe ser mayor a cero"));
        assertEquals(400, r.getStatusCode().value());
        assertEquals("La cantidad debe ser mayor a cero", r.getBody().mensaje());
    }
}
