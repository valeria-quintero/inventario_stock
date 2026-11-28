'use strict';
/*
 * Integracion de sesiones persistentes y sincronizacion en tiempo real contra el stack real
 * (nginx -> auth-service / inventario-service -> PostgreSQL), con las rutas publicas /api/auth/* y /ws/*.
 *
 *   docker compose up --build -d
 *   cd pruebas-integracion && npm test
 *
 * Con Tailscale Funnel: BASE_URL=https://TU-EQUIPO.TU-RED.ts.net ADMIN_PASSWORD=... VENDEDOR_PASSWORD=... npm test
 * (esto prueba el camino real desde Internet: HTTPS de Tailscale -> nginx -> servicios).
 * Requiere Node 22+ (WebSocket global).
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const net = require('node:net');
const { BASE, ADMIN, VENDEDOR, http, nombreUnico } = require('./ayudas');

const WS_BASE = BASE.replace(/^http/, 'ws');
const esperar = (ms) => new Promise((r) => setTimeout(r, ms));

const loginMovil = async (cred) => {
  const r = await http('POST', '/api/auth/login', { cuerpo: cred, cabeceras: { 'X-Device': 'prueba-integracion' } });
  assert.equal(r.status, 200, 'login ' + cred.usuario);
  return r.datos;
};

/** Abre el WebSocket como lo hace el navegador: ticket de un solo uso. Devuelve el socket y los mensajes recibidos. */
async function abrirWs(token) {
  const t = await http('POST', '/api/ws/ticket', { token });
  assert.equal(t.status, 200, 'ticket');
  const ws = new WebSocket(`${WS_BASE}/ws/eventos?ticket=${encodeURIComponent(t.datos.ticket)}`);
  const mensajes = [];
  const cierre = new Promise((res) => ws.addEventListener('close', (e) => res(e.code)));
  ws.addEventListener('message', (e) => mensajes.push(JSON.parse(e.data)));
  await new Promise((res, rej) => { ws.addEventListener('open', res); ws.addEventListener('error', () => rej(new Error('no abrio el WebSocket'))); });
  return { ws, mensajes, cierre };
}

async function esperarMensaje(mensajes, predicado, ms = 4000) {
  const limite = Date.now() + ms;
  while (Date.now() < limite) {
    const m = mensajes.find(predicado);
    if (m) return m;
    await esperar(50);
  }
  return null;
}

// ---------------------------------------------------------------- sesiones
test('SESION: el login movil entrega access token corto y refresh token', async () => {
  const s = await loginMovil(ADMIN);
  assert.ok(s.token && s.refreshToken);
  assert.ok(s.expiraEnSegundos <= 3600, 'access token de vida corta');
  assert.ok(s.refreshExpiraEnSegundos >= 86400);
});

test('SESION: el login web entrega el refresh token solo en una cookie HttpOnly y SameSite=Strict', async () => {
  const resp = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Client': 'web' }, body: JSON.stringify(ADMIN)
  });
  assert.equal(resp.status, 200);
  const cuerpo = await resp.json();
  assert.ok(!cuerpo.refreshToken, 'el cuerpo no trae el refresh token');
  const cookie = resp.headers.get('set-cookie');
  assert.match(cookie, /^refresh_token=/);
  assert.match(cookie, /HttpOnly/i);
  assert.match(cookie, /SameSite=Strict/i);
  assert.match(cookie, /Path=\/api\/auth/);
  if (BASE.startsWith('https')) assert.match(cookie, /Secure/i, 'bajo HTTPS la cookie debe ser Secure');
});

test('SESION: /api/auth/refresh rota el refresh token y el nuevo access token funciona', async () => {
  const s = await loginMovil(VENDEDOR);
  const r = await http('POST', '/api/auth/refresh', { cuerpo: { refreshToken: s.refreshToken } });
  assert.equal(r.status, 200);
  assert.notEqual(r.datos.refreshToken, s.refreshToken, 'rotado');
  assert.equal((await http('GET', '/api/productos', { token: r.datos.token })).status, 200);
  await http('POST', '/api/auth/logout', { token: r.datos.token });
});

test('SESION: el refresh por cookie exige X-Client (defensa contra CSRF) y funciona con ella', async () => {
  const login = await fetch(BASE + '/api/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Client': 'web' }, body: JSON.stringify(VENDEDOR)
  });
  const cookie = login.headers.get('set-cookie').split(';')[0];
  const sinCabecera = await fetch(BASE + '/api/auth/refresh', { method: 'POST', headers: { Cookie: cookie } });
  assert.equal(sinCabecera.status, 401, 'sin X-Client la cookie se ignora');
  const ok = await fetch(BASE + '/api/auth/refresh', { method: 'POST', headers: { Cookie: cookie, 'X-Client': 'web' } });
  assert.equal(ok.status, 200);
  const nuevo = await ok.json();
  await http('POST', '/api/auth/logout', { token: nuevo.token });
});

test('SESION: un refresh token inventado se rechaza con 401', async () => {
  assert.equal((await http('POST', '/api/auth/refresh', { cuerpo: { refreshToken: 'inventado' } })).status, 401);
  assert.equal((await http('POST', '/api/auth/refresh', { cuerpo: {} })).status, 401);
});

test('SESION: el cierre de sesion invalida de inmediato el access token y el refresh token', async () => {
  const s = await loginMovil(VENDEDOR);
  assert.equal((await http('GET', '/api/productos', { token: s.token })).status, 200);

  assert.equal((await http('POST', '/api/auth/logout', { token: s.token, cuerpo: { refreshToken: s.refreshToken } })).status, 204);

  assert.equal((await http('GET', '/api/productos', { token: s.token })).status, 401, 'access token revocado');
  assert.equal((await http('GET', '/api/auth/me', { token: s.token })).status, 401);
  assert.equal((await http('POST', '/api/auth/refresh', { cuerpo: { refreshToken: s.refreshToken } })).status, 401, 'refresh revocado');
});

test('SESION: el administrador lista y revoca sesiones ajenas; un vendedor no puede', async () => {
  const admin = await loginMovil(ADMIN);
  const vend = await loginMovil(VENDEDOR);
  const otro = await loginMovil(VENDEDOR);

  const todas = await http('GET', '/api/auth/sesiones?todas=true', { token: admin.token });
  assert.equal(todas.status, 200);
  assert.ok(todas.datos.some((s) => s.usuario === 'vendedor'));
  assert.equal((await http('GET', '/api/auth/sesiones?todas=true', { token: vend.token })).status, 403);

  const propias = await http('GET', '/api/auth/sesiones', { token: vend.token });
  assert.ok(propias.datos.every((s) => s.usuario === 'vendedor'));
  const idOtro = propias.datos.find((s) => !s.actual).id;
  const idAdmin = todas.datos.find((s) => s.usuario === 'admin').id;
  assert.equal((await http('DELETE', '/api/auth/sesiones/' + idAdmin, { token: vend.token })).status, 403, 'no puede cerrar la de otro usuario');

  assert.equal((await http('DELETE', '/api/auth/sesiones/' + idOtro, { token: admin.token })).status, 204);
  assert.equal((await http('GET', '/api/productos', { token: otro.token })).status, 401, 'revocada por el administrador');
  assert.equal((await http('GET', '/api/productos', { token: vend.token })).status, 200, 'la otra sesion sigue');
  await http('POST', '/api/auth/logout', { token: vend.token });
  await http('POST', '/api/auth/logout', { token: admin.token });
});

test('SESION: el rol se controla en el backend (el vendedor no administra productos ni ve el historial)', async () => {
  const v = await loginMovil(VENDEDOR);
  assert.equal((await http('POST', '/api/productos', { token: v.token, cuerpo: { nombre: nombreUnico(), stock: 1, precio: 1 } })).status, 403);
  assert.equal((await http('GET', '/api/movimientos', { token: v.token })).status, 403);
  await http('POST', '/api/auth/logout', { token: v.token });
});

// ---------------------------------------------------------------- tiempo real
test('WS: sin ticket o con un ticket inventado no se puede abrir el canal', async () => {
  for (const url of [`${WS_BASE}/ws/eventos`, `${WS_BASE}/ws/eventos?ticket=inventado`]) {
    const ws = new WebSocket(url);
    const abrio = await new Promise((res) => { ws.addEventListener('open', () => res(true)); ws.addEventListener('error', () => res(false)); ws.addEventListener('close', () => res(false)); });
    assert.equal(abrio, false, url);
  }
});

test('WS: un ticket sirve una sola vez', async () => {
  const s = await loginMovil(VENDEDOR);
  const t = (await http('POST', '/api/ws/ticket', { token: s.token })).datos.ticket;
  const abrir = () => new Promise((res) => {
    const ws = new WebSocket(`${WS_BASE}/ws/eventos?ticket=${t}`);
    ws.addEventListener('open', () => res({ ws, ok: true }));
    ws.addEventListener('error', () => res({ ok: false }));
  });
  const a = await abrir();
  assert.equal(a.ok, true);
  const b = await abrir();
  assert.equal(b.ok, false, 'segundo uso rechazado');
  a.ws.close();
  await http('POST', '/api/auth/logout', { token: s.token });
});

test('WS: lo que registra un dispositivo llega a los demas (productos, entradas y ventas)', async () => {
  const admin = await loginMovil(ADMIN);
  const vend = await loginMovil(VENDEDOR);
  const a = await abrirWs(admin.token);
  const v = await abrirWs(vend.token);
  assert.ok(await esperarMensaje(a.mensajes, (m) => m.tipo === 'hola'), 'saludo inicial');

  const creado = await http('POST', '/api/productos', { token: admin.token, cuerpo: { nombre: nombreUnico('WS'), stock: 20, precio: 9.5 } });
  assert.equal(creado.status, 201);
  assert.ok(await esperarMensaje(v.mensajes, (m) => m.tipo === 'cambio' && m.entidad === 'producto'), 'el vendedor se entera del producto nuevo');

  assert.equal((await http('POST', '/api/movimientos', { token: admin.token, cuerpo: { productoId: creado.datos.id, tipo: 'ENTRADA', cantidad: 5 } })).status, 201);
  assert.ok(await esperarMensaje(v.mensajes, (m) => m.entidad === 'movimiento'), 'entrada de inventario');

  assert.equal((await http('POST', '/api/ventas', { token: vend.token, cuerpo: { productoId: creado.datos.id, cantidad: 2 } })).status, 201);
  assert.ok(await esperarMensaje(a.mensajes, (m) => m.entidad === 'venta'), 'el administrador se entera de la venta');

  // El aviso no lleva datos de negocio: se vuelven a pedir por REST y PostgreSQL manda.
  const aviso = a.mensajes.find((m) => m.entidad === 'venta');
  assert.deepEqual(Object.keys(aviso).sort(), ['entidad', 'tipo', 'ts']);
  assert.equal((await http('GET', '/api/productos/' + creado.datos.id, { token: vend.token })).datos.stock, 23);

  // Una venta rechazada (409) no genera aviso.
  const antes = a.mensajes.length;
  assert.equal((await http('POST', '/api/ventas', { token: vend.token, cuerpo: { productoId: creado.datos.id, cantidad: 9999 } })).status, 409);
  await esperar(400);
  assert.equal(a.mensajes.length, antes);

  await http('DELETE', '/api/productos/' + creado.datos.id, { token: admin.token });
  a.ws.close(); v.ws.close();
  await http('POST', '/api/auth/logout', { token: admin.token });
  await http('POST', '/api/auth/logout', { token: vend.token });
});

test('WS: al revocar la sesion el servidor cierra el socket (4401) y deja de enviarle datos', async () => {
  const admin = await loginMovil(ADMIN);
  const vend = await loginMovil(VENDEDOR);
  const v = await abrirWs(vend.token);
  const a = await abrirWs(admin.token);
  assert.ok(await esperarMensaje(v.mensajes, (m) => m.tipo === 'hola'));

  const propias = await http('GET', '/api/auth/sesiones', { token: vend.token });
  const miSesion = propias.datos.find((s) => s.actual).id;
  assert.equal((await http('DELETE', '/api/auth/sesiones/' + miSesion, { token: admin.token })).status, 204);

  const codigo = await Promise.race([v.cierre, esperar(5000).then(() => 'sigue abierto')]);
  assert.equal(codigo, 4401, 'cierre por sesion revocada');

  // El administrador sigue conectado y recibe; el revocado ya no.
  const antes = v.mensajes.length;
  await http('POST', '/api/productos', { token: admin.token, cuerpo: { nombre: nombreUnico('WS-REV'), stock: 1, precio: 1 } })
    .then((r) => http('DELETE', '/api/productos/' + r.datos.id, { token: admin.token }));
  assert.ok(await esperarMensaje(a.mensajes, (m) => m.tipo === 'cambio'));
  assert.equal(v.mensajes.length, antes, 'el socket revocado no recibe nada mas');

  a.ws.close();
  await http('POST', '/api/auth/logout', { token: admin.token });
});

test('WS: reconectar con la sesion ya revocada es imposible (no se obtiene ticket)', async () => {
  const s = await loginMovil(VENDEDOR);
  await http('POST', '/api/auth/logout', { token: s.token });
  assert.equal((await http('POST', '/api/ws/ticket', { token: s.token })).status, 401);
});

// ---------------------------------------------------------------- exposicion
test('SEGURIDAD: las rutas internas entre servicios no se alcanzan desde afuera', async () => {
  assert.equal((await http('GET', '/internal/sesiones/00000000-0000-0000-0000-000000000000/activa')).status, 404);
  assert.equal((await http('POST', '/internal/sesiones/00000000-0000-0000-0000-000000000000/revocar')).status, 404);
});

test('SEGURIDAD: nginx es el unico punto de entrada (cabeceras de seguridad y WebSocket habilitado)', async () => {
  const resp = await fetch(BASE + '/');
  assert.equal(resp.headers.get('x-content-type-options'), 'nosniff');
  assert.equal(resp.headers.get('x-frame-options'), 'DENY');
  assert.match(resp.headers.get('content-security-policy') || '', /default-src 'self'/);
  if (BASE.startsWith('https')) assert.match(resp.headers.get('strict-transport-security') || '', /max-age/);
  assert.equal((await http('GET', '/health')).status, 200);
});

test('SEGURIDAD: PostgreSQL y los servicios internos no escuchan en el equipo (solo se prueba en local)', async (t) => {
  if (!/localhost|127\.0\.0\.1/.test(BASE)) return t.skip('solo aplica cuando BASE_URL es el equipo local');
  const abierto = (puerto) => new Promise((res) => {
    const s = net.connect({ host: '127.0.0.1', port: puerto, timeout: 1500 });
    s.on('connect', () => { s.destroy(); res(true); });
    s.on('error', () => res(false));
    s.on('timeout', () => { s.destroy(); res(false); });
  });
  for (const puerto of [5432, 8081, 8082]) {
    assert.equal(await abierto(puerto), false, `el puerto ${puerto} no debe estar publicado`);
  }
});
