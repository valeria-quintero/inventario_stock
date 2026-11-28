-- 03_consistencia_stock.sql  ·  Reproduce el historial y lo compara con el stock guardado.
-- Regla: ALTA/ENTRADA suman; SALIDA/VENTA restan; AJUSTE fija el stock al valor indicado.
-- Debe devolver 0 filas: cada fila es un producto cuyo stock NO coincide con su historial.
\connect inventario_db

WITH ordenados AS (
  SELECT m.*, row_number() OVER (PARTITION BY producto_id ORDER BY fecha, id) AS n
  FROM movimientos m WHERE producto_id IS NOT NULL
), ult_ajuste AS (
  SELECT producto_id, max(n) AS n FROM ordenados WHERE tipo = 'AJUSTE' GROUP BY producto_id
), calculado AS (
  SELECT o.producto_id,
         COALESCE((SELECT a.cantidad FROM ordenados a JOIN ult_ajuste u
                    ON u.producto_id = a.producto_id AND u.n = a.n
                   WHERE a.producto_id = o.producto_id), 0)
         + COALESCE(SUM(CASE WHEN o.tipo IN ('ALTA','ENTRADA') THEN o.cantidad
                             WHEN o.tipo IN ('SALIDA','VENTA') THEN -o.cantidad ELSE 0 END)
                    FILTER (WHERE o.n > COALESCE(u.n, 0)), 0) AS stock_esperado
  FROM ordenados o LEFT JOIN ult_ajuste u ON u.producto_id = o.producto_id
  GROUP BY o.producto_id, u.n
)
SELECT p.id, p.nombre, p.stock AS stock_guardado, c.stock_esperado
FROM productos p LEFT JOIN calculado c ON c.producto_id = p.id
WHERE p.stock IS DISTINCT FROM c.stock_esperado;
