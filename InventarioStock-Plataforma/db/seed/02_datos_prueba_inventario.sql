-- 02_datos_prueba_inventario.sql  ·  Datos de prueba de inventario_db
-- Reinicia productos y movimientos (TRUNCATE) y carga 10 productos con su historial.
-- El stock de cada producto coincide con la reproduccion de sus movimientos
-- (se comprueba con db/pruebas/03_consistencia_stock.sql).
--
-- Resultado esperado del dashboard con estos datos:
--   total de productos = 10 · stock total = 613 · estado = Medio (201..1000)
--   productos con stock bajo (<= 20) = 3 (Te, Pan de caja, Frijol)
--   producto mas vendido = Leche entera (65 unidades)
\connect inventario_db

TRUNCATE movimientos, productos RESTART IDENTITY CASCADE;

INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES
  ('Cafe molido 500g',  60,  85.00, 'PRODUCTO_CAFE MOLIDO 500G'),
  ('Te de manzanilla',  10,  42.50, 'PRODUCTO_TE DE MANZANILLA'),
  ('Azucar 1kg',       160,  28.00, 'PRODUCTO_AZUCAR 1KG'),
  ('Leche entera 1L',  105,  26.50, 'PRODUCTO_LECHE ENTERA 1L'),
  ('Pan de caja',       15,  45.00, 'PRODUCTO_PAN DE CAJA'),
  ('Galletas Maria',    70,  19.90, 'PRODUCTO_GALLETAS MARIA'),
  ('Aceite 1L',         48,  54.00, 'PRODUCTO_ACEITE 1L'),
  ('Arroz 1kg',        115,  32.00, 'PRODUCTO_ARROZ 1KG'),
  ('Frijol 1kg',         0,  39.00, 'PRODUCTO_FRIJOL 1KG'),
  ('Jabon de barra',    30,  15.00, 'PRODUCTO_JABON DE BARRA');

-- Historial de movimientos de los productos vigentes.
INSERT INTO movimientos (producto_id, producto_nombre, codigo_qr, tipo, cantidad, fecha, usuario, ref_cliente)
SELECT p.id, p.nombre, p.codigo_qr, v.tipo, v.cantidad, v.fecha::timestamptz, v.usuario, v.ref_cliente
FROM (VALUES
  ('PRODUCTO_CAFE MOLIDO 500G',  'ALTA',     60, '2026-10-01 09:00:00-06', 'admin',    NULL),
  ('PRODUCTO_TE DE MANZANILLA',  'ALTA',     15, '2026-10-01 09:05:00-06', 'admin',    NULL),
  ('PRODUCTO_AZUCAR 1KG',        'ALTA',    200, '2026-10-01 09:10:00-06', 'admin',    NULL),
  ('PRODUCTO_LECHE ENTERA 1L',   'ALTA',    120, '2026-10-01 09:15:00-06', 'admin',    NULL),
  ('PRODUCTO_PAN DE CAJA',       'ALTA',     40, '2026-10-01 09:20:00-06', 'admin',    NULL),
  ('PRODUCTO_GALLETAS MARIA',    'ALTA',     80, '2026-10-01 09:25:00-06', 'admin',    NULL),
  ('PRODUCTO_ACEITE 1L',         'ALTA',     50, '2026-10-01 09:30:00-06', 'admin',    NULL),
  ('PRODUCTO_ARROZ 1KG',         'ALTA',    100, '2026-10-01 09:35:00-06', 'admin',    NULL),
  ('PRODUCTO_FRIJOL 1KG',        'ALTA',     20, '2026-10-01 09:40:00-06', 'admin',    NULL),
  ('PRODUCTO_JABON DE BARRA',    'ALTA',     35, '2026-10-01 09:45:00-06', 'admin',    NULL),

  ('PRODUCTO_CAFE MOLIDO 500G',  'VENTA',    12, '2026-10-02 10:30:00-06', 'vendedor', NULL),
  ('PRODUCTO_CAFE MOLIDO 500G',  'VENTA',     8, '2026-10-03 11:10:00-06', 'vendedor', 'android-demo-0001'),
  ('PRODUCTO_CAFE MOLIDO 500G',  'ENTRADA',  20, '2026-10-05 08:50:00-06', 'admin',    NULL),
  ('PRODUCTO_TE DE MANZANILLA',  'VENTA',     5, '2026-10-02 12:00:00-06', 'vendedor', NULL),
  ('PRODUCTO_AZUCAR 1KG',        'VENTA',    30, '2026-10-02 13:15:00-06', 'vendedor', NULL),
  ('PRODUCTO_AZUCAR 1KG',        'SALIDA',   10, '2026-10-04 16:00:00-06', 'admin',    NULL),
  ('PRODUCTO_LECHE ENTERA 1L',   'VENTA',    45, '2026-10-02 14:20:00-06', 'vendedor', NULL),
  ('PRODUCTO_LECHE ENTERA 1L',   'VENTA',    20, '2026-10-03 15:45:00-06', 'vendedor', 'android-demo-0002'),
  ('PRODUCTO_LECHE ENTERA 1L',   'ENTRADA',  50, '2026-10-05 09:00:00-06', 'admin',    NULL),
  ('PRODUCTO_PAN DE CAJA',       'VENTA',    25, '2026-10-03 09:30:00-06', 'vendedor', NULL),
  ('PRODUCTO_GALLETAS MARIA',    'VENTA',    10, '2026-10-04 12:40:00-06', 'vendedor', NULL),
  ('PRODUCTO_ACEITE 1L',         'AJUSTE',   48, '2026-10-06 17:00:00-06', 'admin',    NULL),
  ('PRODUCTO_ARROZ 1KG',         'VENTA',    15, '2026-10-04 10:05:00-06', 'vendedor', NULL),
  ('PRODUCTO_ARROZ 1KG',         'ENTRADA',  30, '2026-10-06 08:45:00-06', 'admin',    NULL),
  ('PRODUCTO_FRIJOL 1KG',        'VENTA',    20, '2026-10-05 13:00:00-06', 'vendedor', NULL),
  ('PRODUCTO_JABON DE BARRA',    'SALIDA',    5, '2026-10-06 18:10:00-06', 'admin',    NULL)
) AS v(codigo_qr, tipo, cantidad, fecha, usuario, ref_cliente)
JOIN productos p ON p.codigo_qr = v.codigo_qr;

-- Producto eliminado: su historial se conserva con producto_id = NULL (RN-03).
INSERT INTO movimientos (producto_id, producto_nombre, codigo_qr, tipo, cantidad, fecha, usuario) VALUES
  (NULL, 'Mermelada de fresa', 'PRODUCTO_MERMELADA DE FRESA', 'ALTA',  10, '2026-10-01 10:00:00-06', 'admin'),
  (NULL, 'Mermelada de fresa', 'PRODUCTO_MERMELADA DE FRESA', 'VENTA',  4, '2026-10-02 11:00:00-06', 'vendedor'),
  (NULL, 'Mermelada de fresa', 'PRODUCTO_MERMELADA DE FRESA', 'BAJA',   0, '2026-10-07 09:00:00-06', 'admin');
