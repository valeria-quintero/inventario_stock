'use strict';
// Cliente HTTP minimo para hablar con el API Gateway, igual que lo hacen la web y la app movil.
const BASE = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const ADMIN = { usuario: process.env.ADMIN_USER || 'admin', password: process.env.ADMIN_PASSWORD || 'admin1234' };
const VENDEDOR = { usuario: process.env.VENDEDOR_USER || 'vendedor', password: process.env.VENDEDOR_PASSWORD || 'vendedor1234' };

async function http(metodo, ruta, { token, cuerpo, cabeceras } = {}) {
  const resp = await fetch(BASE + ruta, {
    method: metodo,
    headers: {
      ...(cuerpo !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
      ...cabeceras
    },
    body: cuerpo !== undefined ? JSON.stringify(cuerpo) : undefined
  });
  const texto = await resp.text();
  let datos = null;
  try { datos = texto ? JSON.parse(texto) : null; } catch (e) { datos = texto; }
  return { status: resp.status, datos, texto };
}

async function login({ usuario, password }) {
  const r = await http('POST', '/auth/login', { cuerpo: { usuario, password } });
  if (r.status !== 200) throw new Error(`Login de ${usuario} fallo (${r.status}). ¿Esta el stack arriba en ${BASE}?`);
  return r.datos;
}

// Sufijo unico por corrida: las pruebas se pueden repetir sin chocar con datos previos.
const corrida = Date.now().toString(36).toUpperCase();
let n = 0;
const nombreUnico = (base = 'ITEST') => `${base} ${corrida}-${++n}`;

async function crearProducto(token, { nombre = nombreUnico(), stock = 10, precio = 25 } = {}) {
  const r = await http('POST', '/api/productos', { token, cuerpo: { nombre, stock, precio } });
  if (r.status !== 201) throw new Error(`No se pudo crear el producto de prueba: ${r.status} ${r.texto}`);
  return r.datos;
}

const obtener = async (token, id) => (await http('GET', '/api/productos/' + id, { token })).datos;

module.exports = { BASE, ADMIN, VENDEDOR, http, login, corrida, nombreUnico, crearProducto, obtener };
