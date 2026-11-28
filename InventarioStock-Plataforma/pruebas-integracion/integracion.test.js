'use strict';
/*
 * Pruebas de INTEGRACION front <-> back (entrega del 18/Nov).
 * Atacan el stack real por el API Gateway (nginx -> auth-service / inventario-service -> PostgreSQL),
 * con las mismas rutas, cabeceras y cuerpos que usan el cliente web y la app Android.
 *
 *   docker compose up --build -d
 *   cd pruebas-integracion && npm test            (BASE_URL=http://localhost:8080 por defecto)
 *
 * Cada corrida crea productos con nombre unico ("ITEST <sufijo>-n") y los elimina al terminar.
 * Quedan en el historial sus movimientos (ALTA/VENTA/BAJA) y los usuarios creados: para volver a
 * los datos de demostracion, reinicia con `docker compose down -v` o re-aplica db/seed.
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const { BASE, ADMIN, VENDEDOR, http, login, corrida, nombreUnico, crearProducto, obtener } = require('./ayudas');

const creados = [];           // ids a limpiar al final
let admin, vendedor;          // sesiones (respuesta del login)
const A = () => admin.token;
const V = () => vendedor.token;
const nuevo = async (opts) => { const p = await crearProducto(A(), opts); creados.push(p.id); return p; };

test.before(async () => {
  admin = await login(ADMIN);
  vendedor = await login(VENDEDOR);
});

test.after(async () => {
  for (const id of creados) await http('DELETE', '/api/productos/' + id, { token: A() });
});

// ---------------------------------------------------------------- Gateway y cliente web
test('GATEWAY: sirve el cliente web (index, js y css)', async () => {
  const idx = await http('GET', '/');
  assert.equal(idx.status, 200);
  assert.match(idx.texto, /InventarioStock/);
  assert.equal((await http('GET', '/app.js')).status, 200);
  assert.equal((await http('GET', '/styles.css')).status, 200);
});

test('GATEWAY: enruta /auth/ y /api/ a servicios distintos', async () => {
  assert.equal((await http('POST', '/auth/login', { cuerpo: ADMIN })).status, 200);
  assert.equal((await http('GET', '/api/productos', { token: A() })).status, 200);
});

// ---------------------------------------------------------------- Autenticacion (CU-01, RF-01, RNF-04)
test('AUTH: login correcto devuelve token, usuario, rol y vigencia', () => {
  assert.ok(admin.token.split('.').length === 3, 'el token debe ser un JWT');
  assert.equal(admin.usuario, ADMIN.usuario);
  assert.equal(admin.rol, 'ADMINISTRADOR');
  assert.ok(admin.expiraEnSegundos > 0);
  assert.equal(vendedor.rol, 'VENDEDOR');
});

test('AUTH: credenciales incorrectas -> 401 con mensaje', async () => {
  const r = await http('POST', '/auth/login', { cuerpo: { usuario: ADMIN.usuario, password: 'incorrecta' } });
  assert.equal(r.status, 401);
  assert.match(r.datos.mensaje, /incorrectos/i);
});

test('AUTH: usuario inexistente -> 401', async () => {
  assert.equal((await http('POST', '/auth/login', { cuerpo: { usuario: 'nadie-' + corrida, password: 'x12345' } })).status, 401);
});

test('AUTH: cuerpo incompleto -> 400', async () => {
  assert.equal((await http('POST', '/auth/login', { cuerpo: { usuario: '' } })).status, 400);
});

test('AUTH: la respuesta del login no expone la contrasena ni su hash', () => {
  const texto = JSON.stringify(admin);
  assert.ok(!texto.includes(ADMIN.password));
  assert.ok(!/hash|\$2[aby]\$/i.test(texto));
});

test('AUTH: /auth/me devuelve la sesion del token', async () => {
  const r = await http('GET', '/auth/me', { token: V() });
  assert.equal(r.status, 200);
  assert.equal(r.datos.usuario, VENDEDOR.usuario);
  assert.equal(r.datos.rol, 'VENDEDOR');
});

test('AUTH: /api sin token -> 401; con token alterado -> 401', async () => {
  assert.equal((await http('GET', '/api/productos')).status, 401);
  const alterado = A().slice(0, -3) + (A().endsWith('aaa') ? 'bbb' : 'aaa');
  assert.equal((await http('GET', '/api/productos', { token: alterado })).status, 401);
  assert.equal((await http('GET', '/api/productos', { token: 'basura' })).status, 401);
});

test('AUTH: el token del auth-service lo acepta el inventario-service (mismo secreto)', async () => {
  assert.equal((await http('GET', '/api/productos', { token: V() })).status, 200);
});

test('AUTH: solo el administrador crea usuarios; el nuevo usuario puede entrar (RF-17)', async () => {
  const usuario = 'itest_' + corrida.toLowerCase();
  const password = 'clave-' + corrida;
  assert.equal((await http('POST', '/auth/usuarios', { token: V(), cuerpo: { usuario, password, rol: 'VENDEDOR' } })).status, 403);
  assert.equal((await http('POST', '/auth/usuarios')).status, 401);
  const ok = await http('POST', '/auth/usuarios', { token: A(), cuerpo: { usuario, password, rol: 'VENDEDOR' } });
  assert.equal(ok.status, 201);
  assert.equal(ok.datos.rol, 'VENDEDOR');
  assert.equal((await http('POST', '/auth/usuarios', { token: A(), cuerpo: { usuario, password, rol: 'VENDEDOR' } })).status, 409);
  assert.equal((await login({ usuario, password })).rol, 'VENDEDOR');
});

// ---------------------------------------------------------------- Roles (RF-17)
test('ROLES: el vendedor consulta productos, QR y ventas', async () => {
  const p = await nuevo({ stock: 5 });
  assert.equal((await http('GET', '/api/productos', { token: V() })).status, 200);
  assert.equal((await http('GET', '/api/productos/' + p.id, { token: V() })).status, 200);
  assert.equal((await http('GET', '/api/productos/qr/' + encodeURIComponent(p.codigoQr), { token: V() })).status, 200);
  assert.equal((await http('POST', '/api/ventas', { token: V(), cuerpo: { productoId: p.id, cantidad: 1 } })).status, 201);
});

test('ROLES: el vendedor NO puede crear, editar, eliminar, mover stock ni ver historial/dashboard (403)', async () => {
  const p = await nuevo();
  const cs = { token: V() };
  assert.equal((await http('POST', '/api/productos', { ...cs, cuerpo: { nombre: nombreUnico(), stock: 1, precio: 1 } })).status, 403);
  assert.equal((await http('PUT', '/api/productos/' + p.id, { ...cs, cuerpo: { nombre: 'x', precio: 1 } })).status, 403);
  assert.equal((await http('DELETE', '/api/productos/' + p.id, cs)).status, 403);
  assert.equal((await http('POST', '/api/movimientos', { ...cs, cuerpo: { productoId: p.id, tipo: 'ENTRADA', cantidad: 1 } })).status, 403);
  assert.equal((await http('GET', '/api/movimientos', cs)).status, 403);
  assert.equal((await http('GET', '/api/reportes/dashboard', cs)).status, 403);
  assert.equal((await obtener(A(), p.id)).stock, 10, 'el rechazo no debe modificar datos');
});

// ---------------------------------------------------------------- Productos (CU-03..CU-06, RF-03..RF-06)
test('PRODUCTOS: alta -> 201, QR automatico unico y movimiento ALTA (RF-03, RF-04, RN-03)', async () => {
  const nombre = nombreUnico();
  const p = await nuevo({ nombre, stock: 7, precio: 12.5 });
  assert.equal(p.nombre, nombre);
  assert.equal(p.stock, 7);
  assert.equal(p.precio, 12.5);
  assert.equal(p.codigoQr, 'PRODUCTO_' + nombre.toUpperCase());
  const hist = (await http('GET', '/api/movimientos?tipo=ALTA&limite=50', { token: A() })).datos;
  const alta = hist.find((m) => m.producto === nombre);
  assert.ok(alta, 'debe existir el movimiento ALTA');
  assert.equal(alta.cantidad, 7);
  assert.equal(alta.usuario, ADMIN.usuario);
});

test('PRODUCTOS: nombre repetido -> 409 (RN-02) y no crea otro producto', async () => {
  const p = await nuevo();
  const r = await http('POST', '/api/productos', { token: A(), cuerpo: { nombre: p.nombre, stock: 1, precio: 1 } });
  assert.equal(r.status, 409);
  const lista = (await http('GET', '/api/productos', { token: A() })).datos;
  assert.equal(lista.filter((x) => x.nombre === p.nombre).length, 1);
});

test('PRODUCTOS: validaciones -> 400 (nombre vacio, stock negativo, precio negativo o ausente)', async () => {
  const post = (cuerpo) => http('POST', '/api/productos', { token: A(), cuerpo });
  assert.equal((await post({ nombre: '', stock: 1, precio: 1 })).status, 400);
  assert.equal((await post({ nombre: nombreUnico(), stock: -1, precio: 1 })).status, 400);
  assert.equal((await post({ nombre: nombreUnico(), stock: 1, precio: -5 })).status, 400);
  assert.equal((await post({ nombre: nombreUnico(), stock: 1 })).status, 400);
  assert.equal((await post({ nombre: 'x'.repeat(101), stock: 1, precio: 1 })).status, 400);
});

test('PRODUCTOS: consulta por id y por QR; inexistentes -> 404 (CU-12)', async () => {
  const p = await nuevo();
  assert.equal((await http('GET', '/api/productos/' + p.id, { token: A() })).datos.nombre, p.nombre);
  const porQr = await http('GET', '/api/productos/qr/' + encodeURIComponent(p.codigoQr), { token: A() });
  assert.equal(porQr.status, 200);
  assert.equal(porQr.datos.id, p.id);
  assert.equal((await http('GET', '/api/productos/qr/NO_EXISTE_' + corrida, { token: A() })).status, 404);
  assert.equal((await http('GET', '/api/productos/999999999', { token: A() })).status, 404);
});

test('PRODUCTOS: el listado incluye el producto y marca stock bajo (RN-04: <= 20)', async () => {
  const bajo = await nuevo({ stock: 20 });
  const ok = await nuevo({ stock: 21 });
  const lista = (await http('GET', '/api/productos', { token: A() })).datos;
  assert.equal(lista.find((x) => x.id === bajo.id).stockBajo, true);
  assert.equal(lista.find((x) => x.id === ok.id).stockBajo, false);
});

test('PRODUCTOS: editar nombre y precio; si cambia el stock queda un AJUSTE (CU-05)', async () => {
  const p = await nuevo({ stock: 10, precio: 5 });
  const nombre = nombreUnico('ITEST-EDIT');
  const r = await http('PUT', '/api/productos/' + p.id, { token: A(), cuerpo: { nombre, precio: 9.99, stock: 33 } });
  assert.equal(r.status, 200);
  assert.equal(r.datos.nombre, nombre);
  assert.equal(r.datos.precio, 9.99);
  assert.equal(r.datos.stock, 33);
  const ajustes = (await http('GET', '/api/movimientos?tipo=AJUSTE&limite=50', { token: A() })).datos;
  assert.ok(ajustes.some((m) => m.producto === nombre && m.cantidad === 33));
  assert.equal((await http('PUT', '/api/productos/999999999', { token: A(), cuerpo: { nombre: 'x', precio: 1 } })).status, 404);
});

test('PRODUCTOS: eliminar -> 204, desaparece, y su historial se conserva con BAJA (CU-06, RN-03)', async () => {
  const p = await nuevo({ stock: 3 });
  await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 1 } });
  assert.equal((await http('DELETE', '/api/productos/' + p.id, { token: A() })).status, 204);
  assert.equal((await http('GET', '/api/productos/' + p.id, { token: A() })).status, 404);
  assert.equal((await http('DELETE', '/api/productos/' + p.id, { token: A() })).status, 404);
  const hist = (await http('GET', '/api/movimientos?limite=1000', { token: A() })).datos.filter((m) => m.producto === p.nombre);
  const tipos = hist.map((m) => m.tipo);
  assert.ok(tipos.includes('ALTA') && tipos.includes('VENTA') && tipos.includes('BAJA'), 'historial: ' + tipos);
  creados.splice(creados.indexOf(p.id), 1);
});

// ---------------------------------------------------------------- Movimientos (CU-07, RF-07, RF-10)
test('MOVIMIENTOS: entrada suma y salida resta, ambas quedan en el historial', async () => {
  const p = await nuevo({ stock: 10 });
  const e = await http('POST', '/api/movimientos', { token: A(), cuerpo: { productoId: p.id, tipo: 'ENTRADA', cantidad: 15 } });
  assert.equal(e.status, 201);
  assert.equal(e.datos.tipo, 'ENTRADA');
  assert.equal((await obtener(A(), p.id)).stock, 25);
  const s = await http('POST', '/api/movimientos', { token: A(), cuerpo: { productoId: p.id, tipo: 'SALIDA', cantidad: 5 } });
  assert.equal(s.status, 201);
  assert.equal((await obtener(A(), p.id)).stock, 20);
  const hist = (await http('GET', '/api/movimientos?limite=100', { token: A() })).datos.filter((m) => m.producto === p.nombre);
  assert.deepEqual(hist.map((m) => m.tipo).sort(), ['ALTA', 'ENTRADA', 'SALIDA']);
  assert.ok(hist.every((m) => m.fecha && !Number.isNaN(Date.parse(m.fecha))), 'cada movimiento lleva fecha');
});

test('MOVIMIENTOS: salida mayor al stock -> 409 y el stock no cambia (RN-01)', async () => {
  const p = await nuevo({ stock: 4 });
  const r = await http('POST', '/api/movimientos', { token: A(), cuerpo: { productoId: p.id, tipo: 'SALIDA', cantidad: 5 } });
  assert.equal(r.status, 409);
  assert.equal((await obtener(A(), p.id)).stock, 4);
});

test('MOVIMIENTOS: cantidad cero, tipo no permitido o producto inexistente -> 400/404', async () => {
  const p = await nuevo();
  const post = (cuerpo) => http('POST', '/api/movimientos', { token: A(), cuerpo });
  assert.equal((await post({ productoId: p.id, tipo: 'ENTRADA', cantidad: 0 })).status, 400);
  assert.equal((await post({ productoId: p.id, tipo: 'VENTA', cantidad: 1 })).status, 400);
  assert.equal((await post({ productoId: p.id, tipo: 'INVENTADO', cantidad: 1 })).status, 400);
  assert.equal((await post({ productoId: 999999999, tipo: 'ENTRADA', cantidad: 1 })).status, 404);
  assert.equal((await obtener(A(), p.id)).stock, 10);
});

test('HISTORIAL: filtra por tipo, respeta el limite y va del mas reciente al mas antiguo (CU-09)', async () => {
  const p = await nuevo({ stock: 10 });
  await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 1 } });
  await http('POST', '/api/movimientos', { token: A(), cuerpo: { productoId: p.id, tipo: 'ENTRADA', cantidad: 1 } });
  const ventas = (await http('GET', '/api/movimientos?tipo=VENTA&limite=20', { token: A() })).datos;
  assert.ok(ventas.length >= 1 && ventas.every((m) => m.tipo === 'VENTA'));
  const dos = (await http('GET', '/api/movimientos?limite=2', { token: A() })).datos;
  assert.equal(dos.length, 2);
  assert.equal(dos[0].tipo, 'ENTRADA', 'el mas reciente va primero');
  const fechas = (await http('GET', '/api/movimientos?limite=50', { token: A() })).datos.map((m) => Date.parse(m.fecha));
  assert.deepEqual(fechas, [...fechas].sort((a, b) => b - a));
});

// ---------------------------------------------------------------- Ventas (CU-08, RF-08, RF-09, RN-01, RNF-07)
test('VENTAS: descuenta stock, devuelve 201 con el movimiento y registra al usuario', async () => {
  const p = await nuevo({ stock: 10 });
  const r = await http('POST', '/api/ventas', { token: V(), cuerpo: { productoId: p.id, cantidad: 3 } });
  assert.equal(r.status, 201);
  assert.equal(r.datos.tipo, 'VENTA');
  assert.equal(r.datos.cantidad, 3);
  assert.equal(r.datos.usuario, VENDEDOR.usuario);
  assert.equal((await obtener(A(), p.id)).stock, 7);
});

test('VENTAS: cantidad mayor al stock -> 409 "Stock insuficiente" y no se modifica nada', async () => {
  const p = await nuevo({ stock: 2 });
  const r = await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 3 } });
  assert.equal(r.status, 409);
  assert.match(r.datos.mensaje, /stock insuficiente/i);
  assert.equal((await obtener(A(), p.id)).stock, 2);
  const ventas = (await http('GET', '/api/movimientos?tipo=VENTA&limite=1000', { token: A() })).datos.filter((m) => m.producto === p.nombre);
  assert.equal(ventas.length, 0, 'una venta rechazada no deja movimiento');
});

test('VENTAS: producto inexistente -> 404; cantidad invalida -> 400; sin token -> 401', async () => {
  const p = await nuevo();
  assert.equal((await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: 999999999, cantidad: 1 } })).status, 404);
  assert.equal((await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 0 } })).status, 400);
  assert.equal((await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: -2 } })).status, 400);
  assert.equal((await http('POST', '/api/ventas', { cuerpo: { productoId: p.id, cantidad: 1 } })).status, 401);
});

test('VENTAS: vender exactamente todo el stock es valido y deja 0', async () => {
  const p = await nuevo({ stock: 3 });
  assert.equal((await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 3 } })).status, 201);
  assert.equal((await obtener(A(), p.id)).stock, 0);
  assert.equal((await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 1 } })).status, 409);
});

test('VENTAS: ventas simultaneas nunca venden de mas (bloqueo + transaccion, RN-01/RNF-07)', async () => {
  const p = await nuevo({ stock: 5 });
  const intentos = 12;
  const rs = await Promise.all(Array.from({ length: intentos }, (_, i) =>
    http('POST', '/api/ventas', { token: i % 2 ? A() : V(), cuerpo: { productoId: p.id, cantidad: 1 } })));
  const ok = rs.filter((r) => r.status === 201).length;
  const rechazadas = rs.filter((r) => r.status === 409).length;
  assert.equal(ok, 5, 'solo 5 ventas caben en el stock');
  assert.equal(rechazadas, intentos - 5);
  assert.equal((await obtener(A(), p.id)).stock, 0);
  const ventas = (await http('GET', '/api/movimientos?tipo=VENTA&limite=1000', { token: A() })).datos.filter((m) => m.producto === p.nombre);
  assert.equal(ventas.length, 5, 'una venta por cada descuento de stock');
});

// ---------------------------------------------------------------- Dashboard (CU-10, RF-12, RN-04..RN-07)
test('DASHBOARD: los indicadores coinciden con lo que hay en la lista de productos', async () => {
  await nuevo({ stock: 20, precio: 10 });
  const lista = (await http('GET', '/api/productos', { token: A() })).datos;
  const d = (await http('GET', '/api/reportes/dashboard', { token: A() })).datos;
  const stockTotal = lista.reduce((s, p) => s + p.stock, 0);
  const valor = lista.reduce((s, p) => s + p.stock * p.precio, 0);
  assert.equal(d.totalProductos, lista.length);
  assert.equal(d.stockTotal, stockTotal);
  assert.ok(Math.abs(d.valorInventario - valor) < 0.01, `valor ${d.valorInventario} vs ${valor}`);
  assert.equal(d.productosStockBajo, lista.filter((p) => p.stock <= 20).length);
  assert.equal(d.estadoInventario, stockTotal > 1000 ? 'Saludable' : stockTotal > 200 ? 'Medio' : 'Bajo');
  assert.ok(typeof d.productoMasVendido === 'string' && d.productoMasVendido.length > 0);
});

test('DASHBOARD: el estado cambia al cruzar el umbral de 1,000 unidades (RN-05)', async () => {
  const antes = (await http('GET', '/api/reportes/dashboard', { token: A() })).datos;
  const p = await nuevo({ stock: 1, precio: 0 });
  await http('POST', '/api/movimientos', { token: A(), cuerpo: { productoId: p.id, tipo: 'ENTRADA', cantidad: 1500 } });
  const d = (await http('GET', '/api/reportes/dashboard', { token: A() })).datos;
  assert.equal(d.stockTotal, antes.stockTotal + 1501);
  assert.equal(d.estadoInventario, 'Saludable');
});

// ---------------------------------------------------------------- Sincronizacion de la app movil (CU-13, RF-15, RNF-05)
const sync = (token, movimientos) => http('POST', '/api/sync/movimientos', { token, cuerpo: { movimientos } });
const ref = (s) => `itest-${corrida}-${s}`;

test('SYNC: un ALTA hecho sin conexion crea el producto y reenviarlo es idempotente (DUPLICADO)', async () => {
  const qr = 'ITEST_SYNC_' + corrida;
  const item = { refCliente: ref('alta'), codigoQr: qr, nombre: 'ITEST SYNC ' + corrida, precio: 15, tipo: 'ALTA', cantidad: 8, fecha: Date.now() };
  const r1 = await sync(A(), [item]);
  assert.equal(r1.status, 200);
  assert.equal(r1.datos.resultados[0].estado, 'OK');
  const p = (await http('GET', '/api/productos/qr/' + qr, { token: A() })).datos;
  creados.push(p.id);
  assert.equal(p.stock, 8);
  const r2 = await sync(A(), [item]);
  assert.equal(r2.datos.resultados[0].estado, 'DUPLICADO');
  assert.equal((await obtener(A(), p.id)).stock, 8, 'reenviar no debe duplicar efectos');
});

test('SYNC: ventas pendientes del vendedor se aplican una sola vez, con la fecha original', async () => {
  const p = await nuevo({ stock: 10 });
  const fecha = Date.now() - 3600_000;
  const item = { refCliente: ref('venta'), codigoQr: p.codigoQr, tipo: 'VENTA', cantidad: 4, fecha };
  assert.equal((await sync(V(), [item])).datos.resultados[0].estado, 'OK');
  assert.equal((await sync(V(), [item])).datos.resultados[0].estado, 'DUPLICADO');
  assert.equal((await obtener(A(), p.id)).stock, 6);
  const mov = (await http('GET', '/api/movimientos?tipo=VENTA&limite=1000', { token: A() })).datos.find((m) => m.producto === p.nombre);
  assert.ok(Math.abs(Date.parse(mov.fecha) - fecha) < 1000, 'conserva la fecha en que se hizo en el telefono');
});

test('SYNC: el vendedor solo puede enviar ventas; lo demas se ignora sin tocar datos (RF-17)', async () => {
  const p = await nuevo({ stock: 10 });
  const r = await sync(V(), [
    { refCliente: ref('v-entrada'), codigoQr: p.codigoQr, tipo: 'ENTRADA', cantidad: 50, fecha: Date.now() },
    { refCliente: ref('v-baja'), codigoQr: p.codigoQr, tipo: 'BAJA', cantidad: 0, fecha: Date.now() }
  ]);
  assert.deepEqual(r.datos.resultados.map((x) => x.estado), ['IGNORADO', 'IGNORADO']);
  assert.equal((await obtener(A(), p.id)).stock, 10);
});

test('SYNC: un movimiento rechazado no afecta a los demas del mismo lote', async () => {
  const p = await nuevo({ stock: 5 });
  const r = await sync(A(), [
    { refCliente: ref('l-1'), codigoQr: p.codigoQr, tipo: 'VENTA', cantidad: 2, fecha: Date.now() },
    { refCliente: ref('l-2'), codigoQr: p.codigoQr, tipo: 'VENTA', cantidad: 99, fecha: Date.now() },
    { refCliente: ref('l-3'), codigoQr: 'NO_EXISTE_' + corrida, tipo: 'VENTA', cantidad: 1, fecha: Date.now() },
    { refCliente: ref('l-4'), codigoQr: p.codigoQr, tipo: 'ENTRADA', cantidad: 10, fecha: Date.now() }
  ]);
  assert.deepEqual(r.datos.resultados.map((x) => x.estado), ['OK', 'IGNORADO', 'IGNORADO', 'OK']);
  assert.match(r.datos.resultados[1].detalle, /insuficiente/i);
  assert.equal((await obtener(A(), p.id)).stock, 5 - 2 + 10);
});

test('SYNC: AJUSTE y BAJA del administrador se reflejan en el servidor', async () => {
  const p = await nuevo({ stock: 10, precio: 5 });
  const r = await sync(A(), [
    { refCliente: ref('aj'), codigoQr: p.codigoQr, nombre: p.nombre, precio: 7, tipo: 'AJUSTE', cantidad: 42, fecha: Date.now() }
  ]);
  assert.equal(r.datos.resultados[0].estado, 'OK');
  const act = await obtener(A(), p.id);
  assert.equal(act.stock, 42);
  assert.equal(act.precio, 7);
  const baja = await sync(A(), [{ refCliente: ref('baja'), codigoQr: p.codigoQr, tipo: 'BAJA', cantidad: 0, fecha: Date.now() }]);
  assert.equal(baja.datos.resultados[0].estado, 'OK');
  assert.equal((await http('GET', '/api/productos/' + p.id, { token: A() })).status, 404);
  creados.splice(creados.indexOf(p.id), 1);
});

test('SYNC: lo que se hizo en la web se ve al descargar los productos (flujo web -> movil)', async () => {
  const p = await nuevo({ stock: 9 });
  await http('POST', '/api/ventas', { token: A(), cuerpo: { productoId: p.id, cantidad: 2 } });
  const descarga = (await http('GET', '/api/productos', { token: V() })).datos;   // lo que baja la app al sincronizar
  const visto = descarga.find((x) => x.codigoQr === p.codigoQr);
  assert.equal(visto.stock, 7);
});

// ---------------------------------------------------------------- Rendimiento basico (RNF-06)
test('RENDIMIENTO: el listado de productos responde en menos de 2 s (RNF-06)', async () => {
  const t0 = Date.now();
  const r = await http('GET', '/api/productos', { token: A() });
  const ms = Date.now() - t0;
  assert.equal(r.status, 200);
  assert.ok(ms < 2000, `tardo ${ms} ms con ${r.datos.length} productos`);
});

test('INFO: direccion probada', () => { console.log('   Gateway:', BASE); });
