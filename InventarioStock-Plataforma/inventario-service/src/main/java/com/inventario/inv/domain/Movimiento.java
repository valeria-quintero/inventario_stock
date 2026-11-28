package com.inventario.inv.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "movimientos")
public class Movimiento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Puede quedar nulo si el producto se elimina; el historial conserva nombre y QR. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "producto_id")
    private Producto producto;

    @Column(name = "producto_nombre", nullable = false, length = 100)
    private String productoNombre;

    @Column(name = "codigo_qr", length = 100)
    private String codigoQr;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoMovimiento tipo;

    @Column(nullable = false)
    private int cantidad;

    @Column(nullable = false)
    private Instant fecha;

    @Column(length = 50)
    private String usuario;

    /** Identificador asignado por el cliente movil para evitar duplicados al sincronizar. */
    @Column(name = "ref_cliente", unique = true, length = 100)
    private String refCliente;

    protected Movimiento() {
    }

    public Movimiento(Producto producto, TipoMovimiento tipo, int cantidad, Instant fecha, String usuario, String refCliente) {
        this.producto = producto;
        this.productoNombre = producto.getNombre();
        this.codigoQr = producto.getCodigoQr();
        this.tipo = tipo;
        this.cantidad = cantidad;
        this.fecha = fecha;
        this.usuario = usuario;
        this.refCliente = refCliente;
    }

    /** Rompe el vinculo con el producto (se usa cuando el producto se elimina); el historial conserva nombre y QR. */
    public void desvincular() {
        this.producto = null;
    }

    public Long getId() { return id; }
    public Producto getProducto() { return producto; }
    public String getProductoNombre() { return productoNombre; }
    public String getCodigoQr() { return codigoQr; }
    public TipoMovimiento getTipo() { return tipo; }
    public int getCantidad() { return cantidad; }
    public Instant getFecha() { return fecha; }
    public String getUsuario() { return usuario; }
    public String getRefCliente() { return refCliente; }
}
