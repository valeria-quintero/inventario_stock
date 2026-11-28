package com.inventario.inv.service;

import com.inventario.inv.domain.Producto;
import com.inventario.inv.repo.MovimientoRepository;
import com.inventario.inv.repo.ProductoRepository;
import com.inventario.inv.web.Dtos;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ReporteService {

    private final ProductoRepository productos;
    private final MovimientoRepository movimientos;

    public ReporteService(ProductoRepository productos, MovimientoRepository movimientos) {
        this.productos = productos;
        this.movimientos = movimientos;
    }

    /** RN-05: mas de 1000 saludable; de 201 a 1000 medio; 200 o menos bajo. */
    public static String estadoInventario(long stockTotal) {
        if (stockTotal > 1000) return "Saludable";
        if (stockTotal > 200) return "Medio";
        return "Bajo";
    }

    /** CU-10: indicadores del dashboard (RN-04 a RN-07). */
    @Transactional(readOnly = true)
    public Dtos.DashboardResponse dashboard() {
        List<Producto> lista = productos.findAll();
        long stockTotal = lista.stream().mapToLong(Producto::getStock).sum();
        BigDecimal valor = lista.stream().map(Producto::valorEnInventario).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Object[]> top = movimientos.masVendidos(PageRequest.of(0, 1));
        String masVendido = top.isEmpty() ? "Sin datos" : String.valueOf(top.get(0)[0]);
        return new Dtos.DashboardResponse(lista.size(), stockTotal, valor, estadoInventario(stockTotal),
                masVendido, productos.countByStockLessThanEqual(Producto.UMBRAL_STOCK_BAJO));
    }
}
