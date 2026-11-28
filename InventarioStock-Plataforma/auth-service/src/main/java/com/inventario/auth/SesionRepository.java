package com.inventario.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SesionRepository extends JpaRepository<SesionUsuario, UUID> {

    Optional<SesionUsuario> findByRefreshHash(String refreshHash);

    Optional<SesionUsuario> findByAnteriorHash(String anteriorHash);

    List<SesionUsuario> findByUsuarioIdAndRevocadaFalseAndExpiraAfterOrderByUltimoUsoDesc(Long usuarioId, Instant ahora);

    List<SesionUsuario> findByRevocadaFalseAndExpiraAfterOrderByUltimoUsoDesc(Instant ahora);

    @Query("select s.id from SesionUsuario s where s.usuarioId = :usuarioId and s.revocada = false and s.expira > :ahora")
    List<UUID> idsVigentesDe(Long usuarioId, Instant ahora);

    @Modifying
    @Query("delete from SesionUsuario s where s.expira < :limite or (s.revocada = true and s.ultimoUso < :limite)")
    int borrarAntiguas(Instant limite);
}
