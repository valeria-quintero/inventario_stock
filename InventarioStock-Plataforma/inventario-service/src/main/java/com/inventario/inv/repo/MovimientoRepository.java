package com.inventario.inv.repo;

import com.inventario.inv.domain.Movimiento;
import com.inventario.inv.domain.TipoMovimiento;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MovimientoRepository extends JpaRepository<Movimiento, Long> {

    List<Movimiento> findAllByOrderByFechaDescIdDesc(Pageable pageable);

    List<Movimiento> findByTipoOrderByFechaDescIdDesc(TipoMovimiento tipo, Pageable pageable);

    boolean existsByRefCliente(String refCliente);

    @Modifying
    @Query("update Movimiento m set m.producto = null where m.producto.id = :id")
    void desvincularProducto(@Param("id") Long id);

    /** Cada fila: [nombre del producto, unidades vendidas]. Ordenado de mayor a menor. */
    @Query("select m.productoNombre, sum(m.cantidad) from Movimiento m "
            + "where m.tipo = com.inventario.inv.domain.TipoMovimiento.VENTA "
            + "group by m.productoNombre order by sum(m.cantidad) desc")
    List<Object[]> masVendidos(Pageable pageable);
}
