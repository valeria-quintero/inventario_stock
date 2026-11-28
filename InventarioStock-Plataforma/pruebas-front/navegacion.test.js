'use strict';
// Navegabilidad del cliente web: rutas por hash, permisos por rol (RF-17) y RNF-01 (maximo 3 toques).
const test = require('node:test');
const assert = require('node:assert/strict');
const { abrir, asentar, json, ADMIN, VENDEDOR } = require('./ayudas');

const activo = (app) => app.$('.sidebar a.activo')?.dataset.ruta;
const titulo = (app) => app.texto('#contenido h2');

test('el administrador entra al Dashboard por defecto', async () => {
  const app = await abrir({ sesion: ADMIN });
  assert.equal(activo(app), 'dashboard');
  assert.equal(titulo(app), 'Dashboard');
  assert.equal(app.llamadasA('GET', '/api/reportes/dashboard').length, 1);
});

test('el vendedor entra a Productos por defecto y no ve Dashboard ni Historial', async () => {
  const app = await abrir({ sesion: VENDEDOR });
  assert.equal(activo(app), 'productos');
  assert.equal(titulo(app), 'Productos');
  const ocultos = app.$$('.sidebar a[data-admin]').map((a) => a.classList.contains('hidden'));
  assert.deepEqual(ocultos, [true, true]);
  const visibles = app.$$('.sidebar a:not([data-admin])').map((a) => a.dataset.ruta);
  assert.deepEqual(visibles, ['productos', 'ventas']);
});

test('el administrador ve las cuatro secciones del menu', async () => {
  const app = await abrir({ sesion: ADMIN });
  assert.deepEqual(app.$$('.sidebar a').filter((a) => !a.classList.contains('hidden')).map((a) => a.dataset.ruta),
    ['dashboard', 'productos', 'ventas', 'historial']);
});

test('RF-17: un vendedor que escribe #dashboard o #historial en la URL no obtiene esas vistas', async () => {
  for (const ruta of ['dashboard', 'historial']) {
    const app = await abrir({ sesion: VENDEDOR, hash: '#' + ruta });
    assert.equal(titulo(app), 'Productos', `#${ruta} debe redirigir a Productos`);
    assert.equal(app.llamadasA('GET', '/api/reportes/dashboard').length, 0);
    assert.equal(app.llamadasA('GET', '/api/movimientos').length, 0);
  }
});

test('una ruta inexistente cae en Productos', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#no-existe' });
  assert.equal(titulo(app), 'Productos');
});

test('cambiar el hash carga la vista correspondiente (boton atras/adelante del navegador)', async () => {
  const app = await abrir({ sesion: ADMIN });
  await app.cambiarHash('#ventas');
  assert.equal(titulo(app), 'Ventas');
  assert.equal(activo(app), 'ventas');
  await app.cambiarHash('#historial');
  assert.equal(titulo(app), 'Historial de movimientos');
  await app.cambiarHash('#dashboard');
  assert.equal(titulo(app), 'Dashboard');
});

test('abrir la pagina con un hash valido (enlace directo) muestra esa vista', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#ventas' });
  assert.equal(titulo(app), 'Ventas');
  assert.equal(activo(app), 'ventas');
});

test('sin sesion, un enlace directo a #productos muestra el login', async () => {
  const app = await abrir({ hash: '#productos' });
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.llamadas.length, 0);
});

test('hacer clic en un enlace del menu navega y marca la opcion activa', async () => {
  const app = await abrir({ sesion: ADMIN });
  app.clic('.sidebar a[data-ruta="productos"]');
  await asentar();
  assert.equal(titulo(app), 'Productos');
  assert.equal(activo(app), 'productos');
  assert.equal(app.$$('.sidebar a.activo').length, 1, 'solo una opcion activa');
});

test('al navegar se cierra el menu desplegable', async () => {
  const app = await abrir({ sesion: ADMIN, movil: true });
  app.clic('#btn-menu');
  assert.ok(app.$('#sidebar').classList.contains('abierto'));
  app.clic('.sidebar a[data-ruta="ventas"]');
  await asentar();
  assert.ok(!app.$('#sidebar').classList.contains('abierto'));
});

test('el boton de menu abre y cierra la barra lateral', async () => {
  const app = await abrir({ sesion: ADMIN, movil: true });
  app.clic('#btn-menu');
  assert.ok(app.$('#sidebar').classList.contains('abierto'));
  app.clic('#btn-menu');
  assert.ok(!app.$('#sidebar').classList.contains('abierto'));
});

test('mientras carga una vista se muestra "Cargando…" y despues el contenido', async () => {
  let liberar;
  const lenta = new Promise((r) => { liberar = () => r(json(200, require('./ayudas').DASHBOARD)); });
  const app = await abrir({ sesion: ADMIN, rutas: { 'GET /api/reportes/dashboard': () => lenta } });
  assert.match(app.texto('#contenido'), /Cargando/);
  liberar();
  await asentar();
  assert.equal(titulo(app), 'Dashboard');
});

test('si una vista falla (500) se avisa con un mensaje y la aplicacion sigue usable', async () => {
  const app = await abrir({ sesion: ADMIN, rutas: { 'GET /api/reportes/dashboard': () => json(500, { mensaje: 'Error interno' }) } });
  assert.equal(app.texto('#toast'), 'Error interno');
  await app.cambiarHash('#productos');
  assert.equal(titulo(app), 'Productos');
});

// ---- RNF-01: "navegacion de maximo tres toques desde el menu a cualquier funcion" ----
test('RNF-01: cada funcion se alcanza en 3 toques o menos desde el menu', async () => {
  const resultados = {};

  // Consultar dashboard / historial / productos / ventas: 1 toque
  for (const ruta of ['dashboard', 'historial', 'productos', 'ventas']) {
    const app = await abrir({ sesion: ADMIN, hash: '#ventas' });
    app.clic(`.sidebar a[data-ruta="${ruta}"]`); await asentar();
    assert.equal(app.$('.sidebar a.activo').dataset.ruta, ruta);
    resultados['Ir a ' + ruta] = 1;
  }

  // Registrar venta: Ventas (1) + Vender (2)
  let app = await abrir({ sesion: ADMIN, hash: '#productos' });
  app.clic('.sidebar a[data-ruta="ventas"]'); await asentar();
  app.clic('#tbody button[data-id="1"]'); await asentar();
  assert.equal(app.llamadasA('POST', '/api/ventas').length, 1);
  resultados['Registrar venta'] = 2;

  // Ver QR: Productos (1) + Ver QR (2)
  app = await abrir({ sesion: ADMIN, hash: '#ventas' });
  app.clic('.sidebar a[data-ruta="productos"]'); await asentar();
  app.clic('button[data-a="qr"][data-id="1"]');
  assert.ok(app.visible('#modal'));
  resultados['Ver QR'] = 2;

  // Entrada de stock: Productos (1) + Entrada (2) + Registrar (3)
  app = await abrir({ sesion: ADMIN, hash: '#ventas' });
  app.clic('.sidebar a[data-ruta="productos"]'); await asentar();
  app.clic('button[data-a="entrada"][data-id="1"]');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.equal(app.llamadasA('POST', '/api/movimientos').length, 1);
  resultados['Entrada de stock'] = 3;

  // Nuevo producto: Productos (1) + Nuevo (2) + Guardar (3)
  app = await abrir({ sesion: ADMIN, hash: '#ventas' });
  app.clic('.sidebar a[data-ruta="productos"]'); await asentar();
  app.clic('#nuevo');
  app.escribir('#f-nombre', 'Pan'); app.escribir('#f-stock', '5'); app.escribir('#f-precio', '12');
  app.clic('#modal-acciones .btn.primary'); await asentar();
  assert.equal(app.llamadasA('POST', '/api/productos').length, 1);
  resultados['Nuevo producto'] = 3;

  // Cerrar sesion: 1 toque
  app = await abrir({ sesion: ADMIN });
  app.clic('#btn-salir');
  assert.ok(app.visible('#vista-login'));
  resultados['Cerrar sesion'] = 1;

  for (const [funcion, toques] of Object.entries(resultados)) assert.ok(toques <= 3, `${funcion}: ${toques} toques`);
  console.log('    Toques por funcion:', JSON.stringify(resultados));
});
