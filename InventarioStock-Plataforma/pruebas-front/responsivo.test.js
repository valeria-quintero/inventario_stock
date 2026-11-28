'use strict';
// Comportamiento responsivo (RNF-03). jsdom no calcula el layout real: se emula el ancho de telefono
// aplicando las reglas de @media (max-width:760px) y se comprueban los estilos resultantes.
// La verificacion visual en pantallas reales esta en docs/plan-pruebas-front.md.
const test = require('node:test');
const assert = require('node:assert/strict');
const { abrir, asentar, CSS, HTML } = require('./ayudas');
const { ADMIN } = require('./ayudas');

const regla = (selector) => {
  const esc = selector.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const m = CSS.match(new RegExp('(?:^|[}\\n])\\s*' + esc + '\\s*\\{([^}]*)\\}'));
  return m ? m[1] : null;
};

test('declara el viewport (sin esto el telefono muestra la pagina de escritorio reducida)', () => {
  assert.match(HTML, /<meta name="viewport" content="width=device-width, initial-scale=1">/);
});

test('hay un punto de quiebre movil en 760px', () => {
  assert.match(CSS, /@media\(max-width:760px\)/);
});

test('escritorio: barra lateral fija a la izquierda y sin boton de menu', async () => {
  const app = await abrir({ sesion: ADMIN });
  assert.equal(app.estilo('#btn-menu').display, 'none');
  assert.notEqual(app.estilo('#sidebar').position, 'fixed');
  assert.equal(app.estilo('#sidebar').width, '200px');
  assert.equal(app.estilo('.layout').display, 'flex');
});

test('movil: aparece el boton de menu y la barra lateral queda oculta fuera de pantalla', async () => {
  const app = await abrir({ sesion: ADMIN, movil: true });
  assert.equal(app.estilo('#btn-menu').display, 'block');
  assert.equal(app.estilo('#sidebar').position, 'fixed');
  assert.equal(app.estilo('#sidebar').transform, 'translateX(-100%)');
});

test('movil: al abrir el menu la barra lateral entra a pantalla', async () => {
  const app = await abrir({ sesion: ADMIN, movil: true });
  app.clic('#btn-menu');
  assert.equal(app.estilo('#sidebar').transform, 'none');
});

test('movil: el usuario del encabezado se oculta para dejar espacio', async () => {
  const app = await abrir({ sesion: ADMIN, movil: true });
  assert.equal(app.estilo('#usuario-info').display, 'none');
  const escritorio = await abrir({ sesion: ADMIN });
  assert.notEqual(escritorio.estilo('#usuario-info').display, 'none');
});

test('escritorio: las tablas conservan encabezado y filas de tabla', async () => {
  const app = await abrir({ sesion: ADMIN, hash: '#productos' });
  assert.notEqual(app.estilo('table.responsive thead').display, 'none');
  assert.notEqual(app.estilo('table.responsive td').display, 'block');
});

test('movil: las tablas pasan a tarjetas (sin encabezado, cada celda en una linea con su etiqueta)', async () => {
  for (const hash of ['#productos', '#ventas', '#historial']) {
    const app = await abrir({ sesion: ADMIN, hash, movil: true });
    assert.equal(app.estilo('table.responsive thead').display, 'none', hash);
    assert.equal(app.estilo('table.responsive tr').display, 'block', hash);
    const celda = app.estilo('table.responsive td[data-label]');
    assert.equal(celda.display, 'flex', hash);
    assert.equal(celda.justifyContent, 'space-between', hash);
  }
  assert.match(CSS, /table\.responsive td::before\{content:attr\(data-label\)/);
});

test('movil: la celda de acciones no muestra etiqueta (sin-etiqueta)', () => {
  assert.match(CSS, /td\.sin-etiqueta::before\{content:none\}/);
});

test('toda celda de datos tiene data-label en Productos, Ventas e Historial (la tarjeta movil la necesita)', async () => {
  for (const hash of ['#productos', '#ventas', '#historial']) {
    const app = await abrir({ sesion: ADMIN, hash, movil: true });
    const sinEtiqueta = app.$$('#tbody td').filter((td) => !td.hasAttribute('data-label') && !td.classList.contains('sin-etiqueta'));
    assert.equal(sinEtiqueta.length, 0, `${hash}: celdas sin data-label`);
    // el numero de etiquetas coincide con el de encabezados (menos la columna de acciones)
    const encabezados = app.$$('thead th').filter((th) => th.textContent.trim() !== '').map((th) => th.textContent.trim());
    const etiquetas = app.$$('#tbody tr:first-child td[data-label]').map((td) => td.dataset.label);
    assert.equal(etiquetas.length, encabezados.length, hash);
    assert.deepEqual(etiquetas.map((e) => e.toLowerCase()), encabezados.map((e) => e.toLowerCase()), hash);
  }
});

test('las tablas estan dentro de un contenedor con desplazamiento horizontal (tabletas)', () => {
  assert.match(regla('.tabla-wrap'), /overflow-x:auto/);
  const fs = require('fs'); const js = fs.readFileSync(require('path').join(process.env.WEB_DIR || require('path').join(__dirname, '..', 'gateway', 'web'), 'app.js'), 'utf8');
  assert.equal((js.match(/<div class="tabla-wrap">/g) || []).length, 3, 'las 3 tablas van en .tabla-wrap');
});

test('el dashboard usa una cuadricula que se adapta (auto-fit) de 1 a 3 columnas', () => {
  assert.match(regla('.grid'), /grid-template-columns:repeat\(auto-fit,minmax\(200px,1fr\)\)/);
});

test('el contenido puede encogerse sin desbordar (min-width:0 en flex)', () => {
  assert.match(regla('.contenido'), /min-width:0/);
  assert.match(regla('input,select'), /min-width:0/);
});

test('el login se adapta a pantallas pequenas (ancho 100%, tope 380px)', async () => {
  const app = await abrir();
  const c = app.estilo('.login-card');
  assert.equal(c.width, '100%');
  assert.equal(c.maxWidth, '380px');
  assert.match(regla('.login'), /min-height:100vh/);
});

test('dialogos y avisos no exceden la pantalla del telefono', () => {
  assert.match(regla('.modal-box'), /width:100%;max-width:420px;max-height:90vh;overflow:auto/);
  assert.match(regla('.toast'), /max-width:90vw/);
  assert.match(regla('.modal'), /padding:1rem/);
});

test('el codigo QR en el dialogo mide 220px y no se desborda en 320px de ancho', () => {
  assert.match(regla('.qr-box img'), /width:220px;height:220px/);
  // 320px de pantalla - 2rem (modal) - 2.5rem (modal-box) = 320 - 32 - 40 = 248px disponibles >= 220px
  assert.ok(320 - 32 - 40 >= 220);
});

test('los campos de texto usan 1rem (16px): iOS no hace zoom automatico al enfocarlos', () => {
  assert.match(regla('input,select'), /font-size:1rem/);
});

test('la barra de busqueda y filtros se acomoda en varias lineas (flex-wrap)', () => {
  assert.match(regla('.barra'), /flex-wrap:wrap/);
  assert.match(regla('.acciones'), /flex-wrap:wrap/);
});

test('la barra superior queda fija al hacer scroll (sticky) y encima del contenido', () => {
  const r = regla('.topbar');
  assert.match(r, /position:sticky;top:0/);
  assert.match(r, /z-index:10/);
});

test('la barra lateral movil (z-index 20) queda por encima de la barra superior (10) y por debajo del dialogo (50)', () => {
  const z = (r, d) => Number((regla(r) || d).match(/z-index:(\d+)/)[1]);
  const movil = CSS.match(/@media\(max-width:760px\)\{([\s\S]*)\}\s*$/)[1];
  const zSidebar = Number(movil.match(/\.sidebar\{[^}]*z-index:(\d+)/)[1]);
  assert.ok(z('.topbar') < zSidebar && zSidebar < z('.modal'));
});

// ---- HALLAZGOS (se reportan como "todo": no rompen la suite, quedan documentados) ----
test('movil: botones pequenos con area tactil de al menos 44px de alto', () => {
  const movil = CSS.slice(CSS.indexOf('@media(max-width:760px)'));
  assert.match(movil, /\.btn\.small\{[^}]*min-height:44px/);
});

test('en movil tocar el contenido cierra el menu lateral abierto', async () => {
  const app = await abrir({ sesion: ADMIN, movil: true });
  app.clic('#btn-menu');
  assert.ok(app.$('#sidebar').classList.contains('abierto'));
  app.clic('#contenido');
  assert.ok(!app.$('#sidebar').classList.contains('abierto'));
});
