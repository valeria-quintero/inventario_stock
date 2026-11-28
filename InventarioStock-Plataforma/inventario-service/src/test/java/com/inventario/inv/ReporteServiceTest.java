package com.inventario.inv;

import com.inventario.inv.service.ReporteService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReporteServiceTest {
    @Test
    void estadoDelInventarioSegunUmbrales() {
        assertEquals("Saludable", ReporteService.estadoInventario(1001));
        assertEquals("Medio", ReporteService.estadoInventario(1000));
        assertEquals("Medio", ReporteService.estadoInventario(201));
        assertEquals("Bajo", ReporteService.estadoInventario(200));
        assertEquals("Bajo", ReporteService.estadoInventario(0));
    }
}
