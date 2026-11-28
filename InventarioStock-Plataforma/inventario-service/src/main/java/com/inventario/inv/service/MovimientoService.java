package com.inventario.inv.service;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.TipoMovimiento;
import com.inventario.inv.repo.MovimientoRepository;
import com.inventario.inv.repo.ProductoRepository;
import com.inventario.inv.security.ProhibidoException;
import com.inventario.inv.web.Dtos;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class MovimientoService {

    public static final String SYNC_OK = "OK";
    public static final String SYNC_DUPLICADO = "DUPLICADO";

    private final ProductoRepository productos;
    private final MovimientoRepository movimientos;

    public MovimientoService(ProductoRepository productos, MovimientoRepository movimientos) {
        this.productos = productos;
        this.movimientos = movimientos;
    }

    /** CU-07: entrada, salida o ajuste manual. El stock y el movimiento se guardan en una sola transaccion (RNF-07). */
    @Transactional
    public Movimiento registrar(Long productoId, TipoMovimiento tipo, int cantidad, String usuario) {
        if (tipo != TipoMovimiento.ENTRADA && tipo != TipoMovimiento.SALIDA && tipo != TipoMovimiento.AJUSTE) {
            throw new IllegalArgumentException("Tipo no permitido: use ENTRADA, SALIDA o AJUSTE");
        }
        Producto p = bloquear(productoId);
        aplicar(p, tipo, cantidad);
        return movimientos.save(new Movimiento(p, tipo, cantidad, Instant.now(), usuario, null));
    }

    /** CU-08: venta. Rechaza si la cantidad excede el stock (RN-01). */
    @Transactional
    public Movimiento vender(Long productoId, int cantidad, String usuario) {
        Producto p = bloquear(productoId);
        p.venderUnidades(cantidad);
        return movimientos.save(new Movimiento(p, TipoMovimiento.VENTA, cantidad, Instant.now(), usuario, null));
    }

    /** CU-09: historial, mas reciente primero. */
    @Transactional(readOnly = true)
    public List<Movimiento> listar(TipoMovimiento tipo, int limite) {
        int max = Math.max(1, Math.min(limite, 1000));
        PageRequest page = PageRequest.of(0, max);
        return tipo == null
                ? movimientos.findAllByOrderByFechaDescIdDesc(page)
                : movimientos.findByTipoOrderByFechaDescIdDesc(tipo, page);
    }

    /**
     * Aplica un movimiento enviado por el cliente movil. Es idempotente por refCliente.
     * Cada llamada corre en su propia transaccion (se invoca desde SyncService, otro bean).
     */
    @Transactional
    public String aplicarSync(Dtos.SyncItem item, String usuario, boolean esAdmin) {
        if (movimientos.existsByRefCliente(item.refCliente())) {
            return SYNC_DUPLICADO;
        }
        // RF-17: el vendedor solo puede sincronizar ventas.
        if (!esAdmin && item.tipo() != TipoMovimiento.VENTA) {
            throw new ProhibidoException("Requiere rol ADMINISTRADOR");
        }
        Instant fecha = (item.fecha() != null && item.fecha() > 0) ? Instant.ofEpochMilli(item.fecha()) : Instant.now();
        Producto p = productos.findByCodigoQrForUpdate(item.codigoQr()).orElse(null);

        if (item.tipo() == TipoMovimiento.BAJA) {
            if (p != null) {
                movimientos.desvincularProducto(p.getId());
                Movimiento baja = new Movimiento(p, TipoMovimiento.BAJA, 0, fecha, usuario, item.refCliente());
                baja.desvincular();
                movimientos.save(baja);
                productos.delete(p);
            }
            return SYNC_OK;
        }

        if (item.tipo() == TipoMovimiento.ALTA) {
            if (p == null) {
                if (item.nombre() == null || item.precio() == null) {
                    throw new NoEncontradoException("Faltan nombre y precio para crear el producto");
                }
                p = productos.save(new Producto(item.nombre(), Math.max(item.cantidad(), 0), item.precio(), item.codigoQr()));
            }
            // Si el producto ya existe, el alta no modifica el stock; solo queda en el historial.
        } else {
            if (p == null) {
                throw new NoEncontradoException("Producto no existe en el servidor: " + item.codigoQr());
            }
            if (item.tipo() == TipoMovimiento.AJUSTE) {
                p.actualizarDatos(item.nombre(), item.precio());
            }
            aplicar(p, item.tipo(), item.cantidad());
        }
        movimientos.save(new Movimiento(p, item.tipo(), item.cantidad(), fecha, usuario, item.refCliente()));
        return SYNC_OK;
    }

    private Producto bloquear(Long id) {
        return productos.findByIdForUpdate(id).orElseThrow(() -> new NoEncontradoException("Producto no encontrado"));
    }

    private void aplicar(Producto p, TipoMovimiento tipo, int cantidad) {
        switch (tipo) {
            case ENTRADA -> p.registrarEntrada(cantidad);
            case SALIDA -> p.registrarSalida(cantidad);
            case VENTA -> p.venderUnidades(cantidad);
            case AJUSTE -> p.ajustarStock(cantidad);
            default -> { /* ALTA y BAJA no cambian el stock aqui */ }
        }
    }
}
