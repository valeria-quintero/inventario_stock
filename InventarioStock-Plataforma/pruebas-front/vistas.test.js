'use strict';
// Comportamiento de las vistas del cliente web con un servidor simulado (RF-03..RF-16, RN-01, RN-04).
const test = require('node:test');
const assert = require('node:assert/strict');
const { abrir, asentar, json, ADMIN, VENDEDOR, PRODUCTOS } = require('./ayudas');

const filas = (app) => app.$$('#tbody tr');

test('Dashboard muestra los seis indicadores (RF-12)', async () => {
  const app = await abrir({ sesion: ADMIN });
  const titulos = app.$$('.kpi .titulo').map((e) => e.textContent);
  assert.deepEqual(titulos, ['Total de productos', 'Stock total', 'Valor del inventario', 'Estado del inventario', 'Producto más vendido', 'Productos con stock bajo']);
  const valores = app.$$('.kpi .valor').map((e) => e.textContent);
  assert.equal(valores[1], '175');
  assert.match(valores[2], /6,385\.00/);
  assert.equal(valores[4], 'Leche entera');
});

test('Productos lista todos los productos y marca el stock bajo (RF-05, RN-04)', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  assert.equal(filas(app).length, PRODUCTOS.length);
  const bajos = app.$$('.badge.bajo');
  assert.equal(bajos.length, 1);
  assert.ok(bajos[0].closest('tr').textContent.includes('Te de manzanilla'));
});

test('el administrador ve Nuevo, Entrada, Salida, Editar y Eliminar; el vendedor solo Ver QR (RF-17)', async () => {
  const admin = await abrir({ sesion: ADMIN, hash: '#productos' });
  assert.ok(admin.$('#nuevo'));
  const accionesAdmin = admin.$$('tr:first-child button[data-a]').map((b) => b.dataset.a);
  assert.deepEqual(accionesAdmin, ['qr', 'entrada', 'salida', 'editar', 'eliminar']);

  const vend = await abrir({ sesion: VENDEDOR, hash: '#productos' });
  assert.equal(vend.$('#nuevo'), null);
  assert.deepEqual(vend.$$('tr:first-child button[data-a]').map((b) => b.dataset.a), ['qr']);
});

test('la busqueda filtra por nombre y por codigo QR', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.escribir('#buscar', 'leche');
  assert.equal(filas(app).length, 1);
  app.escribir('#buscar', 'producto_te');
  assert.equal(filas(app).length, 1);
  app.escribir('#buscar', 'zzz');
  assert.equal(app.texto('#tbody'), 'Sin productos');
});

test('Ver QR abre un dialogo con la imagen del codigo (RF-13)', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#productos' });
  app.clic('button[data-a="qr"][data-id="1"]');
  assert.ok(app.visible('#modal'));
  assert.equal(app.texto('#modal-titulo'), 'Código QR');
  assert.match(app.$('.qr-box img').src, /^data:image\/gif;base64,/);
  assert.ok(app.texto('.qr-box').includes('PRODUCTO_CAFE MOLIDO'));
});

test('el dialogo se cierra con Cerrar y al tocar fuera del cuadro', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#productos' });
  app.clic('button[data-a="qr"][data-id="1"]');
  app.clic('#modal-acciones .btn');
  assert.ok(!app.visible('#modal'));
  app.clic('button[data-a="qr"][data-id="1"]');
  app.clic('#modal');
  assert.ok(!app.visible('#modal'));
});

test('CU-08: la venta envia productoId y cantidad y confirma (RF-08)', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#ventas' });
  app.escribir('#c1', '4');
  app.clic('#tbody button[data-id="1"]');
  await asentar();
  const v = app.llamadasA('POST', '/api/ventas')[0];
  assert.deepEqual(v.body, { productoId: 1, cantidad: 4 });
  assert.equal(app.texto('#toast'), 'Venta registrada');
});

test('CU-08 flujo alterno: stock insuficiente muestra el mensaje del servidor y no confirma (RF-09, RN-01)', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#ventas',
    rutas: { 'POST /api/ventas': () => json(409, { mensaje: "Stock insuficiente de 'Cafe molido': disponible 60, solicitado 99" }) } });
  app.escribir('#c1', '99');
  app.clic('#tbody button[data-id="1"]');
  await asentar();
  assert.match(app.texto('#toast'), /Stock insuficiente/);
  assert.ok(app.$('#toast').classList.contains('err'));
});

test('la venta con cantidad invalida (0, vacia, negativa) no llega al servidor', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#ventas' });
  for (const valor of ['0', '', '-3', 'abc']) {
    app.escribir('#c1', valor);
    app.clic('#tbody button[data-id="1"]');
    await asentar();
    assert.equal(app.texto('#toast'), 'Cantidad inválida', `valor "${valor}"`);
  }
  assert.equal(app.llamadasA('POST', '/api/ventas').length, 0);
});

test('Ventas vuelve a consultar el stock despues de vender', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#ventas' });
  const antes = app.llamadasA('GET', '/api/productos').length;
  app.clic('#tbody button[data-id="1"]');
  await asentar();
  assert.equal(app.llamadasA('GET', '/api/productos').length, antes + 1);
});

test('CU-03: Nuevo producto valida los datos y envia nombre, stock y precio (RF-03)', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.clic('#nuevo');
  app.escribir('#f-nombre', '   '); app.escribir('#f-stock', '5'); app.escribir('#f-precio', '10');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.equal(app.texto('#toast'), 'Completa nombre, stock y precio válidos');
  assert.equal(app.llamadasA('POST', '/api/productos').length, 0);

  app.escribir('#f-nombre', ' Pan de caja '); app.escribir('#f-stock', '40'); app.escribir('#f-precio', '45.5');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.deepEqual(app.llamadasA('POST', '/api/productos')[0].body, { nombre: 'Pan de caja', stock: 40, precio: 45.5 });
  assert.ok(!app.visible('#modal'));
});

test('CU-03: stock o precio negativos se rechazan en el formulario', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.clic('#nuevo');
  app.escribir('#f-nombre', 'X'); app.escribir('#f-stock', '-1'); app.escribir('#f-precio', '10');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  app.escribir('#f-stock', '1'); app.escribir('#f-precio', '-5');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.equal(app.llamadasA('POST', '/api/productos').length, 0);
});

test('CU-05: Editar precarga los datos y envia PUT', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.clic('button[data-a="editar"][data-id="1"]');
  assert.equal(app.$('#f-nombre').value, 'Cafe molido');
  assert.equal(app.$('#f-stock').value, '60');
  app.escribir('#f-precio', '90');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.deepEqual(app.llamadasA('PUT', '/api/productos/1')[0].body, { nombre: 'Cafe molido', stock: 60, precio: 90 });
});

test('CU-06: Eliminar pide confirmacion; Cancelar no borra, Eliminar si (RF-06)', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.clic('button[data-a="eliminar"][data-id="1"]');
  assert.match(app.texto('#modal-cuerpo'), /Cafe molido/);
  app.clic('#modal-acciones .btn:not(.danger)');
  assert.equal(app.llamadasA('DELETE', '/api/productos/1').length, 0);
  app.clic('button[data-a="eliminar"][data-id="1"]');
  app.clic('#modal-acciones .btn.danger'); await asentar();
  assert.equal(app.llamadasA('DELETE', '/api/productos/1').length, 1);
});

test('CU-07: entrada y salida envian tipo, productoId y cantidad (RF-07)', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.clic('button[data-a="entrada"][data-id="1"]');
  app.escribir('#f-cant', '15');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  app.clic('button[data-a="salida"][data-id="3"]');
  app.escribir('#f-cant', '2');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  const bodies = app.llamadasA('POST', '/api/movimientos').map((l) => l.body);
  assert.deepEqual(bodies, [{ productoId: 1, tipo: 'ENTRADA', cantidad: 15 }, { productoId: 3, tipo: 'SALIDA', cantidad: 2 }]);
});

test('CU-07: una salida mayor al stock muestra el error del servidor', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos',
    rutas: { 'POST /api/movimientos': () => json(409, { mensaje: 'Stock insuficiente' }) } });
  app.clic('button[data-a="salida"][data-id="2"]');
  app.escribir('#f-cant', '500');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.equal(app.texto('#toast'), 'Stock insuficiente');
});

test('CU-09: Historial lista movimientos y filtra por tipo (RF-11)', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#historial' });
  assert.equal(filas(app).length, 2);
  const inicial = app.llamadasA('GET', '/api/movimientos')[0];
  assert.match(inicial.ruta, /limite=300$/);
  app.escribir('#tipo', 'VENTA');
  await asentar();
  const ultimo = app.llamadasA('GET', '/api/movimientos').at(-1);
  assert.match(ultimo.ruta, /tipo=VENTA/);
});

test('seguridad: los nombres de producto se escapan (sin inyeccion HTML)', async () => {
  const malo = { id: 7, nombre: '<img src=x onerror="window.__xss=1">', stock: 1, precio: 1, codigoQr: 'QR<b>', stockBajo: true };
  const app = await abrir({ sesion: ADMIN, hash: '#productos', rutas: { 'GET /api/productos': () => json(200, [malo]) } });
  assert.equal(app.$$('#tbody img').length, 0);
  assert.ok(app.texto('#tbody').includes('<img src=x'));
  assert.equal(app.window.__xss, undefined);
});

test('los importes se muestran en pesos mexicanos', async () => {
  const app = await abrir({ sesion: VENDEDOR, hash: '#productos' });
  assert.match(app.texto('#tbody tr td:nth-child(3)'), /\$85\.00/);
});

// ---- Actualizacion automatica (los cambios hechos en otro cliente aparecen sin recargar) ----
const PRODUCTOS_ACTUALIZADOS = [
  { ...PRODUCTOS[0], stock: 55 },
  PRODUCTOS[1], PRODUCTOS[2],
  { id: 4, nombre: 'Azucar', stock: 30, precio: 30, codigoQr: 'PRODUCTO_AZUCAR', stockBajo: false }
];

test('Productos se actualiza solo cuando otro cliente cambia el inventario', async () => {
  let datos = PRODUCTOS;
  const app = await abrir({ sesion: ADMIN, hash: '#productos', refrescoMs: 40, rutas: { 'GET /api/productos': () => json(200, datos) } });
  assert.equal(filas(app).length, 3);
  datos = PRODUCTOS_ACTUALIZADOS;               // alguien vende o da de alta desde la app movil
  await new Promise((r) => setTimeout(r, 150));
  assert.equal(filas(app).length, 4);
  assert.ok(filas(app)[0].textContent.includes('55'));
  app.cerrar();
});

test('la actualizacion automatica conserva lo que el usuario escribio en Ventas', async () => {
  let datos = PRODUCTOS;
  const app = await abrir({ sesion: VENDEDOR, hash: '#ventas', refrescoMs: 40, rutas: { 'GET /api/productos': () => json(200, datos) } });
  app.$('#c1').value = '7';                      // escribio una cantidad, pero el campo no tiene el foco
  datos = PRODUCTOS_ACTUALIZADOS;
  await new Promise((r) => setTimeout(r, 150));
  assert.equal(filas(app).length, 4, 'la tabla se actualizo');
  assert.equal(app.$('#c1').value, '7', 'la cantidad escrita no se pierde');
  app.cerrar();
});

test('la actualizacion automatica se pausa mientras hay un dialogo abierto y al salir se detiene', async () => {
  let datos = PRODUCTOS;
  const app = await abrir({ sesion: ADMIN, hash: '#productos', refrescoMs: 40, rutas: { 'GET /api/productos': () => json(200, datos) } });
  app.clic('#nuevo');
  assert.ok(app.visible('#modal'));
  datos = PRODUCTOS_ACTUALIZADOS;
  await new Promise((r) => setTimeout(r, 150));
  assert.equal(filas(app).length, 3, 'con el dialogo abierto no se redibuja');
  const antes = app.llamadasA('GET', '/api/productos').length;
  app.clic('#btn-salir');
  await new Promise((r) => setTimeout(r, 150));
  assert.equal(app.llamadasA('GET', '/api/productos').length, antes, 'tras salir ya no consulta');
  app.cerrar();
});
