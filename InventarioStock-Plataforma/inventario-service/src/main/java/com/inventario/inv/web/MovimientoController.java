package com.inventario.inv.web;

import com.inventario.inv.domain.TipoMovimiento;
import com.inventario.inv.security.Sesion;
import com.inventario.inv.service.MovimientoService;
import com.inventario.inv.service.ReporteService;
import com.inventario.inv.service.SyncService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class MovimientoController {

    private final MovimientoService movimientos;
    private final SyncService sync;
    private final ReporteService reportes;

    public MovimientoController(MovimientoService movimientos, SyncService sync, ReporteService reportes) {
        this.movimientos = movimientos;
        this.sync = sync;
        this.reportes = reportes;
    }

    /** Entrada, salida o ajuste (administrador). */
    @PostMapping("/movimientos")
    public ResponseEntity<Dtos.MovimientoResponse> registrar(@Valid @RequestBody Dtos.MovimientoRequest req, HttpServletRequest http) {
        Sesion s = Sesion.de(http);
        s.requerirAdministrador();
        var m = movimientos.registrar(req.productoId(), req.tipo(), req.cantidad(), s.usuario());
        return ResponseEntity.status(HttpStatus.CREATED).body(Dtos.MovimientoResponse.de(m));
    }

    /** Venta (administrador o vendedor). */
    @PostMapping("/ventas")
    public ResponseEntity<Dtos.MovimientoResponse> vender(@Valid @RequestBody Dtos.VentaRequest req, HttpServletRequest http) {
        Sesion s = Sesion.de(http);
        var m = movimientos.vender(req.productoId(), req.cantidad(), s.usuario());
        return ResponseEntity.status(HttpStatus.CREATED).body(Dtos.MovimientoResponse.de(m));
    }

    @GetMapping("/movimientos")
    public List<Dtos.MovimientoResponse> historial(@RequestParam(required = false) TipoMovimiento tipo,
                                                   @RequestParam(defaultValue = "200") int limite,
                                                   HttpServletRequest http) {
        Sesion.de(http).requerirAdministrador();
        return movimientos.listar(tipo, limite).stream().map(Dtos.MovimientoResponse::de).toList();
    }

    @GetMapping("/reportes/dashboard")
    public Dtos.DashboardResponse dashboard(HttpServletRequest http) {
        Sesion.de(http).requerirAdministrador();
        return reportes.dashboard();
    }

    /** Sincronizacion desde la app movil: recibe movimientos pendientes (cualquier rol). */
    @PostMapping("/sync/movimientos")
    public Dtos.SyncResponse sincronizar(@Valid @RequestBody Dtos.SyncRequest req, HttpServletRequest http) {
        Sesion s = Sesion.de(http);
        return new Dtos.SyncResponse(sync.procesar(req.movimientos(), s.usuario(), s.esAdministrador()));
    }
}
