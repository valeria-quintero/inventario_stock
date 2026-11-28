# InventarioStock – Plataforma (backend + web + despliegue)

Complementa la app Android existente (Kotlin / Compose / Room / Retrofit / Hilt) sin rehacerla.

```
Android ─┐                         ┌─ auth-service (Spring Boot, :8081)  ── auth_db
         ├─HTTPS/JSON + WSS─► gateway ─┤   login · refresh · logout · sesiones revocables
Web ─────┘          (nginx, :8080) └─ inventario-service (Spring Boot, :8082) ── inventario_db
                    sirve la web         productos · movimientos · ventas · reportes · sync · WebSocket
                                         PostgreSQL 16 (un contenedor, una base por servicio)
```

**Publicarlo en Internet con HTTPS gratis (Tailscale Funnel):** ver [docs/DESPLIEGUE-TAILSCALE-FUNNEL.md](docs/DESPLIEGUE-TAILSCALE-FUNNEL.md)
(`scripts\iniciar-funnel.ps1`). La ejecución local de abajo sigue funcionando igual.

## Cómo levantarlo (necesita Docker)

```bash
docker compose up --build
```

- Web: http://localhost:8080
- Usuarios de demostración: `admin / admin1234` (administrador) y `vendedor / vendedor1234`.
- Variables (opcional): copia `.env.example` a `.env` y cambia contraseñas y `JWT_SECRET`. Con Tailscale Funnel los secretos son obligatorios.
- Para borrar los datos: `docker compose down -v`.

## Base de datos

El esquema se crea con `db/schema/` al primer arranque; datos de prueba en `db/seed/`. Ver `db/README.md`.

## API (todas las rutas pasan por el gateway)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| POST | /api/auth/login (`/auth/login` sigue disponible) | público | Access token (15 min) + refresh token (cookie HttpOnly en la web; en el cuerpo para móvil) |
| POST | /api/auth/refresh | refresh token | Renueva y rota el refresh token |
| POST | /api/auth/logout | cualquiera | Revoca la sesión (access + refresh) |
| GET | /api/auth/me | cualquiera | Datos de la sesión |
| GET | /api/auth/sesiones[?todas=true] | cualquiera / admin | Sesiones abiertas |
| DELETE | /api/auth/sesiones/{id}, /api/auth/usuarios/{id}/sesiones | dueño o admin / admin | Revoca sesiones (corta también sus WebSockets) |
| POST | /api/auth/usuarios | admin | Crea usuarios |
| POST | /api/ws/ticket | cualquiera | Ticket de un solo uso para abrir el WebSocket desde el navegador |
| WS | /ws/eventos | ticket o Bearer | Avisos de cambio en tiempo real (sin datos de negocio) |
| GET | /api/productos, /api/productos/{id}, /api/productos/qr/{codigo} | cualquiera | Consulta |
| POST / PUT / DELETE | /api/productos[/{id}] | admin | Alta, edición, baja |
| POST | /api/movimientos | admin | ENTRADA, SALIDA o AJUSTE |
| POST | /api/ventas | cualquiera | Venta (409 si no hay stock) |
| GET | /api/movimientos?tipo=&limite= | admin | Historial |
| GET | /api/reportes/dashboard | admin | Indicadores |
| POST | /api/sync/movimientos | cualquiera* | Movimientos pendientes de la app móvil (*el vendedor solo puede enviar ventas) |

## Pruebas

```bash
# Servicios (Java 17+, Maven)
cd auth-service && mvn test
cd inventario-service && mvn test

# Cliente web (Node 20+): sesiones, navegación, vistas y responsividad
cd pruebas-front && npm install && npm test

# Base de datos (con el contenedor arriba): ver db/README.md
```

- **Servicios:** reglas de dominio, servicios de productos/movimientos/sincronización/reportes, filtro JWT,
  permisos por rol, contrato de errores HTTP, login y tokens.
- **Web (`pruebas-front/`):** 74 pruebas con jsdom y un servidor simulado (no necesitan Docker).
  Los casos marcados *todo* son hallazgos documentados, no fallas.
- **Manuales:** `docs/plan-pruebas-front.md` (dispositivos reales y Android).
- **Base de datos:** `db/pruebas/` (estructura, restricciones, consistencia de stock y rendimiento).

## App Android

El proyecto completo y ya integrado con esta plataforma es la carpeta `Inventario/` (ver su `CAMBIOS-ANDROID.md`).
Ábrelo con Android Studio y ejecútalo.

1. Emulador (compilación *debug*): no hay que configurar nada (`http://10.0.2.2:8080/`).
2. Teléfono físico: en la pantalla de acceso pulsa **Configurar servidor** y escribe `https://TU-DOMINIO.ts.net` (Funnel) o, solo en
   *debug* y misma Wi-Fi, `IP_DE_TU_PC:8080`. La compilación *release* no admite HTTP ni trae direcciones fijas
   (`-PINVENTARIO_BASE_URL=https://...`, ver la guía de Funnel).
3. El login valida contra `/api/auth/login`; los tokens se guardan cifrados (`TokenStore`) y se renuevan solos.
4. **Sincronizar** (en Inventario) envía los movimientos pendientes y descarga los productos; la app sigue funcionando sin conexión con Room.

## Actualización automática y tiempo real

- **Tiempo real (web y Android):** cada venta, producto, entrada o salida avisa por WebSocket a todos los dispositivos
  conectados, que vuelven a pedir los datos por REST (PostgreSQL sigue siendo la fuente de verdad). Reconexión automática con
  puesta al día; al revocar una sesión el servidor cierra sus sockets.
- **Web (respaldo):** la vista abierta vuelve a consultar el servidor cada 8 s y solo se redibuja si cambió algo. Se pausa con
  la pestaña oculta, con un diálogo abierto o mientras se escribe en un campo (ver `REFRESCO_MS` en `app.js`).
- **App:** sincroniza sola mientras Inventario, Ventas, Dashboard o Historial están visibles (ver `CAMBIOS-ANDROID.md`).
- `scripts/preparar-vm.sh dominio` prepara una VM Ubuntu nueva con Docker, claves aleatorias y HTTPS.

## Integración, HTTPS y nube

```bash
./scripts/probar-todo.sh                       # levanta el stack y corre BD + integración + web
cd pruebas-integracion && npm test             # solo integración (stack ya arriba; BASE_URL opcional)

./scripts/generar-certificado.sh               # HTTPS local autofirmado -> https://localhost:8443
docker compose -f docker-compose.yml -f deploy/docker-compose.https.yml up --build -d

export DOMINIO=inventario.midominio.com        # nube: HTTPS real con Caddy + Let's Encrypt
docker compose -f docker-compose.yml -f deploy/docker-compose.nube.yml up --build -d
```

`pruebas-integracion/` ataca el stack real por el gateway (39 pruebas: login, roles, productos, movimientos,
ventas —incluidas simultáneas—, dashboard, sincronización idempotente y rendimiento).

## Reglas de la sincronización

- Cada movimiento local lleva un identificador único (`dispositivo-id`); reenviarlo no lo duplica.
- El servidor aplica el stock y es la fuente de verdad: tras sincronizar, la app adopta el stock del servidor.
- Un movimiento que el servidor rechaza (stock insuficiente, sin permiso) se marca como "ignorado" y la app avisa cuántos fueron.
- Editar un producto en la app genera un movimiento AJUSTE; eliminarlo genera BAJA.
- Limitaciones conocidas: los productos eliminados en la web no se eliminan en el teléfono, y el
  historial de la app no descarga los movimientos hechos desde la web.
