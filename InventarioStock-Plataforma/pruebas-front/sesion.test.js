'use strict';
// Manejo de sesiones del cliente web: RF-01, RF-02, RNF-04, CU-01, CU-02.
const test = require('node:test');
const assert = require('node:assert/strict');
const { abrir, json, ADMIN, VENDEDOR } = require('./ayudas');

test('sin sesion guardada se muestra solo la pantalla de acceso', async () => {
  const app = await abrir();
  assert.ok(app.visible('#vista-login'));
  assert.ok(!app.visible('#vista-app'));
  assert.equal(app.llamadas.length, 0, 'no debe pedir datos sin sesion');
});

test('CU-01: login correcto guarda token, usuario, rol y vencimiento; muestra la aplicacion', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  const s = app.sesionGuardada();
  assert.equal(s.token, ADMIN.token);
  assert.equal(s.usuario, 'admin');
  assert.equal(s.rol, 'ADMINISTRADOR');
  assert.ok(s.expira > Date.now() + 7 * 3600 * 1000, 'el vencimiento refleja expiraEnSegundos');
  assert.ok(app.visible('#vista-app'));
  assert.ok(!app.visible('#vista-login'));
  assert.equal(app.texto('#usuario-info'), 'admin · administrador');
});

test('CU-01 flujo alterno: credenciales incorrectas muestran el mensaje y no crean sesion', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'mala');
  assert.equal(app.texto('#login-error'), 'Usuario o contrasena incorrectos');
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
  assert.ok(app.visible('#vista-login'));
});

test('el mensaje de error se limpia al volver a intentar', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'mala');
  assert.notEqual(app.texto('#login-error'), '');
  await app.enviarLogin('admin', 'admin1234');
  assert.equal(app.texto('#login-error'), '');
});

test('CU-01 flujo alterno: con sesion vigente al abrir omite el login (RF-02)', async () => {
  const app = await abrir({ sesion: VENDEDOR });
  assert.ok(app.visible('#vista-app'));
  assert.ok(!app.visible('#vista-login'));
});

test('recargar la pagina conserva la sesion (mismo sessionStorage)', async () => {
  const a = await abrir();
  await a.enviarLogin('admin', 'admin1234');
  const guardado = a.window.sessionStorage.getItem('sesion');
  a.cerrar();
  const b = await abrir({ storage: { sessionStorage: { sesion: guardado } } });
  assert.ok(b.visible('#vista-app'));
  assert.equal(b.texto('#usuario-info'), 'admin · administrador');
});

test('sesion vencida: se muestra el login y se borra del almacenamiento', async () => {
  const vencida = JSON.stringify({ token: 't', usuario: 'admin', rol: 'ADMINISTRADOR', expira: Date.now() - 1000 });
  const app = await abrir({ storage: { sessionStorage: { sesion: vencida } } });
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
});

test('sesion con datos corruptos no rompe la aplicacion', async () => {
  const app = await abrir({ storage: { sessionStorage: { sesion: '{esto no es json' } } });
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
});

test('CU-02: cerrar sesion borra el token, vuelve al login y limpia la contrasena', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  app.clic('#btn-salir');
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
  assert.ok(app.visible('#vista-login'));
  assert.ok(!app.visible('#vista-app'));
  assert.equal(app.$('#login-password').value, '');
});

test('tras cerrar sesion, volver atras con otro hash no recupera la aplicacion', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  app.clic('#btn-salir');
  const antes = app.llamadas.length;
  await app.cambiarHash('#productos');
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.llamadas.length, antes, 'no debe consultar la API sin sesion');
});

test('RNF-04: las peticiones protegidas llevan Authorization: Bearer <token>', async () => {
  const app = await abrir({ sesion: ADMIN });
  const peticion = app.llamadasA('GET', '/api/reportes/dashboard')[0];
  assert.ok(peticion, 'el dashboard debe pedirse al entrar');
  assert.equal(peticion.encabezados.Authorization, 'Bearer ' + ADMIN.token);
});

test('el login no envia encabezado Authorization', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  assert.equal(app.llamadasA('POST', '/api/auth/login')[0].encabezados.Authorization, undefined);
});

test('RNF-04: la contrasena nunca se guarda en el navegador', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  const todo = JSON.stringify({ ...app.window.sessionStorage }) + JSON.stringify({ ...app.window.localStorage });
  assert.ok(!todo.includes('admin1234'));
});

test('el access token vive en sessionStorage; en localStorage solo queda una marca sin datos', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'admin1234');
  assert.ok(app.window.sessionStorage.getItem('sesion'));
  assert.equal(app.window.localStorage.getItem('sesion'), null);
  const local = JSON.stringify({ ...app.window.localStorage });
  assert.ok(!local.includes(ADMIN.token), 'el token no debe estar en localStorage');
});

test('si el servidor responde 401 (token revocado o vencido) se cierra la sesion sola', async () => {
  const app = await abrir({ sesion: ADMIN, rutas: { 'GET /api/productos': () => json(401, { mensaje: 'Token invalido o ausente' }) } });
  await app.cambiarHash('#productos');
  assert.ok(app.visible('#vista-login'));
  assert.equal(app.window.sessionStorage.getItem('sesion'), null);
});

test('un 401 en el login (credenciales malas) no se confunde con sesion expirada', async () => {
  const app = await abrir();
  await app.enviarLogin('admin', 'mala');
  assert.equal(app.texto('#login-error'), 'Usuario o contrasena incorrectos');
});

test('un 403 (vendedor intenta accion de administrador) avisa pero NO cierra la sesion', async () => {
  const app = await abrir({ sesion: ADMIN, rutas: { 'POST /api/ventas': () => json(403, { mensaje: 'Requiere rol ADMINISTRADOR' }) } });
  await app.cambiarHash('#ventas');
  app.clic('#tbody button[data-id="1"]');
  await require('./ayudas').asentar();
  assert.equal(app.texto('#toast'), 'Requiere rol ADMINISTRADOR');
  assert.ok(app.sesionGuardada());
  assert.ok(app.visible('#vista-app'));
});

test('el login tambien funciona para el rol vendedor', async () => {
  const app = await abrir();
  await app.enviarLogin('vendedor', 'vendedor1234');
  assert.equal(app.sesionGuardada().rol, 'VENDEDOR');
  assert.equal(app.texto('#usuario-info'), 'vendedor · vendedor');
});

// Sin red, fetch lanza TypeError: el usuario debe ver un mensaje comprensible, no el texto del navegador.
test('sin conexion el login muestra un mensaje comprensible', async () => {
  const app = await abrir({ rutas: { 'POST /api/auth/login': () => new TypeError('Failed to fetch') } });
  await app.enviarLogin('admin', 'admin1234');
  assert.match(app.texto('#login-error'), /conexi[oó]n|red|servidor/i);
});
