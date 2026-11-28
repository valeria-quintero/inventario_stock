package com.inventario.inv.service;

import com.inventario.inv.domain.StockInsuficienteException;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.web.Dtos;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Recibe los movimientos pendientes del cliente movil. Un movimiento que falla no
 * afecta a los demas: cada uno se procesa en su propia transaccion.
 * Estados: OK, DUPLICADO (ya existia), IGNORADO (el servidor lo rechaza por regla de negocio), ERROR (reintentar).
 */
@Service
public class SyncService {

    private final MovimientoService movimientos;

    public SyncService(MovimientoService movimientos) {
        this.movimientos = movimientos;
    }

    public List<Dtos.SyncResultado> procesar(List<Dtos.SyncItem> items, String usuario, boolean esAdmin) {
        List<Dtos.SyncResultado> resultados = new ArrayList<>();
        for (Dtos.SyncItem item : items) {
            try {
                String estado = movimientos.aplicarSync(item, usuario, esAdmin);
                resultados.add(new Dtos.SyncResultado(item.refCliente(), estado, null));
            } catch (StockInsuficienteException | NoEncontradoException | ProhibidoException | IllegalArgumentException e) {
                resultados.add(new Dtos.SyncResultado(item.refCliente(), "IGNORADO", e.getMessage()));
            } catch (Exception e) {
                resultados.add(new Dtos.SyncResultado(item.refCliente(), "ERROR", e.getMessage()));
            }
        }
        return resultados;
    }
}
