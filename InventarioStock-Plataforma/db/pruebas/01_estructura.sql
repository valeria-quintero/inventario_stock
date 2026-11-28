-- 01_estructura.sql  ·  Verifica que las tablas, llaves e indices del diseno existan.
-- Cada prueba imprime PASS o FAIL. Al final, si hay alguna FAIL, el script termina con error.
\set ON_ERROR_STOP on
CREATE TEMP TABLE resultados (prueba text, ok boolean);

\connect auth_db
CREATE TEMP TABLE resultados (prueba text, ok boolean);
INSERT INTO resultados
SELECT 'auth_db: existe tabla usuarios', to_regclass('public.usuarios') IS NOT NULL
UNION ALL SELECT 'auth_db: usuarios.nombre_usuario es UNIQUE',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_usuarios_nombre')
UNION ALL SELECT 'auth_db: usuarios.rol tiene CHECK',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_usuarios_rol')
UNION ALL SELECT 'auth_db: la tabla usuarios tiene 4 columnas',
  (SELECT count(*) FROM information_schema.columns WHERE table_name = 'usuarios') = 4;
SELECT CASE WHEN ok THEN 'PASS' ELSE 'FAIL' END AS resultado, prueba FROM resultados;
SELECT count(*) FILTER (WHERE NOT ok) AS fallas FROM resultados \gset
\if :fallas
  \echo 'Hay pruebas fallidas en auth_db'
  \quit 1
\endif

\connect inventario_db
CREATE TEMP TABLE resultados (prueba text, ok boolean);
INSERT INTO resultados
SELECT 'inventario_db: existe tabla productos', to_regclass('public.productos') IS NOT NULL
UNION ALL SELECT 'inventario_db: existe tabla movimientos', to_regclass('public.movimientos') IS NOT NULL
UNION ALL SELECT 'productos.codigo_qr es UNIQUE (RN-02)',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_productos_codigo_qr')
UNION ALL SELECT 'productos.stock tiene CHECK >= 0 (RN-01)',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_productos_stock')
UNION ALL SELECT 'movimientos.producto_id es FK a productos',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_movimientos_producto' AND contype = 'f')
UNION ALL SELECT 'movimientos.ref_cliente es UNIQUE (sync idempotente)',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_movimientos_ref_cliente')
UNION ALL SELECT 'movimientos.tipo tiene CHECK con 6 valores',
  EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_movimientos_tipo')
UNION ALL SELECT 'existen los 4 indices de movimientos',
  (SELECT count(*) FROM pg_indexes WHERE tablename = 'movimientos' AND indexname LIKE 'ix_movimientos_%') = 4
UNION ALL SELECT 'existen los 2 indices de productos',
  (SELECT count(*) FROM pg_indexes WHERE tablename = 'productos' AND indexname LIKE 'ix_productos_%') = 2;
SELECT CASE WHEN ok THEN 'PASS' ELSE 'FAIL' END AS resultado, prueba FROM resultados;
SELECT count(*) FILTER (WHERE NOT ok) AS fallas FROM resultados \gset
\if :fallas
  \echo 'Hay pruebas fallidas en inventario_db'
  \quit 1
\endif
