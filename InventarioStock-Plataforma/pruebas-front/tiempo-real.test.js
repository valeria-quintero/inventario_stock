'use strict';
// Sincronizacion en tiempo real del cliente web: WebSocket autenticado con ticket, avisos, reconexion y revocacion.
const test = require('node:test');
const assert = require('node:assert/strict');
const { abrir, asentar, esperar, json, ADMIN, PRODUCTOS } = require('./ayudas');

const sockets = (app) => app.window.WebSocket.instancias;
const opts = (extra = {}) => ({ sesion: ADMIN, hash: '#productos', tiempoReal: true, ...extra });
const salirYCerrar = (app) => { app.clic('#btn-salir'); app.cerrar(); };

test('al entrar pide un ticket y abre /ws/eventos con el ticket (nunca con el access token en la URL)', async () => {
  const app = await abrir(opts());
  const t = app.llamadasA('POST', '/api/ws/ticket');
  assert.equal(t.length, 1);
  assert.equal(t[0].encabezados.Authorization, 'Bearer ' + ADMIN.token);
  assert.equal(sockets(app).length, 1);
  assert.equal(sockets(app)[0].url, 'ws://localhost:8080/ws/eventos?ticket=tk-1');
  assert.ok(!sockets(app)[0].url.includes(ADMIN.token));
  salirYCerrar(app);
});

test('sin sesion no se abre ningun socket', async () => {
  const app = await abrir({ tiempoReal: true });
  assert.equal(sockets(app).length, 0);
  assert.equal(app.llamadasA('POST', '/api/ws/ticket').length, 0);
  app.cerrar();
});

test('el indicador pasa a "en vivo" al abrir el socket y a "sin conexion" al caer', async () => {
  const app = await abrir(opts());
  assert.ok(app.$('#estado-ws').classList.contains('off'));
  sockets(app)[0].abrir();
  assert.ok(app.$('#estado-ws').classList.contains('on'));
  sockets(app)[0].cerrarServidor();
  assert.ok(app.$('#estado-ws').classList.contains('off'));
  salirYCerrar(app);
});

test('un aviso de cambio hace que la vista abierta vuelva a consultar y muestre lo nuevo', async () => {
  let datos = PRODUCTOS;
  const app = await abrir(opts({ rutas: { 'GET /api/productos': () => json(200, datos) } }));
  sockets(app)[0].abrir();
  assert.equal(app.$$('#tbody tr').length, 3);
  const antes = app.llamadasA('GET', '/api/productos').length;

  datos = [...PRODUCTOS, { id: 9, nombre: 'Nuevo desde Android', stock: 5, precio: 10, codigoQr: 'Q9', stockBajo: false }];
  sockets(app)[0].recibir({ tipo: 'cambio', entidad: 'producto', ts: Date.now() });
  await esperar(400);

  assert.ok(app.llamadasA('GET', '/api/productos').length > antes);
  assert.equal(app.$$('#tbody tr').length, 4);
  assert.ok(app.texto('#tbody').includes('Nuevo desde Android'));
  salirYCerrar(app);
});

test('una rafaga de avisos se agrupa en una sola consulta', async () => {
  const app = await abrir(opts());
  sockets(app)[0].abrir();
  const antes = app.llamadasA('GET', '/api/productos').length;
  for (let i = 0; i < 6; i++) sockets(app)[0].recibir({ tipo: 'cambio', entidad: 'venta' });
  await esperar(400);
  assert.equal(app.llamadasA('GET', '/api/productos').length - antes, 1);
  salirYCerrar(app);
});

test('los mensajes que no son cambios (hola, pong, basura) no provocan consultas', async () => {
  const app = await abrir(opts());
  sockets(app)[0].abrir();
  const antes = app.llamadasA('GET', '/api/productos').length;
  sockets(app)[0].recibir({ tipo: 'hola' });
  sockets(app)[0].recibir({ tipo: 'pong' });
  sockets(app)[0].onmessage({ data: 'esto no es json' });
  await esperar(300);
  assert.equal(app.llamadasA('GET', '/api/productos').length, antes);
  salirYCerrar(app);
});

test('si se cae la conexion se reconecta con un ticket nuevo y al volver se ponen los datos al dia', async () => {
  const app = await abrir(opts());
  sockets(app)[0].abrir();
  const antes = app.llamadasA('GET', '/api/productos').length;

  sockets(app)[0].cerrarServidor(1006);
  await esperar(1300);                       // espera exponencial: ~0.5 a 1 s la primera vez
  assert.equal(sockets(app).length, 2, 'reconecto');
  assert.equal(app.llamadasA('POST', '/api/ws/ticket').length, 2, 'con un ticket nuevo');

  sockets(app)[1].abrir();
  await esperar(100);
  assert.ok(app.llamadasA('GET', '/api/productos').length > antes, 'sincronizacion posterior a la reconexion');
  salirYCerrar(app);
});

test('sesion revocada en el servidor (cierre 4401): se intenta renovar y, si no se puede, vuelve al login', async () => {
  const app = await abrir(opts({ rutas: { 'POST /api/auth/refresh': () => json(401, { mensaje: 'Sesion no valida o revocada' }) } }));
  sockets(app)[0].abrir();
  sockets(app)[0].cerrarServidor(4401);
  await asentar(app);
  await esperar(50);
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
  assert.equal(sockets(app).length, 1, 'no reconecta con una sesion revocada');
  app.cerrar();
});

test('cerrar sesion cierra el socket y no vuelve a reconectar', async () => {
  const app = await abrir(opts());
  sockets(app)[0].abrir();
  app.clic('#btn-salir');
  await esperar(1300);
  assert.equal(sockets(app)[0].readyState, 3);
  assert.equal(sockets(app).length, 1);
  assert.equal(app.llamadasA('POST', '/api/ws/ticket').length, 1);
  app.cerrar();
});

test('si el ticket falla la primera vez se reintenta sin romper la pagina', async () => {
  let n = 0;
  const app = await abrir(opts({ rutas: { 'POST /api/ws/ticket': () => (++n === 1 ? json(503, { mensaje: 'no disponible' }) : json(200, { ticket: 'tk-2', expiraEnSegundos: 30 })) } }));
  assert.ok(app.visible('#vista-app'));
  await esperar(1300);
  assert.equal(sockets(app).length, 1);
  assert.match(sockets(app)[0].url, /ticket=tk-2$/);
  salirYCerrar(app);
});
