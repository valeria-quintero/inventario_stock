'use strict';
/**
 * Ayudas para probar el cliente web (gateway/web) sin navegador ni servidor:
 *  - carga index.html + scripts + estilos en jsdom,
 *  - reemplaza fetch por un servidor simulado (rutas definidas por cada prueba),
 *  - permite simular un ancho de pantalla "movil" aplicando las reglas @media (max-width:760px).
 */
const fs = require('fs');
const path = require('path');
const { JSDOM } = require('jsdom');

// WEB_DIR permite probar otra copia del cliente (por ejemplo, para pruebas de mutacion).
const WEB = process.env.WEB_DIR || path.join(__dirname, '..', 'gateway', 'web');
const leer = (f) => fs.readFileSync(path.join(WEB, f), 'utf8');
const HTML = leer('index.html');
const CSS = leer('styles.css');
const SCRIPTS = ['qrcode.js', 'qrcode_utf8.js', 'app.js'].map(leer);

const ADMIN = { token: 'tok-admin', usuario: 'admin', rol: 'ADMINISTRADOR', expiraEnSegundos: 28800 };
const VENDEDOR = { token: 'tok-vend', usuario: 'vendedor', rol: 'VENDEDOR', expiraEnSegundos: 28800 };

const PRODUCTOS = [
  { id: 1, nombre: 'Cafe molido', stock: 60, precio: 85, codigoQr: 'PRODUCTO_CAFE MOLIDO', stockBajo: false },
  { id: 2, nombre: 'Te de manzanilla', stock: 10, precio: 42.5, codigoQr: 'PRODUCTO_TE DE MANZANILLA', stockBajo: true },
  { id: 3, nombre: 'Leche entera', stock: 105, precio: 26.5, codigoQr: 'PRODUCTO_LECHE ENTERA', stockBajo: false }
];
const DASHBOARD = { totalProductos: 3, stockTotal: 175, valorInventario: 6385, estadoInventario: 'Bajo', productoMasVendido: 'Leche entera', productosStockBajo: 1 };
const MOVIMIENTOS = [
  { id: 9, producto: 'Cafe molido', tipo: 'VENTA', cantidad: 2, fecha: '2026-10-02T16:30:00Z', usuario: 'vendedor' },
  { id: 8, producto: 'Leche entera', tipo: 'ENTRADA', cantidad: 50, fecha: '2026-10-01T15:00:00Z', usuario: 'admin' }
];

const json = (status, cuerpo) => ({ status, cuerpo });

/** WebSocket falso: guarda las instancias para que la prueba abra, cierre y envie mensajes a mano. */
class FakeWebSocket {
  static crear() {
    const instancias = [];
    class WS {
      constructor(url) { this.url = url; this.enviados = []; this.readyState = 0; instancias.push(this); }
      send(m) { this.enviados.push(m); }
      close(code = 1000) { this.readyState = 3; if (this.onclose) this.onclose({ code }); }
      abrir() { this.readyState = 1; if (this.onopen) this.onopen({}); }
      recibir(obj) { if (this.onmessage) this.onmessage({ data: JSON.stringify(obj) }); }
      cerrarServidor(code = 1006) { this.readyState = 3; if (this.onclose) this.onclose({ code }); }
    }
    WS.instancias = instancias;
    return WS;
  }
}

/** Rutas por defecto del servidor simulado; cada prueba puede sobreescribirlas. */
function rutasBase() {
  return {
    'POST /api/auth/login': (req) => req.body.password === 'admin1234' && req.body.usuario === 'admin' ? json(200, ADMIN)
      : req.body.password === 'vendedor1234' && req.body.usuario === 'vendedor' ? json(200, VENDEDOR)
      : json(401, { mensaje: 'Usuario o contrasena incorrectos' }),
    'GET /api/productos': () => json(200, PRODUCTOS),
    'GET /api/reportes/dashboard': () => json(200, DASHBOARD),
    'GET /api/movimientos': () => json(200, MOVIMIENTOS),
    'POST /api/ws/ticket': () => json(200, { ticket: 'tk-1', expiraEnSegundos: 30 }),
    'POST /api/ventas': () => json(201, { id: 10 }),
    'POST /api/productos': () => json(201, { id: 4 }),
    'POST /api/movimientos': () => json(201, { id: 11 }),
    'PUT /api/productos/1': () => json(200, {}),
    'DELETE /api/productos/1': () => ({ status: 204, cuerpo: null })
  };
}

const esperar = (ms = 0) => new Promise((r) => setTimeout(r, ms));

/** Deja correr las promesas pendientes (fetch simulado + render) hasta que el DOM se estabiliza. */
async function asentar(app) {
  for (let i = 0; i < 6; i++) await esperar(5);
}

/**
 * opciones.sesion   → objeto de sesion (ADMIN/VENDEDOR) ya iniciada, o undefined
 * opciones.rutas    → rutas del servidor simulado que reemplazan a las de rutasBase()
 * opciones.hash     → hash inicial de la URL (por ejemplo '#ventas')
 * opciones.movil    → true para aplicar las reglas @media (max-width:760px)
 * opciones.refrescoMs → intervalo de actualizacion automatica (0 = desactivada, por defecto)
 * opciones.storage  → { sessionStorage: {...} } contenido previo (se usa para simular recargas)
 */
async function abrir(opciones = {}) {
  const rutas = { ...rutasBase(), ...(opciones.rutas || {}) };
  const llamadas = [];
  const dom = new JSDOM(HTML.replace(/<script[\s\S]*?<\/script>/g, '').replace(/<link[^>]*>/g, ''), {
    url: 'http://localhost:8080/' + (opciones.hash || ''),
    runScripts: 'outside-only',
    pretendToBeVisual: true
  });
  const { window } = dom;
  const { document } = window;

  // Estilos (con o sin las reglas moviles)
  let css = CSS;
  if (opciones.movil) {
    const m = css.match(/@media\(max-width:760px\)\{([\s\S]*)\}\s*$/);
    css = css.replace(m[0], '') + '\n' + m[1];
  } else {
    css = css.replace(/@media\(max-width:760px\)\{[\s\S]*\}\s*$/, '');
  }
  const estilo = document.createElement('style');
  estilo.textContent = css;
  document.head.appendChild(estilo);

  // Estado previo del navegador
  const previo = opciones.storage?.sessionStorage || {};
  Object.entries(previo).forEach(([k, v]) => window.sessionStorage.setItem(k, v));
  if (opciones.sesion) {
    window.sessionStorage.setItem('sesion', JSON.stringify({
      token: opciones.sesion.token, usuario: opciones.sesion.usuario, rol: opciones.sesion.rol,
      expira: Date.now() + opciones.sesion.expiraEnSegundos * 1000
    }));
  }

  if (opciones.antes) opciones.antes(window);

  // fetch simulado
  window.fetch = async (ruta, init = {}) => {
    const metodo = init.method || 'GET';
    const [rutaSola] = String(ruta).split('?');
    const req = {
      metodo, ruta: String(ruta), rutaSola,
      encabezados: init.headers || {},
      body: init.body ? JSON.parse(init.body) : undefined
    };
    llamadas.push(req);
    const manejador = rutas[`${metodo} ${rutaSola}`];
    if (!manejador) return { ok: false, status: 404, json: async () => ({ mensaje: 'Sin ruta simulada' }) };
    const r = await (typeof manejador === 'function' ? manejador(req) : manejador);
    if (r instanceof Error) throw r;
    return { ok: r.status >= 200 && r.status < 300, status: r.status, json: async () => { if (r.cuerpo === null) throw new Error('sin cuerpo'); return r.cuerpo; } };
  };

  // Sin actualizacion automatica salvo que la prueba la pida (evita temporizadores abiertos).
  window.REFRESCO_MS = opciones.refrescoMs || 0;
  // Sin WebSocket salvo que la prueba lo pida (evita reconexiones y temporizadores abiertos).
  window.TIEMPO_REAL = opciones.tiempoReal === true ? undefined : false;
  if (opciones.tiempoReal === true) window.WebSocket = FakeWebSocket.crear();
  SCRIPTS.forEach((s) => window.eval(s));
  const app = {
    window, document, llamadas, rutas,
    $: (s) => document.querySelector(s),
    $$: (s) => [...document.querySelectorAll(s)],
    visible: (s) => !document.querySelector(s).classList.contains('hidden'),
    texto: (s) => document.querySelector(s)?.textContent.trim() ?? null,
    sesionGuardada: () => JSON.parse(window.sessionStorage.getItem('sesion')),
    estilo: (s) => window.getComputedStyle(document.querySelector(s)),
    clic(el) { (typeof el === 'string' ? document.querySelector(el) : el).dispatchEvent(new window.MouseEvent('click', { bubbles: true, cancelable: true })); },
    escribir(el, valor) { const e = typeof el === 'string' ? document.querySelector(el) : el; e.value = valor; e.dispatchEvent(new window.Event('input', { bubbles: true })); e.dispatchEvent(new window.Event('change', { bubbles: true })); },
    enviarLogin: async (usuario, password) => {
      app.escribir('#login-usuario', usuario); app.escribir('#login-password', password);
      app.$('#form-login').dispatchEvent(new window.Event('submit', { bubbles: true, cancelable: true }));
      await asentar();
    },
    cambiarHash: async (h) => { window.location.hash = h; await asentar(); },
    llamadasA: (metodo, ruta) => llamadas.filter((l) => l.metodo === metodo && l.rutaSola === ruta),
    cerrar: () => window.close()
  };
  await asentar();
  return app;
}

module.exports = { abrir, asentar, esperar, json, ADMIN, VENDEDOR, PRODUCTOS, DASHBOARD, MOVIMIENTOS, CSS, HTML };
