'use strict';
/* Cliente web de InventarioStock. Habla con el API Gateway (mismo origen): /api/auth/..., /api/... y /ws/...
 * No contiene direcciones de servidor: todo es relativo al sitio desde el que se cargó la página. */

const $ = (s, r = document) => r.querySelector(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const dinero = (n) => Number(n).toLocaleString('es-MX', { style: 'currency', currency: 'MXN' });

/* ---------- Sesión ----------
 * El access token (corto, 15 min) vive en sessionStorage de esta pestaña. El refresh token NUNCA llega al
 * JavaScript: el servidor lo guarda en una cookie HttpOnly + Secure + SameSite=Strict (ruta /api/auth) y
 * el navegador la envía solo a /api/auth/refresh y /api/auth/logout. En localStorage solo queda una marca
 * ("hay sesión") para saber si vale la pena intentar renovar al abrir la página; no contiene ningún dato.
 * La dirección del servidor es siempre el propio origen (rutas relativas): no hay URL fija en el código. */
const MARCA_SESION = 'inventario_sesion_activa';
const Sesion = {
  guardar(r) {
    sessionStorage.setItem('sesion', JSON.stringify({
      token: r.token, usuario: r.usuario, rol: r.rol, expira: Date.now() + r.expiraEnSegundos * 1000
    }));
    try { localStorage.setItem(MARCA_SESION, '1'); } catch (e) { /* almacenamiento bloqueado */ }
  },
  /** Sesión con access token vigente, o null. */
  obtener() {
    try {
      const s = JSON.parse(sessionStorage.getItem('sesion'));
      if (s && s.expira > Date.now()) return s;
    } catch (e) { /* sin sesión */ }
    sessionStorage.removeItem('sesion');
    return null;
  },
  /** Sesión guardada aunque el access token ya haya vencido (se puede renovar con la cookie). */
  leer() {
    try { return JSON.parse(sessionStorage.getItem('sesion')); } catch (e) { return null; }
  },
  hayMarca() { try { return localStorage.getItem(MARCA_SESION) === '1'; } catch (e) { return false; } },
  cerrar() {
    sessionStorage.removeItem('sesion');
    try { localStorage.removeItem(MARCA_SESION); } catch (e) { /* nada */ }
  }
};
const esAdmin = () => (Sesion.obtener() || Sesion.leer())?.rol === 'ADMINISTRADOR';

/* ---------- Renovación automática ---------- */
let renovando = null;
/** true = renovada; false = el servidor la rechazó (revocada o vencida); 'red' = no se pudo consultar. */
function renovarSesion() {
  if (renovando) return renovando;
  renovando = (async () => {
    let resp;
    try {
      resp = await fetch('/api/auth/refresh', { method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json', 'X-Client': 'web' } });
    } catch (e) { return 'red'; }
    if (resp.status >= 500) return 'red';
    if (!resp.ok) return false;
    try { Sesion.guardar(await resp.json()); } catch (e) { return false; }
    return true;
  })().finally(() => { renovando = null; });
  return renovando;
}

/* ---------- API ---------- */
const RUTAS_AUTH_PUBLICAS = ['/api/auth/login', '/api/auth/refresh'];
async function api(ruta, opciones = {}) {
  const publica = RUTAS_AUTH_PUBLICAS.includes(ruta);
  // Renueva antes de que venza el access token (margen de 30 s).
  const previa = Sesion.leer();
  if (!publica && previa && previa.expira - Date.now() < 30000) {
    const r = await renovarSesion();
    if (r === false) { salir(false); throw new Error('Sesión expirada'); }
  }
  const enviar = () => {
    const s = Sesion.leer();
    return fetch(ruta, {
      method: opciones.method || 'GET',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', ...(publica ? { 'X-Client': 'web' } : {}), ...(s && !publica ? { Authorization: 'Bearer ' + s.token } : {}) },
      body: opciones.body ? JSON.stringify(opciones.body) : undefined
    });
  };
  let resp;
  try {
    resp = await enviar();
    if (resp.status === 401 && !publica) {
      // Token vencido o sesión revocada: se intenta renovar una vez y se repite la petición.
      const r = await renovarSesion();
      if (r === false) { salir(false); throw new Error('Sesión expirada'); }
      if (r !== true) throw new Error('sin red'); // no se pudo consultar: no es lo mismo que sesión revocada
      resp = await enviar();
    }
  } catch (e) {
    if (e.message === 'Sesión expirada') throw e;
    // Sin red o servidor caído: mensaje comprensible en lugar del texto técnico del navegador.
    throw new Error('No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.');
  }
  if (resp.status === 401 && !publica) { salir(false); throw new Error('Sesión expirada'); }
  if (resp.status === 204) return null;
  let datos = null;
  try { datos = await resp.json(); } catch (e) { /* sin cuerpo */ }
  if (!resp.ok) throw new Error(datos?.mensaje || 'Error ' + resp.status);
  return datos;
}

/* ---------- UI auxiliar ---------- */
let toastTimer;
function aviso(texto, error = false) {
  const t = $('#toast');
  t.textContent = texto;
  t.className = 'toast' + (error ? ' err' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add('hidden'), 3500);
}
function modal(titulo, cuerpoHtml, acciones) {
  $('#modal-titulo').textContent = titulo;
  $('#modal-cuerpo').innerHTML = cuerpoHtml;
  const cont = $('#modal-acciones');
  cont.innerHTML = '';
  acciones.forEach((a) => {
    const b = document.createElement('button');
    b.className = 'btn ' + (a.clase || '');
    b.textContent = a.texto;
    b.onclick = () => a.fn ? a.fn() : cerrarModal();
    cont.appendChild(b);
  });
  $('#modal').classList.remove('hidden');
  const primero = $('#modal-cuerpo input');
  if (primero) primero.focus();
}
const cerrarModal = () => $('#modal').classList.add('hidden');
const manejar = (fn) => async (...a) => { try { await fn(...a); } catch (e) { aviso(e.message, true); } };

function qrDataUrl(texto) {
  const qr = qrcode(0, 'M');
  qr.addData(texto);
  qr.make();
  return qr.createDataURL(6, 4);
}

/* ---------- Vistas ---------- */
const Vistas = {
  async dashboard(el) {
    const k = (t, v) => `<div class="card kpi"><div class="titulo">${t}</div><div class="valor">${esc(v)}</div></div>`;
    const pintar = (d) => {
      el.innerHTML = `<h2>Dashboard</h2><div class="grid">
      ${k('Total de productos', d.totalProductos)}
      ${k('Stock total', d.stockTotal)}
      ${k('Valor del inventario', dinero(d.valorInventario))}
      ${k('Estado del inventario', d.estadoInventario)}
      ${k('Producto más vendido', d.productoMasVendido)}
      ${k('Productos con stock bajo', d.productosStockBajo)}</div>`;
    };
    let ultimo = await api('/api/reportes/dashboard');
    pintar(ultimo);
    // Actualización automática: solo se redibuja si cambió algo.
    return async () => {
      const nuevo = await api('/api/reportes/dashboard');
      if (JSON.stringify(nuevo) !== JSON.stringify(ultimo)) { ultimo = nuevo; pintar(nuevo); }
    };
  },

  async productos(el) {
    const admin = esAdmin();
    el.innerHTML = `<h2>Productos</h2>
      <div class="barra"><input id="buscar" type="search" placeholder="Buscar producto…">
      ${admin ? '<button id="catalogo" class="btn">Buscar en catálogo</button> <button id="nuevo" class="btn primary">+ Nuevo</button>' : ''}</div>
      <div class="tabla-wrap"><table class="responsive"><thead><tr><th>Nombre</th><th>Stock</th><th>Precio</th><th>Código QR</th><th></th></tr></thead><tbody id="tbody"></tbody></table></div>`;
    let lista = await api('/api/productos');
    const pintar = () => {
      const q = $('#buscar').value.trim().toLowerCase();
      const filas = lista.filter((p) => p.nombre.toLowerCase().includes(q) || p.codigoQr.toLowerCase().includes(q));
      $('#tbody').innerHTML = filas.map((p) => `<tr>
        <td data-label="Nombre">${esc(p.nombre)}</td>
        <td data-label="Stock">${p.stock} ${p.stockBajo ? '<span class="badge bajo">Stock bajo</span>' : ''}</td>
        <td data-label="Precio">${dinero(p.precio)}</td>
        <td data-label="Código QR">${esc(p.codigoQr)}</td>
        <td class="sin-etiqueta"><div class="acciones">
          <button class="btn small" data-a="qr" data-id="${p.id}">Ver QR</button>
          ${admin ? `<button class="btn small" data-a="entrada" data-id="${p.id}">Entrada</button>
          <button class="btn small" data-a="salida" data-id="${p.id}">Salida</button>
          <button class="btn small" data-a="editar" data-id="${p.id}">Editar</button>
          <button class="btn small danger" data-a="eliminar" data-id="${p.id}">Eliminar</button>` : ''}
        </div></td></tr>`).join('') || '<tr><td colspan="5">Sin productos</td></tr>';
    };
    const recargar = async () => { lista = await api('/api/productos'); pintar(); };
    // Actualización automática: conserva la búsqueda escrita y solo redibuja si cambió algo.
    const refrescar = async () => {
      const nueva = await api('/api/productos');
      if (JSON.stringify(nueva) !== JSON.stringify(lista)) { lista = nueva; pintar(); }
    };
    pintar();
    $('#buscar').oninput = pintar;
    if (admin) $('#nuevo').onclick = () => formProducto(null, recargar);
    if (admin) $('#catalogo').onclick = () => buscarCatalogo(recargar);
    $('#tbody').onclick = manejar(async (ev) => {
      const b = ev.target.closest('button[data-a]');
      if (!b) return;
      const p = lista.find((x) => x.id === Number(b.dataset.id));
      switch (b.dataset.a) {
        case 'qr': return mostrarQr(p);
        case 'editar': return formProducto(p, recargar);
        case 'entrada': return formMovimiento(p, 'ENTRADA', recargar);
        case 'salida': return formMovimiento(p, 'SALIDA', recargar);
        case 'eliminar':
          return modal('Eliminar producto', `<p>¿Eliminar <b>${esc(p.nombre)}</b>? Su historial se conserva.</p>`, [
            { texto: 'Cancelar' },
            { texto: 'Eliminar', clase: 'danger', fn: manejar(async () => { await api('/api/productos/' + p.id, { method: 'DELETE' }); cerrarModal(); aviso('Producto eliminado'); await recargar(); }) }
          ]);
      }
    });
    return refrescar;
  },

  async ventas(el) {
    el.innerHTML = `<h2>Ventas</h2><div class="tabla-wrap"><table class="responsive"><thead><tr><th>Producto</th><th>Disponible</th><th>Precio</th><th>Cantidad</th><th></th></tr></thead><tbody id="tbody"></tbody></table></div>`;
    let ultima = '';
    const dibujar = (lista) => {
      // Conserva las cantidades que el usuario ya escribió al redibujar la tabla.
      const previas = {};
      el.querySelectorAll('#tbody input').forEach((i) => { previas[i.id] = i.value; });
      ultima = JSON.stringify(lista);
      $('#tbody').innerHTML = lista.map((p) => `<tr>
        <td data-label="Producto">${esc(p.nombre)}</td>
        <td data-label="Disponible">${p.stock}</td>
        <td data-label="Precio">${dinero(p.precio)}</td>
        <td data-label="Cantidad"><input type="number" min="1" value="1" id="c${p.id}" style="width:90px"></td>
        <td class="sin-etiqueta"><button class="btn small primary" data-id="${p.id}">Vender</button></td></tr>`).join('') || '<tr><td colspan="5">Sin productos</td></tr>';
      Object.entries(previas).forEach(([id, v]) => { const i = $('#' + id); if (i) i.value = v; });
    };
    const pintar = async () => dibujar(await api('/api/productos'));
    const refrescar = async () => {
      const nueva = await api('/api/productos');
      if (JSON.stringify(nueva) !== ultima) dibujar(nueva);
    };
    await pintar();
    $('#tbody').onclick = manejar(async (ev) => {
      const b = ev.target.closest('button[data-id]');
      if (!b) return;
      const cantidad = parseInt($('#c' + b.dataset.id).value, 10);
      if (!(cantidad >= 1)) throw new Error('Cantidad inválida');
      await api('/api/ventas', { method: 'POST', body: { productoId: Number(b.dataset.id), cantidad } });
      aviso('Venta registrada');
      await pintar();
      const campo = $('#c' + b.dataset.id);
      if (campo) campo.value = 1;
    });
    return refrescar;
  },

  async historial(el) {
    el.innerHTML = `<h2>Historial de movimientos</h2>
      <div class="barra"><label>Tipo <select id="tipo"><option value="">Todos</option><option>ALTA</option><option>ENTRADA</option><option>SALIDA</option><option>VENTA</option><option>AJUSTE</option></select></label></div>
      <div class="tabla-wrap"><table class="responsive"><thead><tr><th>Fecha</th><th>Producto</th><th>Tipo</th><th>Cantidad</th><th>Usuario</th></tr></thead><tbody id="tbody"></tbody></table></div>`;
    let ultima = '';
    const consultar = () => api('/api/movimientos?limite=300' + ($('#tipo').value ? '&tipo=' + $('#tipo').value : ''));
    const dibujar = (lista) => {
      ultima = JSON.stringify(lista);
      $('#tbody').innerHTML = lista.map((m) => `<tr>
        <td data-label="Fecha">${new Date(m.fecha).toLocaleString('es-MX')}</td>
        <td data-label="Producto">${esc(m.producto)}</td>
        <td data-label="Tipo"><span class="badge ${esc(m.tipo)}">${esc(m.tipo)}</span></td>
        <td data-label="Cantidad">${m.cantidad}</td>
        <td data-label="Usuario">${esc(m.usuario || '—')}</td></tr>`).join('') || '<tr><td colspan="5">Sin movimientos</td></tr>';
    };
    const pintar = manejar(async () => dibujar(await consultar()));
    $('#tipo').onchange = pintar;
    await pintar();
    return async () => {
      const nueva = await consultar();
      if (JSON.stringify(nueva) !== ultima) dibujar(nueva);
    };
  }
};

function mostrarQr(p) {
  modal('Código QR', `<div class="qr-box"><img alt="QR de ${esc(p.nombre)}" src="${qrDataUrl(p.codigoQr)}"><p><b>${esc(p.nombre)}</b><br><span class="muted">${esc(p.codigoQr)}</span></p></div>`, [{ texto: 'Cerrar' }]);
}

function formProducto(p, alGuardar) {
  const nuevo = !p;
  modal(nuevo ? 'Nuevo producto' : 'Editar producto', `
    <label>Nombre<input id="f-nombre" value="${esc(p?.nombre)}" maxlength="100"></label>
    <label>Stock<input id="f-stock" type="number" min="0" value="${p ? p.stock : 0}"></label>
    <label>Precio<input id="f-precio" type="number" min="0" step="0.01" value="${p ? p.precio : ''}"></label>
    ${nuevo ? '<p class="muted">El código QR se genera automáticamente a partir del nombre.</p>' : ''}`, [
    { texto: 'Cancelar' },
    { texto: 'Guardar', clase: 'primary', fn: manejar(async () => {
      const nombre = $('#f-nombre').value.trim();
      const stock = parseInt($('#f-stock').value, 10);
      const precio = parseFloat($('#f-precio').value);
      if (!nombre || !(stock >= 0) || !(precio >= 0)) throw new Error('Completa nombre, stock y precio válidos');
      if (nuevo) await api('/api/productos', { method: 'POST', body: { nombre, stock, precio } });
      else await api('/api/productos/' + p.id, { method: 'PUT', body: { nombre, stock, precio } });
      cerrarModal(); aviso('Producto guardado'); await alGuardar();
    }) }
  ]);
}

/* Catálogo externo (Open Food Facts, consultado por el servidor): trae nombre y código de barras;
 * el precio y el stock inicial los captura el administrador. */
function buscarCatalogo(alGuardar) {
  const lista = [];
  const pintar = () => {
    $('#cat-resultados').innerHTML = lista.map((r, i) => `<div class="barra"><span><b>${esc(r.nombre)}</b> <span class="muted">${esc(r.marca)} ${esc(r.cantidad)} · ${esc(r.codigoBarras)}</span></span>
      <button class="btn small primary" data-i="${i}">Añadir</button></div>`).join('') || '<p class="muted">Sin resultados</p>';
  };
  const buscar = manejar(async () => {
    const q = $('#cat-q').value.trim();
    if (q.length < 2) throw new Error('Escribe al menos 2 caracteres');
    $('#cat-resultados').innerHTML = '<p class="muted">Buscando…</p>';
    lista.splice(0, lista.length, ...(await api('/api/catalogo/buscar?q=' + encodeURIComponent(q))));
    pintar();
    $('#cat-resultados').onclick = (ev) => {
      const b = ev.target.closest('button[data-i]');
      if (b) anadirDeCatalogo(lista[Number(b.dataset.i)], alGuardar);
    };
  });
  modal('Buscar en catálogo', `<label>Nombre o código de barras<input id="cat-q" maxlength="80"></label>
    <div id="cat-resultados"></div>`, [{ texto: 'Cerrar' }, { texto: 'Buscar', clase: 'primary', fn: buscar }]);
  $('#cat-q').onkeydown = (ev) => { if (ev.key === 'Enter') buscar(); };
}

function anadirDeCatalogo(r, alGuardar) {
  modal('Añadir al inventario', `<p><b>${esc(r.nombre)}</b><br><span class="muted">${esc(r.codigoBarras)}</span></p>
    <label>Stock inicial<input id="f-stock" type="number" min="0" value="0"></label>
    <label>Precio de venta<input id="f-precio" type="number" min="0" step="0.01"></label>`, [
    { texto: 'Cancelar' },
    { texto: 'Añadir', clase: 'primary', fn: manejar(async () => {
      const stock = parseInt($('#f-stock').value, 10);
      const precio = parseFloat($('#f-precio').value);
      if (!(stock >= 0) || !(precio >= 0)) throw new Error('Captura stock y precio válidos');
      await api('/api/productos', { method: 'POST', body: { nombre: r.nombre, stock, precio, codigoQr: r.codigoBarras } });
      cerrarModal(); aviso('Producto añadido'); await alGuardar();
    }) }
  ]);
}

function formMovimiento(p, tipo, alGuardar) {
  modal(tipo === 'ENTRADA' ? 'Registrar entrada' : 'Registrar salida',
    `<p>${esc(p.nombre)} · stock actual: <b>${p.stock}</b></p><label>Cantidad<input id="f-cant" type="number" min="1" value="1"></label>`, [
    { texto: 'Cancelar' },
    { texto: 'Registrar', clase: 'primary', fn: manejar(async () => {
      const cantidad = parseInt($('#f-cant').value, 10);
      if (!(cantidad >= 1)) throw new Error('Cantidad inválida');
      await api('/api/movimientos', { method: 'POST', body: { productoId: p.id, tipo, cantidad } });
      cerrarModal(); aviso('Movimiento registrado'); await alGuardar();
    }) }
  ]);
}

/* ---------- Tiempo real (WebSocket) ----------
 * El servidor avisa {"tipo":"cambio","entidad":...} cuando cualquier dispositivo registra una venta, un
 * producto o un movimiento. El aviso no trae datos: la vista abierta los vuelve a pedir por REST (con los
 * permisos de su rol), así PostgreSQL sigue siendo la fuente de verdad.
 * Autenticación: ticket de un solo uso (POST /api/ws/ticket) en lugar del token en la URL.
 * Reconexión: espera exponencial 1 s → 30 s con variación aleatoria; cada reconexión pide los datos de
 * nuevo para ponerse al día con lo que pasó mientras estuvo desconectado. */
const TiempoReal = {
  ws: null, abierto: false, detenido: true, intentos: 0, huboConexion: false,
  timerReconexion: null, timerLatido: null, timerCambio: null,

  iniciar() {
    if (window.TIEMPO_REAL === false) return;
    this.detenido = false;
    this.conectar();
  },

  detener() {
    this.detenido = true;
    clearTimeout(this.timerReconexion); clearInterval(this.timerLatido); clearTimeout(this.timerCambio);
    this.timerReconexion = this.timerLatido = this.timerCambio = null;
    const ws = this.ws;
    this.ws = null; this.abierto = false; this.huboConexion = false; this.intentos = 0;
    if (ws) { ws.onclose = null; try { ws.close(1000); } catch (e) { /* ya cerrado */ } }
    this.pintar();
  },

  async conectar() {
    if (this.detenido || this.ws || !Sesion.leer()) return;
    let t;
    try { t = await api('/api/ws/ticket', { method: 'POST' }); }
    catch (e) { return this.reintentar(); }
    if (this.detenido || this.ws) return;
    const url = (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws/eventos?ticket=' + encodeURIComponent(t.ticket);
    let ws;
    try { ws = new WebSocket(url); } catch (e) { return this.reintentar(); }
    this.ws = ws;
    ws.onopen = () => {
      this.abierto = true; this.intentos = 0; this.pintar();
      clearInterval(this.timerLatido);
      this.timerLatido = setInterval(() => { try { ws.send('ping'); } catch (e) { /* se reconectará */ } }, 25000);
      if (this.huboConexion) tickRefresco();   // se perdió la conexión: ponerse al día
      this.huboConexion = true;
    };
    ws.onmessage = (ev) => {
      let m = null;
      try { m = JSON.parse(ev.data); } catch (e) { return; }
      if (m && m.tipo === 'cambio') this.alCambiar();
    };
    ws.onclose = (ev) => {
      clearInterval(this.timerLatido);
      this.ws = null; this.abierto = false; this.pintar();
      if (this.detenido) return;
      // 4401 = el servidor revocó la sesión: comprobar si el refresh sigue vivo; si no, volver al login.
      if (ev && ev.code === 4401) {
        renovarSesion().then((r) => { if (r === false) salir(false); else this.reintentar(); });
        return;
      }
      this.reintentar();
    };
    ws.onerror = () => { /* onclose se encarga de reconectar */ };
  },

  reintentar() {
    if (this.detenido) return;
    clearTimeout(this.timerReconexion);
    const base = Math.min(30000, 1000 * 2 ** this.intentos++);
    this.timerReconexion = setTimeout(() => this.conectar(), base / 2 + Math.random() * base / 2);
  },

  /** Agrupa ráfagas de avisos (p. ej. una sincronización de varios movimientos) en una sola consulta. */
  alCambiar() {
    clearTimeout(this.timerCambio);
    this.timerCambio = setTimeout(() => tickRefresco(), 150);
  },

  pintar() {
    const el = $('#estado-ws');
    if (!el) return;
    el.className = 'ws ' + (this.abierto ? 'on' : 'off');
    el.title = this.abierto ? 'Sincronización en tiempo real activa' : 'Sin conexión en tiempo real: se actualiza cada pocos segundos';
  }
};
// Al volver a la pestaña con el socket caído, reconectar de inmediato en lugar de esperar el temporizador.
document.addEventListener('visibilitychange', () => {
  if (!document.hidden && !TiempoReal.detenido && !TiempoReal.ws) { TiempoReal.intentos = 0; clearTimeout(TiempoReal.timerReconexion); TiempoReal.conectar(); }
});

/* ---------- Navegación ---------- */
const RUTAS_ADMIN = ['dashboard', 'historial'];

/* ---------- Actualización automática ----------
 * Cada REFRESCO_MS la vista abierta vuelve a pedir sus datos al servidor (y solo se redibuja si
 * cambiaron). Se pausa con la pestaña oculta, con un diálogo abierto o mientras el usuario escribe
 * en un campo, y al volver a la pestaña actualiza de inmediato. Si la sesión venció, api() la cierra. */
const REFRESCO_MS = window.REFRESCO_MS !== undefined ? window.REFRESCO_MS : 8000;
let refrescoTimer = null, refrescarActual = null, refrescando = false, navId = 0;

function detenerRefresco() {
  if (refrescoTimer) clearInterval(refrescoTimer);
  refrescoTimer = null; refrescarActual = null;
}

async function tickRefresco() {
  if (!refrescarActual || refrescando || document.hidden || !Sesion.leer()) return;
  if (!$('#modal').classList.contains('hidden')) return;
  const a = document.activeElement;
  if (a && a.matches && a.matches('#contenido input:not([type=search]), #contenido select')) return;
  refrescando = true;
  try { await refrescarActual(); } catch (e) { /* silencioso: el siguiente ciclo reintenta */ } finally { refrescando = false; }
}

function iniciarRefresco(fn) {
  detenerRefresco();
  if (typeof fn !== 'function') return;
  refrescarActual = fn;   // también lo usan los avisos del WebSocket, aunque el sondeo periódico esté desactivado
  if (REFRESCO_MS > 0) refrescoTimer = setInterval(tickRefresco, REFRESCO_MS);
}

document.addEventListener('visibilitychange', () => { if (!document.hidden) tickRefresco(); });

async function navegar() {
  detenerRefresco();
  const id = ++navId;
  const s = Sesion.leer();
  if (!s) return mostrarLogin();
  let ruta = (location.hash || '').replace('#', '') || (s.rol === 'ADMINISTRADOR' ? 'dashboard' : 'productos');
  if (!Vistas[ruta] || (RUTAS_ADMIN.includes(ruta) && s.rol !== 'ADMINISTRADOR')) ruta = 'productos';
  document.querySelectorAll('.sidebar a').forEach((a) => a.classList.toggle('activo', a.dataset.ruta === ruta));
  $('#sidebar').classList.remove('abierto');
  const el = $('#contenido');
  el.innerHTML = '<p class="muted">Cargando…</p>';
  try { const refrescar = await Vistas[ruta](el); if (id === navId && Sesion.leer()) iniciarRefresco(refrescar); } catch (e) { if (Sesion.leer()) { el.innerHTML = ''; aviso(e.message, true); } }
}

function mostrarLogin() {
  $('#vista-app').classList.add('hidden');
  $('#vista-login').classList.remove('hidden');
  $('#login-password').value = '';
}

function mostrarApp() {
  const s = Sesion.leer();
  $('#vista-login').classList.add('hidden');
  $('#vista-app').classList.remove('hidden');
  $('#usuario-info').textContent = s.usuario + ' · ' + s.rol.toLowerCase();
  document.querySelectorAll('[data-admin]').forEach((a) => a.classList.toggle('hidden', s.rol !== 'ADMINISTRADOR'));
  navegar();
  TiempoReal.iniciar();
}

/** Cierra la sesión. avisar=true revoca también la sesión en el servidor (cierre voluntario). */
function salir(avisar = true) {
  const s = Sesion.leer();
  if (avisar) {
    try {
      fetch('/api/auth/logout', {
        method: 'POST', credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-Client': 'web', ...(s ? { Authorization: 'Bearer ' + s.token } : {}) }
      }).catch(() => { /* sin red: la sesión local se cierra igual */ });
    } catch (e) { /* nada */ }
  }
  TiempoReal.detener();
  detenerRefresco(); Sesion.cerrar(); location.hash = ''; mostrarLogin();
}

$('#form-login').onsubmit = async (ev) => {
  ev.preventDefault();
  $('#login-error').textContent = '';
  try {
    const r = await api('/api/auth/login', { method: 'POST', body: { usuario: $('#login-usuario').value.trim(), password: $('#login-password').value } });
    Sesion.guardar(r);
    mostrarApp();
  } catch (e) { $('#login-error').textContent = e.message; }
};
$('#btn-salir').onclick = () => salir(true);
$('#btn-menu').onclick = () => $('#sidebar').classList.toggle('abierto');
// En móvil, tocar el contenido cierra el menú lateral abierto.
$('#contenido').addEventListener('click', () => $('#sidebar').classList.remove('abierto'));
$('#modal').onclick = (ev) => { if (ev.target.id === 'modal') cerrarModal(); };
window.addEventListener('hashchange', navegar);

async function iniciar() {
  if (Sesion.obtener()) return mostrarApp();
  // Pestaña nueva con una sesión anterior: la cookie HttpOnly permite renovarla sin pedir la contraseña.
  if (Sesion.hayMarca() && (await renovarSesion()) === true) return mostrarApp();
  mostrarLogin();
}
iniciar();
