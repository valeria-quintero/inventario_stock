package com.inventario.inv;

import com.inventario.inv.service.CatalogoService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CatalogoServiceTest {

    private final CatalogoService servicio = new CatalogoService();

    @Test
    void interpretaUnaBusquedaYDescartaProductosSinNombre() throws Exception {
        var r = servicio.interpretar("""
                {"products":[
                 {"code":"7501055300075","product_name":"Leche entera","brands":"Lala,Otra","quantity":"1 L"},
                 {"code":"123","product_name":""},
                 {"product_name":"Sin codigo"}]}""");
        assertEquals(1, r.size());
        assertEquals("7501055300075", r.get(0).codigoBarras());
        assertEquals("Lala", r.get(0).marca());
        assertEquals("1 L", r.get(0).cantidad());
    }

    @Test
    void interpretaUnProductoPorCodigoDeBarras() throws Exception {
        var r = servicio.interpretar("{\"status\":1,\"product\":{\"code\":\"8410\",\"product_name\":\"Galletas\"}}");
        assertEquals("Galletas", r.get(0).nombre());
    }

    @Test
    void unaRespuestaSinProductosDaListaVacia() throws Exception {
        assertTrue(servicio.interpretar("{\"status\":0}").isEmpty());
    }

    @Test
    void rechazaTextosMuyCortosOMuyLargos() {
        assertThrows(IllegalArgumentException.class, () -> servicio.buscar("a"));
        assertThrows(IllegalArgumentException.class, () -> servicio.buscar("x".repeat(81)));
        assertThrows(IllegalArgumentException.class, () -> servicio.buscar(null));
    }
}
