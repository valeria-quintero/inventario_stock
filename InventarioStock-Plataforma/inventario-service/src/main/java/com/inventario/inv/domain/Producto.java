package com.inventario.inv.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** Entidad de dominio: encapsula las reglas de stock (RN-01, RN-04). */
@Entity
@Table(name = "productos")
public class Producto {

    public static final int UMBRAL_STOCK_BAJO = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(nullable = false)
    private int stock;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal precio;

    @Column(name = "codigo_qr", nullable = false, unique = true, length = 100)
    private String codigoQr;

    protected Producto() {
    }

    public Producto(String nombre, int stock, BigDecimal precio, String codigoQr) {
        if (nombre == null || nombre.isBlank()) throw new IllegalArgumentException("El nombre es obligatorio");
        if (stock < 0) throw new IllegalArgumentException("El stock no puede ser negativo");
        if (precio == null || precio.signum() < 0) throw new IllegalArgumentException("El precio no puede ser negativo");
        this.nombre = nombre.trim();
        this.stock = stock;
        this.precio = precio;
        this.codigoQr = codigoQr;
    }

    /** Codigo QR por defecto, igual al que genera la app movil. */
    public static String codigoQrPorDefecto(String nombre) {
        return "PRODUCTO_" + nombre.trim().toUpperCase();
    }

    public void venderUnidades(int cantidad) {
        retirar(cantidad);
    }

    public void registrarSalida(int cantidad) {
        retirar(cantidad);
    }

    public void registrarEntrada(int cantidad) {
        validarCantidad(cantidad);
        this.stock += cantidad;
    }

    public void ajustarStock(int nuevoStock) {
        if (nuevoStock < 0) throw new IllegalArgumentException("El stock no puede ser negativo");
        this.stock = nuevoStock;
    }

    public void actualizarDatos(String nombre, BigDecimal precio) {
        if (nombre != null && !nombre.isBlank()) this.nombre = nombre.trim();
        if (precio != null) {
            if (precio.signum() < 0) throw new IllegalArgumentException("El precio no puede ser negativo");
            this.precio = precio;
        }
    }

    public boolean esStockBajo() {
        return stock <= UMBRAL_STOCK_BAJO;
    }

    public BigDecimal valorEnInventario() {
        return precio.multiply(BigDecimal.valueOf(stock));
    }

    private void retirar(int cantidad) {
        validarCantidad(cantidad);
        if (cantidad > stock) throw new StockInsuficienteException(nombre, stock, cantidad);
        this.stock -= cantidad;
    }

    private static void validarCantidad(int cantidad) {
        if (cantidad <= 0) throw new IllegalArgumentException("La cantidad debe ser mayor a cero");
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public int getStock() { return stock; }
    public BigDecimal getPrecio() { return precio; }
    public String getCodigoQr() { return codigoQr; }
}
