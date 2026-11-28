-- 04_rendimiento.sql  ·  RNF-06: los listados deben responder en < 2 s con hasta 1,000 productos.
-- Carga 1,000 productos y 50,000 movimientos DENTRO de una transaccion y mide las
-- consultas que usa el servicio. Termina en ROLLBACK: no altera los datos existentes.
\connect inventario_db
BEGIN;
TRUNCATE movimientos, productos RESTART IDENTITY CASCADE;

INSERT INTO productos (nombre, stock, precio, codigo_qr)
SELECT 'Producto ' || g, (g * 7) % 300, round((5 + (g % 200))::numeric, 2), 'PRODUCTO_PERF_' || g
FROM generate_series(1, 1000) g;

INSERT INTO movimientos (producto_id, producto_nombre, codigo_qr, tipo, cantidad, fecha, usuario)
SELECT p.id, p.nombre, p.codigo_qr,
       (ARRAY['ENTRADA','SALIDA','VENTA','VENTA','VENTA'])[1 + (g % 5)],
       1 + (g % 9),
       now() - (g || ' minutes')::interval, 'vendedor'
FROM generate_series(1, 50000) g
JOIN productos p ON p.id = 1 + (g % 1000);

ANALYZE productos; ANALYZE movimientos;

\echo '--- Lista de productos (GET /productos): findAll + orden por nombre'
EXPLAIN (ANALYZE, COSTS OFF, TIMING ON, SUMMARY ON) SELECT * FROM productos ORDER BY lower(nombre);
\echo '--- Busqueda de producto por QR (GET /productos/qr/{codigo})'
EXPLAIN (ANALYZE, COSTS OFF, SUMMARY ON) SELECT * FROM productos WHERE codigo_qr = 'PRODUCTO_PERF_500';
\echo '--- Historial: 200 mas recientes (GET /movimientos)'
EXPLAIN (ANALYZE, COSTS OFF, SUMMARY ON) SELECT * FROM movimientos ORDER BY fecha DESC, id DESC LIMIT 200;
\echo '--- Historial filtrado por tipo VENTA'
EXPLAIN (ANALYZE, COSTS OFF, SUMMARY ON) SELECT * FROM movimientos WHERE tipo = 'VENTA' ORDER BY fecha DESC, id DESC LIMIT 200;
\echo '--- Dashboard: stock total, valor, stock bajo, mas vendido'
EXPLAIN (ANALYZE, COSTS OFF, SUMMARY ON)
SELECT count(*), sum(stock), sum(stock * precio), count(*) FILTER (WHERE stock <= 20) FROM productos;
EXPLAIN (ANALYZE, COSTS OFF, SUMMARY ON)
SELECT producto_nombre, sum(cantidad) FROM movimientos WHERE tipo = 'VENTA'
GROUP BY producto_nombre ORDER BY sum(cantidad) DESC LIMIT 1;
ROLLBACK;
