package com.inventario.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@SpringBootApplication
@EnableScheduling
public class AuthApplication {
    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }

    /** Borra a diario las sesiones vencidas o revocadas hace mas de 30 dias. */
    @Component
    static class LimpiezaDeSesiones {
        private final SesionService sesiones;

        LimpiezaDeSesiones(SesionService sesiones) {
            this.sesiones = sesiones;
        }

        @Scheduled(fixedDelay = 24 * 3600 * 1000L, initialDelay = 60_000L)
        void limpiar() {
            sesiones.limpiar();
        }
    }
}
