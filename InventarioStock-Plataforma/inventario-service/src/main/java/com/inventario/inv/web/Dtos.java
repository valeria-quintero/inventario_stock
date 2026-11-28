package com.inventario.inv.web;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.Producto;
import com.inventario.inv.domain.TipoMovimiento;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class Dtos {
    private Dtos() {
    }

    public record ProductoRequest(@NotBlank @Size(max = 100) String nombre,
                                  @Min(0) int stock,
                                  @NotNull @DecimalMin("0.0") BigDecimal precio,
                                  String codigoQr) {
    }

    public record ProductoEdicion(@NotBlank @Size(max = 100) String nombre,
                                  @NotNull @DecimalMin("0.0") BigDecimal precio,
                                  @Min(0) Integer stock) {
    }

    public record ProductoResponse(Long id, String nombre, int stock, BigDecimal precio, String codigoQr, boolean stockBajo) {
        public static ProductoResponse de(Producto p) {
            return new ProductoResponse(p.getId(), p.getNombre(), p.getStock(), p.getPrecio(), p.getCodigoQr(), p.esStockBajo());
        }
    }

    public record MovimientoRequest(@NotNull Long productoId, @NotNull TipoMovimiento tipo, @Min(0) int cantidad) {
    }

    public record VentaRequest(@NotNull Long productoId, @Min(1) int cantidad) {
    }

    public record MovimientoResponse(Long id, Long productoId, String producto, String codigoQr,
                                     TipoMovimiento tipo, int cantidad, Instant fecha, String usuario) {
        public static MovimientoResponse de(Movimiento m) {
            Long pid = m.getProducto() == null ? null : m.getProducto().getId();
            return new MovimientoResponse(m.getId(), pid, m.getProductoNombre(), m.getCodigoQr(),
                    m.getTipo(), m.getCantidad(), m.getFecha(), m.getUsuario());
        }
    }

    public record SyncItem(@NotBlank String refCliente, @NotBlank String codigoQr, String nombre,
                           BigDecimal precio, @NotNull TipoMovimiento tipo, int cantidad, Long fecha) {
    }

    public record SyncRequest(@NotNull List<SyncItem> movimientos) {
    }

    public record SyncResultado(String refCliente, String estado, String detalle) {
    }

    public record SyncResponse(List<SyncResultado> resultados) {
    }

    public record DashboardResponse(long totalProductos, long stockTotal, BigDecimal valorInventario,
                                    String estadoInventario, String productoMasVendido, long productosStockBajo) {
    }

    public record ErrorResponse(String mensaje) {
    }
}
