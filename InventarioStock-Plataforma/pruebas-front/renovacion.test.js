'use strict';
// Sesiones persistentes del cliente web: renovacion automatica con cookie HttpOnly, cierre y revocacion.
const test = require('node:test');
const assert = require('node:assert/strict');
const { abrir, asentar, esperar, json, ADMIN } = require('./ayudas');

const RENOVADA = { token: 'tok-nuevo', usuario: 'admin', rol: 'ADMINISTRADOR', expiraEnSegundos: 900 };

test('el login usa /api/auth/login, se identifica como web y no recibe el refresh token', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  const l = app.llamadasA('POST', '/api/auth/login')[0];
  assert.equal(l.encabezados['X-Client'], 'web');
  const almacenado = JSON.stringify({ ...app.window.sessionStorage, ...app.window.localStorage }).toLowerCase();
  assert.ok(!almacenado.includes('refreshtoken'), 'el refresh token no esta al alcance de JavaScript');
});

test('antes de que venza el access token se renueva solo y se usa el token nuevo', async () => {
  const app = await abrir({
    sesion: { ...ADMIN, expiraEnSegundos: 10 }, hash: '#productos',
    rutas: { 'POST /api/auth/refresh': () => json(200, RENOVADA) }
  });
  const r = app.llamadasA('POST', '/api/auth/refresh');
  assert.equal(r.length, 1);
  assert.equal(r[0].encabezados['X-Client'], 'web', 'el refresh por cookie exige X-Client');
  assert.equal(r[0].encabezados.Authorization, undefined, 'el refresh no lleva el access token');
  assert.equal(app.llamadasA('GET', '/api/productos')[0].encabezados.Authorization, 'Bearer tok-nuevo');
  assert.equal(app.sesionGuardada().token, 'tok-nuevo');
});

test('un 401 intenta renovar y repite la peticion sin molestar al usuario', async () => {
  let intentos = 0;
  const app = await abrir({
    sesion: ADMIN, hash: '#productos',
    rutas: {
      'GET /api/productos': (req) => (++intentos === 1 ? json(401, { mensaje: 'Token invalido o ausente' })
        : req.encabezados.Authorization === 'Bearer tok-nuevo'
          ? json(200, [{ id: 1, nombre: 'Cafe', stock: 1, precio: 1, codigoQr: 'Q', stockBajo: false }]) : json(401, {})),
      'POST /api/auth/refresh': () => json(200, RENOVADA)
    }
  });
  assert.ok(app.visible('#vista-app'));
  assert.equal(app.$$('#tbody tr').length, 1);
  assert.equal(app.llamadasA('POST', '/api/auth/refresh').length, 1);
});

test('si el servidor rechaza el refresh (sesion revocada) se vuelve al login', async () => {
  const app = await abrir({
    sesion: ADMIN, hash: '#productos',
    rutas: { 'GET /api/productos': () => json(401, {}), 'POST /api/auth/refresh': () => json(401, { mensaje: 'Sesion no valida o revocada' }) }
  });
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
  assert.equal(app.window.localStorage.getItem('inventario_sesion_activa'), null);
  assert.equal(app.llamadasA('POST', '/api/auth/logout').length, 0, 'sesion ya muerta: no hace falta avisar');
});

test('si no hay red al renovar la sesion NO se cierra: es un problema de conexion, no una revocacion', async () => {
  const app = await abrir({
    sesion: ADMIN, hash: '#productos',
    rutas: { 'GET /api/productos': () => json(401, {}), 'POST /api/auth/refresh': () => new TypeError('Failed to fetch') }
  });
  assert.ok(app.visible('#vista-app'));
  assert.ok(app.sesionGuardada());
});

test('al abrir una pestana nueva con la marca de sesion se renueva con la cookie sin pedir contrasena', async () => {
  const app = await abrir({
    rutas: { 'POST /api/auth/refresh': () => json(200, RENOVADA) },
    antes: (w) => w.localStorage.setItem('inventario_sesion_activa', '1')
  });
  assert.ok(app.visible('#vista-app'), 'sesion recuperada');
  assert.equal(app.sesionGuardada().token, 'tok-nuevo');
});

test('con la marca pero cookie revocada se muestra el login', async () => {
  const app = await abrir({
    rutas: { 'POST /api/auth/refresh': () => json(401, {}) },
    antes: (w) => w.localStorage.setItem('inventario_sesion_activa', '1')
  });
  assert.ok(app.visible('#vista-login'));
});

test('sin marca de sesion no se intenta renovar al abrir (no hay llamadas innecesarias)', async () => {
  const app = await abrir();
  assert.equal(app.llamadasA('POST', '/api/auth/refresh').length, 0);
  assert.ok(app.visible('#vista-login'));
});

test('cerrar sesion revoca tambien en el servidor y borra la marca', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  app.clic('#btn-salir');
  await asentar();
  const out = app.llamadasA('POST', '/api/auth/logout');
  assert.equal(out.length, 1);
  assert.equal(out[0].encabezados['X-Client'], 'web');
  assert.equal(out[0].encabezados.Authorization, 'Bearer ' + ADMIN.token);
  assert.equal(app.window.localStorage.getItem('inventario_sesion_activa'), null);
  assert.ok(app.visible('#vista-login'));
});

test('el cierre de sesion funciona aunque no haya red', async () => {
  const app = await abrir({ sesion: ADMIN, rutas: { 'POST /api/auth/logout': () => new TypeError('Failed to fetch') } });
  app.clic('#btn-salir');
  await asentar();
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
});
