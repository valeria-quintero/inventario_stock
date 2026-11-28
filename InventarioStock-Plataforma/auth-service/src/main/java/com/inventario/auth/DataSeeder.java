package com.inventario.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** Crea usuarios de demostracion la primera vez que se levanta el servicio. */
@Component
public class DataSeeder implements CommandLineRunner {

    private final AuthService servicio;
    private final UsuarioRepository repo;
    private final String passAdmin;
    private final String passVendedor;

    public DataSeeder(AuthService servicio, UsuarioRepository repo,
                      @Value("${app.seed.admin-password}") String passAdmin,
                      @Value("${app.seed.vendedor-password}") String passVendedor) {
        this.servicio = servicio;
        this.repo = repo;
        this.passAdmin = passAdmin;
        this.passVendedor = passVendedor;
    }

    @Override
    public void run(String... args) {
        if (!repo.existsByNombreUsuario("admin")) {
            servicio.crear("admin", passAdmin, Rol.ADMINISTRADOR);
        }
        if (!repo.existsByNombreUsuario("vendedor")) {
            servicio.crear("vendedor", passVendedor, Rol.VENDEDOR);
        }
    }
}
