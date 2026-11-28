package com.inventario.inv.repo;

import com.inventario.inv.domain.Producto;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProductoRepository extends JpaRepository<Producto, Long> {

    Optional<Producto> findByCodigoQr(String codigoQr);

    boolean existsByCodigoQr(String codigoQr);

    long countByStockLessThanEqual(int stock);

    /** Bloqueo pesimista: evita que dos ventas simultaneas dejen el stock en negativo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Producto p where p.id = :id")
    Optional<Producto> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Producto p where p.codigoQr = :codigo")
    Optional<Producto> findByCodigoQrForUpdate(@Param("codigo") String codigo);
}
