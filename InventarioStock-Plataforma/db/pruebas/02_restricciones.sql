-- 02_restricciones.sql  ·  Pruebas de integridad: cada caso intenta violar una regla y
-- debe ser RECHAZADO por la base. Todo corre en una transaccion que termina en ROLLBACK,
-- asi que no deja datos. Requiere el esquema cargado (sin importar si hay datos de prueba).
\set ON_ERROR_STOP on
\connect inventario_db
BEGIN;

CREATE TEMP TABLE resultados (prueba text, ok boolean);

-- Ejecuta una sentencia dentro de un subbloque; ok = true si la base la rechazo.
CREATE FUNCTION pg_temp.debe_fallar(prueba text, sentencia text) RETURNS void AS $$
BEGIN
  BEGIN
    EXECUTE sentencia;
    INSERT INTO resultados VALUES (prueba, false);       -- no fallo: mal
  EXCEPTION WHEN OTHERS THEN
    INSERT INTO resultados VALUES (prueba, true);        -- fallo: bien
  END;
END $$ LANGUAGE plpgsql;

CREATE FUNCTION pg_temp.debe_pasar(prueba text, sentencia text) RETURNS void AS $$
BEGIN
  BEGIN
    EXECUTE sentencia;
    INSERT INTO resultados VALUES (prueba, true);
  EXCEPTION WHEN OTHERS THEN
    INSERT INTO resultados VALUES (prueba || ' [' || SQLERRM || ']', false);
  END;
END $$ LANGUAGE plpgsql;

INSERT INTO productos (id, nombre, stock, precio, codigo_qr) OVERRIDING SYSTEM VALUE
VALUES (900001, 'Prueba', 10, 5.00, 'PRODUCTO_PRUEBA_BD');

-- productos
SELECT pg_temp.debe_pasar ('Producto valido se inserta',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES ('Otro', 0, 0, 'PRODUCTO_OTRO_BD')$$);
SELECT pg_temp.debe_fallar('RN-02: QR duplicado se rechaza',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES ('Dup', 1, 1, 'PRODUCTO_PRUEBA_BD')$$);
SELECT pg_temp.debe_fallar('RN-01: stock negativo se rechaza',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES ('Neg', -1, 1, 'QR_NEG')$$);
SELECT pg_temp.debe_fallar('RN-01: UPDATE que deja stock negativo se rechaza',
  $$UPDATE productos SET stock = stock - 11 WHERE id = 900001$$);
SELECT pg_temp.debe_fallar('Precio negativo se rechaza',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES ('P', 1, -0.01, 'QR_P')$$);
SELECT pg_temp.debe_fallar('Nombre vacio se rechaza',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES ('   ', 1, 1, 'QR_V')$$);
SELECT pg_temp.debe_fallar('Nombre nulo se rechaza',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES (NULL, 1, 1, 'QR_N')$$);
SELECT pg_temp.debe_fallar('Nombre de mas de 100 caracteres se rechaza',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES (repeat('x',101), 1, 1, 'QR_L')$$);
SELECT pg_temp.debe_fallar('Precio con mas de 8 enteros se rechaza (NUMERIC(10,2))',
  $$INSERT INTO productos (nombre, stock, precio, codigo_qr) VALUES ('Caro', 1, 1000000000, 'QR_C')$$);

-- movimientos
SELECT pg_temp.debe_pasar ('VENTA valida se inserta',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (900001, 'Prueba', 'VENTA', 2)$$);
SELECT pg_temp.debe_fallar('Tipo desconocido se rechaza',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (900001, 'Prueba', 'REGALO', 1)$$);
SELECT pg_temp.debe_fallar('VENTA con cantidad 0 se rechaza',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (900001, 'Prueba', 'VENTA', 0)$$);
SELECT pg_temp.debe_fallar('Cantidad negativa se rechaza',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (900001, 'Prueba', 'ENTRADA', -3)$$);
SELECT pg_temp.debe_pasar ('BAJA con cantidad 0 se permite',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (NULL, 'Prueba', 'BAJA', 0)$$);
SELECT pg_temp.debe_fallar('Movimiento de producto inexistente (FK) se rechaza',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (987654, 'Fantasma', 'ENTRADA', 1)$$);
SELECT pg_temp.debe_fallar('Movimiento sin nombre de producto se rechaza',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (900001, NULL, 'ENTRADA', 1)$$);
SELECT pg_temp.debe_pasar ('ref_cliente nuevo se acepta',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad, ref_cliente) VALUES (900001, 'Prueba', 'VENTA', 1, 'dev-bd-1')$$);
SELECT pg_temp.debe_fallar('ref_cliente repetido se rechaza (sync idempotente)',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad, ref_cliente) VALUES (900001, 'Prueba', 'VENTA', 1, 'dev-bd-1')$$);
SELECT pg_temp.debe_pasar ('Varios movimientos sin ref_cliente (NULL) conviven',
  $$INSERT INTO movimientos (producto_id, producto_nombre, tipo, cantidad) VALUES (900001, 'Prueba', 'ENTRADA', 1), (900001, 'Prueba', 'ENTRADA', 1)$$);

-- RN-03: al eliminar un producto el historial se conserva con producto_id NULL.
DELETE FROM productos WHERE id = 900001;
INSERT INTO resultados
SELECT 'RN-03: historial sobrevive a DELETE del producto (producto_id = NULL)',
       count(*) >= 4 AND count(*) FILTER (WHERE producto_nombre = 'Prueba' AND producto_id IS NULL) >= 4
FROM movimientos WHERE producto_nombre = 'Prueba';

SELECT CASE WHEN ok THEN 'PASS' ELSE 'FAIL' END AS resultado, prueba FROM resultados ORDER BY ok, prueba;
SELECT count(*) FILTER (WHERE ok) AS pasaron, count(*) FILTER (WHERE NOT ok) AS fallaron, count(*) AS total FROM resultados;
SELECT count(*) FILTER (WHERE NOT ok) AS fallas FROM resultados \gset
ROLLBACK;
\if :fallas
  \echo 'Hay pruebas de restricciones fallidas'
  \quit 1
\endif

-- auth_db
\connect auth_db
BEGIN;
CREATE TEMP TABLE resultados (prueba text, ok boolean);
CREATE FUNCTION pg_temp.debe_fallar(prueba text, sentencia text) RETURNS void AS $$
BEGIN
  BEGIN EXECUTE sentencia; INSERT INTO resultados VALUES (prueba, false);
  EXCEPTION WHEN OTHERS THEN INSERT INTO resultados VALUES (prueba, true); END;
END $$ LANGUAGE plpgsql;
SELECT pg_temp.debe_fallar('Rol invalido se rechaza',
  $$INSERT INTO usuarios (nombre_usuario, contrasena_hash, rol) VALUES ('x1', 'h', 'SUPERUSUARIO')$$);
SELECT pg_temp.debe_fallar('Hash nulo se rechaza',
  $$INSERT INTO usuarios (nombre_usuario, contrasena_hash, rol) VALUES ('x2', NULL, 'VENDEDOR')$$);
INSERT INTO usuarios (nombre_usuario, contrasena_hash, rol) VALUES ('usr_bd', 'h', 'VENDEDOR');
SELECT pg_temp.debe_fallar('Usuario duplicado se rechaza',
  $$INSERT INTO usuarios (nombre_usuario, contrasena_hash, rol) VALUES ('usr_bd', 'h', 'ADMINISTRADOR')$$);
SELECT pg_temp.debe_fallar('Nombre de usuario vacio se rechaza',
  $$INSERT INTO usuarios (nombre_usuario, contrasena_hash, rol) VALUES ('  ', 'h', 'VENDEDOR')$$);
SELECT CASE WHEN ok THEN 'PASS' ELSE 'FAIL' END AS resultado, prueba FROM resultados ORDER BY ok, prueba;
SELECT count(*) FILTER (WHERE NOT ok) AS fallas FROM resultados \gset
ROLLBACK;
\if :fallas
  \echo 'Hay pruebas de restricciones fallidas en auth_db'
  \quit 1
\endif
