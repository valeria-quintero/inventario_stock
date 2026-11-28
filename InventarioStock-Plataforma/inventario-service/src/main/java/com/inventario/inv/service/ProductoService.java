package com.inventario.inv.service;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.TipoMovimiento;
import com.inventario.inv.repo.MovimientoRepository;
import com.inventario.inv.repo.ProductoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class ProductoService {

    private final ProductoRepository productos;
    private final MovimientoRepository movimientos;

    public ProductoService(ProductoRepository productos, MovimientoRepository movimientos) {
        this.productos = productos;
        this.movimientos = movimientos;
    }

    @Transactional(readOnly = true)
    public List<Producto> listar() {
        return productos.findAll().stream()
                .sorted((a, b) -> a.getNombre().compareToIgnoreCase(b.getNombre()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Producto obtener(Long id) {
        return productos.findById(id).orElseThrow(() -> new NoEncontradoException("Producto no encontrado"));
    }

    @Transactional(readOnly = true)
    public Producto porQr(String codigo) {
        return productos.findByCodigoQr(codigo).orElseThrow(() -> new NoEncontradoException("Producto no encontrado"));
    }

    /** CU-03: registra el producto y su movimiento ALTA. */
    @Transactional
    public Producto crear(String nombre, int stock, BigDecimal precio, String codigoQr, String usuario) {
        String qr = (codigoQr == null || codigoQr.isBlank()) ? Producto.codigoQrPorDefecto(nombre) : codigoQr.trim();
        if (productos.existsByCodigoQr(qr)) {
            throw new ConflictoException("Ya existe un producto con el codigo QR " + qr);
        }
        Producto p = productos.save(new Producto(nombre, stock, precio, qr));
        movimientos.save(new Movimiento(p, TipoMovimiento.ALTA, stock, Instant.now(), usuario, null));
        return p;
    }

    /** CU-05: edita nombre y precio; si el stock cambia queda registrado como AJUSTE. */
    @Transactional
    public Producto editar(Long id, String nombre, BigDecimal precio, Integer nuevoStock, String usuario) {
        Producto p = productos.findByIdForUpdate(id).orElseThrow(() -> new NoEncontradoException("Producto no encontrado"));
        p.actualizarDatos(nombre, precio);
        if (nuevoStock != null && nuevoStock != p.getStock()) {
            p.ajustarStock(nuevoStock);
            movimientos.save(new Movimiento(p, TipoMovimiento.AJUSTE, nuevoStock, Instant.now(), usuario, null));
        }
        return p;
    }

    /** CU-06: elimina el producto; su historial se conserva. */
    @Transactional
    public void eliminar(Long id, String usuario) {
        Producto p = productos.findById(id).orElseThrow(() -> new NoEncontradoException("Producto no encontrado"));
        movimientos.desvincularProducto(p.getId());
        Movimiento baja = new Movimiento(p, TipoMovimiento.BAJA, 0, Instant.now(), usuario, null);
        baja.desvincular();
        movimientos.save(baja);
        productos.delete(p);
    }
}
