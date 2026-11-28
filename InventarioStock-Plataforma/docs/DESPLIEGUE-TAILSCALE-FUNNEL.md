# Despliegue público con Tailscale Funnel

Esta guía publica InventarioStock desde tu propio equipo en una dirección **HTTPS gratuita** de Tailscale,
por ejemplo `https://inventariostock.nombre-red.ts.net`, para la demostración universitaria.

- Nadie que visite la página o use la app Android necesita instalar Tailscale.
- Tailscale pone el certificado TLS y lo renueva solo; tú no manejas certificados.
- La dirección **la asigna Tailscale a tu equipo**: no está escrita en ningún archivo del proyecto.
  Los scripts la leen de tu instalación (`tailscale status --json`).

```
Teléfono / navegador (cualquier red)
        │  HTTPS (certificado de Tailscale)
        ▼
  Tailscale Funnel  ──►  127.0.0.1:8080  (solo tu equipo)
                              │
                         nginx (gateway)  ← ÚNICO punto de entrada
          ┌───────────────┬──┴────────────┬─────────────────┐
          ▼               ▼               ▼                 ▼
   /  cliente web   /api/auth/*     /api/*  y  /ws/*    (red interna de Docker)
                    auth-service    inventario-service
                          └──── PostgreSQL ────┘    ← sin puertos publicados
```

| Ruta pública | Destino | Para qué |
|---|---|---|
| `/` | nginx (archivos estáticos) | Cliente web |
| `/api/auth/*` | auth-service `:8081` | Login, refresh, logout, sesiones, usuarios |
| `/api/productos`, `/api/ventas`, `/api/movimientos`, `/api/sync/*`, `/api/reportes/*` | inventario-service `:8082` | API REST |
| `/api/ws/ticket` | inventario-service | Ticket de un solo uso para abrir el WebSocket |
| `/ws/eventos` | inventario-service | WebSocket de tiempo real |
| `/auth/*` | auth-service | Compatibilidad con clientes anteriores (igual que `/api/auth/*`) |
| `/internal/*` | **404** | Comunicación entre servicios; nunca expuesta |

---

## 1. Instalar Tailscale en Windows

1. Instala **Docker Desktop** si no lo tienes (ya lo usas para este proyecto).
2. Instala Tailscale. Cualquiera de las dos formas:
   ```powershell
   winget install --id Tailscale.Tailscale -e
   ```
   o descarga el instalador de <https://tailscale.com/download/windows>.
3. Abre **Tailscale** (icono en la bandeja del sistema) → **Log in** y entra con una cuenta (Google, Microsoft, GitHub…).
   El plan **Personal es gratuito**.
4. Comprueba que quedó conectado:
   ```powershell
   tailscale status
   ```
   Si PowerShell no reconoce `tailscale`, cierra y abre la terminal (o usa `& "$env:ProgramFiles\Tailscale\tailscale.exe" status`).

> **Opcional pero recomendado — nombre bonito.** La URL usa el nombre de tu equipo en Tailscale. Para obtener
> `https://inventariostock.<tu-red>.ts.net`, renombra el equipo en <https://login.tailscale.com/admin/machines>
> (menú `⋯` de tu PC → *Edit machine name*) **antes** de ejecutar el script. Si no lo haces, se usa el nombre de Windows.

## 2. Habilitar HTTPS y Funnel (una sola vez)

En la consola de administración de Tailscale:

1. **DNS** → <https://login.tailscale.com/admin/dns>
   - Activa **MagicDNS** (suele venir activo).
   - En *HTTPS Certificates* pulsa **Enable HTTPS** y acepta.
2. **Funnel**: en **Access controls** (<https://login.tailscale.com/admin/acls>) el archivo de políticas debe permitir el
   atributo `funnel`. En redes nuevas ya viene así:
   ```json
   "nodeAttrs": [
     { "target": ["autogroup:member"], "attr": ["funnel"] }
   ]
   ```
   Si no lo tienes, no lo busques a mano: al ejecutar el script por primera vez, Tailscale imprime un enlace
   (`Funnel is not enabled on your tailnet. To enable, visit: https://login.tailscale.com/f/funnel?node=...`).
   Ábrelo, aprueba y vuelve a ejecutar el script.

Funnel solo publica los puertos 443, 8443 y 10000; el script usa el 443 (la URL no lleva puerto).

## 3. Iniciar todo el sistema

Desde la carpeta del proyecto (`InventarioStock-Plataforma`), en PowerShell:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\iniciar-funnel.ps1
```

El script, en orden:

1. Comprueba Docker y Tailscale; **no instala nada** y te dice qué falta.
2. Lee **tu dominio real** (`Self.DNSName`) y lo guarda como `PUBLIC_URL` en `.env`.
3. La primera vez crea `.env` (está en `.gitignore`, no se sube al repositorio) con `DB_PASSWORD`, `JWT_SECRET`,
   `INTERNAL_KEY` aleatorios y contraseñas aleatorias para `admin` y `vendedor`. **Te las muestra una vez**; también quedan en `.env`.
4. Levanta los contenedores con `docker-compose.yml` + `docker-compose.funnel.yml` (proyecto `inventariostock-funnel`,
   con su propia base de datos, independiente de la que usas para desarrollar).
5. Espera a que el sistema responda y ejecuta `tailscale funnel --bg 8080`.
6. Imprime la dirección pública y el comando para compilar la app Android.

> ### ➜ Aquí es cuando debes darme el dominio
> Al terminar verás `Direccion publica : https://...ts.net`. **Ese es tu dominio real.** Cópialo: lo necesitas para
> compilar la app Android (sección 6) y para las pruebas desde otra red (secciones 7 y 8). Si quieres que yo
> revise algo con tu dominio, pásamelo en ese momento; yo no lo invento ni lo supongo.

Comandos equivalentes a mano (por si prefieres no usar el script):

```powershell
docker compose -p inventariostock-funnel -f docker-compose.yml -f docker-compose.funnel.yml up --build -d
tailscale funnel --bg 8080
tailscale funnel status
```

Para probar todo **sin publicar** todavía: `scripts\iniciar-funnel.ps1 -SoloLocal` (queda solo en `http://127.0.0.1:8080`).

### Operación diaria

| Acción | Comando |
|---|---|
| Ver estado (contenedores, Funnel, respuesta local) | `scripts\estado-funnel.ps1` |
| Dejar de publicar y apagar | `scripts\detener-funnel.ps1` |
| Apagar y borrar la base de la demostración | `scripts\detener-funnel.ps1 -BorrarDatos` |
| Ver registros | `docker compose -p inventariostock-funnel logs -f --tail 100` |
| Volver a publicar | `scripts\iniciar-funnel.ps1` (conserva `.env` y datos) |

## 4. Que siga activo en segundo plano

| Pieza | Cómo se mantiene |
|---|---|
| **Tailscale** | Es un servicio de Windows: arranca con el equipo, sin abrir sesión. |
| **Funnel** | `tailscale funnel --bg` guarda la configuración en Tailscale: sobrevive a cierres de terminal y reinicios. No hay que repetirlo. |
| **Contenedores** | Tienen `restart: unless-stopped`: Docker los levanta solos. |
| **Docker Desktop** | Actívalo: *Settings → General → Start Docker Desktop when you sign in*. Tras un reinicio, inicia sesión en Windows. |
| **El equipo** | Debe estar **encendido y sin suspenderse**: *Configuración → Sistema → Energía → Suspender: Nunca* (con corriente). |

Tras reiniciar el PC, comprueba con `scripts\estado-funnel.ps1` (los contenedores tardan 1–2 minutos en estar listos).
Si algo no volvió, `scripts\iniciar-funnel.ps1` lo deja todo como estaba.

## 5. Cliente web

No hay nada que configurar: el sitio usa **rutas relativas** (`/api/...`, `/ws/eventos`), así que funciona en
cualquier dirección desde la que se cargue (`http://localhost:8080` en desarrollo, tu dominio de Funnel en producción)
y el WebSocket usa `wss://` automáticamente cuando la página es HTTPS.

Sesión web: el *access token* (15 min) vive solo en `sessionStorage` de la pestaña; el *refresh token* va en una cookie
`HttpOnly; Secure; SameSite=Strict; Path=/api/auth` que JavaScript no puede leer. Se renueva solo, y si cierras y
abres el navegador la sesión se recupera con la cookie. El indicador **●** de la barra superior es verde cuando el tiempo
real está conectado.

## 6. App Android

Las direcciones ya no están en el código; dependen del tipo de compilación (`app/build.gradle.kts`):

| Compilación | Dirección por defecto | HTTP sin cifrar |
|---|---|---|
| **debug** | `http://10.0.2.2:8080/` (solo emulador de Android Studio) | permitido (solo desarrollo) |
| **release** | la que pases con `-PINVENTARIO_BASE_URL=https://...` (vacía si no pasas ninguna) | **bloqueado** |

**Opción A — la más simple para la demo (sin compilar nada especial):** instala cualquier APK, en la pantalla de acceso pulsa
**Configurar servidor**, escribe `https://TU-DOMINIO.ts.net` y entra. La app recuerda la dirección.

**Opción B — APK con tu dominio incorporado:**

```powershell
cd ..\Inventario-Android\Inventario        # carpeta del proyecto Android
.\gradlew assembleRelease "-PINVENTARIO_BASE_URL=https://TU-DOMINIO.ts.net/"
```

El resultado `app\build\outputs\apk\release\app-release-unsigned.apk` está **sin firmar**; para instalarlo en un teléfono
fírmalo desde Android Studio (*Build → Generate Signed App Bundle / APK*). Para no repetir el parámetro, guarda
`INVENTARIO_BASE_URL=https://TU-DOMINIO.ts.net/` en `%USERPROFILE%\.gradle\gradle.properties`.

Qué hace la app ahora:

- **Sesión persistente y segura:** access token + refresh token guardados **cifrados** (EncryptedSharedPreferences con clave del
  Android Keystore). Renovación automática (también antes de vencer). Sin conexión sigue funcionando con Room; solo se
  cierra la sesión si el **servidor** la revoca.
- **Cerrar sesión** revoca la sesión en el servidor.
- **Tiempo real:** WebSocket a `wss://TU-DOMINIO/ws/eventos` mientras haya una pantalla visible; reconexión automática y
  sincronización al volver la conexión. El sondeo cada 8 s se mantiene como respaldo.

## 7. Pruebas de acceso desde otra red

Objetivo: comprobar que el sistema es accesible desde Internet **sin** Tailscale en el visitante.

1. **Teléfono con datos móviles** (apaga el Wi-Fi) y **sin la app de Tailscale instalada o activa**.
2. Abre `https://TU-DOMINIO.ts.net` → debe cargar el login, con candado válido (certificado de Tailscale; la primera vez
   puede tardar hasta un minuto en emitirse).
3. Inicia sesión como `admin` (contraseña en `.env`) y navega por Dashboard, Productos, Ventas, Historial.
4. Comprueba el indicador **●** verde (WebSocket conectado a través de Funnel).
5. Desde **otra computadora** con Node 22+ (otra casa, universidad, hotspot del teléfono): copia la carpeta
   `pruebas-integracion` y ejecuta
   ```powershell
   $env:BASE_URL="https://TU-DOMINIO.ts.net"; $env:ADMIN_PASSWORD="..."; $env:VENDEDOR_PASSWORD="..."
   node --test --test-reporter=spec --test-concurrency=1
   ```
   (o `scripts\probar-publico.ps1` si tienes todo el proyecto). Son 55 pruebas: login, roles, productos, ventas, sincronización,
   sesiones, revocación, WebSocket y exposición de puertos.
6. Comprobaciones de exposición:
   ```powershell
   curl.exe -I https://TU-DOMINIO.ts.net/                         # 200, con Strict-Transport-Security
   curl.exe -s -o NUL -w "%{http_code}" https://TU-DOMINIO.ts.net/internal/sesiones/x/activa   # 404
   curl.exe -s -o NUL -w "%{http_code}" https://TU-DOMINIO.ts.net/api/productos                # 401 sin token
   Test-NetConnection TU-DOMINIO.ts.net -Port 5432                # debe fallar (PostgreSQL no se publica)
   Test-NetConnection TU-DOMINIO.ts.net -Port 8082                # debe fallar
   ```

## 8. Pruebas de sincronización Android ↔ web

Prepara: la web abierta como **admin** en un navegador (con la vista *Productos* visible) y la app Android con sesión
de **vendedor** o **admin**, ambas con `https://TU-DOMINIO.ts.net`. Los dos indicadores de tiempo real activos.

| # | Acción | Resultado esperado (sin recargar nada) |
|---|---|---|
| 1 | Android: registrar una **venta** | La web (Productos/Dashboard/Historial) refleja stock y venta en ~1 s |
| 2 | Web: **crear un producto** | Aparece en la pantalla de inventario de Android en ~1 s |
| 3 | Web: **entrada** de inventario | El stock sube en Android |
| 4 | Android (admin): **salida/ajuste** | La web lo muestra en Productos e Historial |
| 5 | Web: editar o eliminar un producto | Android lo refleja al recibir el aviso |
| 6 | Android en **modo avión**: registrar 2 ventas; desactivar modo avión | Al reconectar, las ventas se envían (sincronización) y la web las muestra; ninguna se duplica |
| 7 | Cortar y devolver el internet de la web (desconectar Wi-Fi 20 s) | El indicador pasa a naranja y vuelve a verde; la tabla se pone al día sola |
| 8 | Dos ventas simultáneas del mismo producto con stock 1 | Una se acepta y la otra recibe 409 (stock insuficiente); stock final = 0 |
| 9 | Web: **Salir** | La sesión se revoca en el servidor; el access token anterior deja de funcionar al instante |
| 10 | Revocar la sesión de Android desde la API (abajo) | El socket de Android se cierra en segundos y la app vuelve al login |

Revocar sesiones (ejemplo con PowerShell; usa tu dominio y la contraseña de admin):

```powershell
$u = "https://TU-DOMINIO.ts.net"
$r = Invoke-RestMethod "$u/api/auth/login" -Method Post -ContentType "application/json" -Body (@{usuario="admin";password="..."} | ConvertTo-Json)
$h = @{ Authorization = "Bearer $($r.token)" }
Invoke-RestMethod "$u/api/auth/sesiones?todas=true" -Headers $h | Format-Table dispositivo, usuario, ultimoUso, id
Invoke-RestMethod "$u/api/auth/sesiones/<ID-de-la-sesion>" -Method Delete -Headers $h      # cierra esa sesión y su WebSocket
Invoke-RestMethod "$u/api/auth/usuarios/<ID-de-usuario>/sesiones" -Method Delete -Headers $h  # cierra todas las de un usuario
```

## 9. Seguridad: qué está aplicado

- **Un solo punto de entrada:** nginx. PostgreSQL, auth-service (8081) e inventario-service (8082) no publican puertos; el
  gateway escucha solo en `127.0.0.1:8080` y Funnel es lo único que lo alcanza desde fuera. `/internal/*` devuelve 404.
- **HTTPS siempre** en producción (TLS de Tailscale; HSTS emitido por nginx cuando la petición llegó por HTTPS). La app
  Android de release rechaza `http://`.
- **Secretos fuera del repositorio:** `.env` (ignorado por git) y, en modo Funnel, Compose se niega a arrancar si falta alguno
  (`docker-compose.funnel.yml`). Los valores de `docker-compose.yml` son solo para desarrollo local.
- **Autenticación y autorización en el backend:** cada petición `/api/**` valida firma, vigencia **y que la sesión no esté
  revocada**; el rol se aplica en el servidor (el vendedor recibe 403 en acciones de administrador).
- **Sesiones:** access token de 15 min + refresh token rotativo (guardado en el servidor solo como hash SHA‑256), detección de
  reutilización de un token ya rotado (revoca la sesión), revocación individual/por usuario, cierre de sesión.
- **WebSocket autenticado:** ticket de un solo uso de 30 s (web) o `Authorization: Bearer` (Android); comprobación de `Origin`;
  el canal solo envía avisos, **sin datos de negocio**; al revocar una sesión el servidor cierra sus sockets con código 4401
  (aviso inmediato entre servicios + revisión de respaldo cada 15 s).
- **CORS cerrado:** solo `PUBLIC_URL` y `localhost`. **CSRF:** cookie `SameSite=Strict` + cabecera obligatoria `X-Client: web`.
- **Fuerza bruta:** 5 intentos fallidos por usuario → bloqueo de 1 min (crece hasta 15 min).
- Cabeceras: `Content-Security-Policy`, `X-Frame-Options: DENY`, `X-Content-Type-Options`, `Referrer-Policy`.

Límites que debes conocer (es una demostración, no un servicio de producción):

- Funnel hace la dirección **pública**: cualquiera con el enlace llega al login. Usa contraseñas fuertes (las generadas ya lo son)
  y detén Funnel (`scripts\detener-funnel.ps1`) cuando termine la demostración.
- Tailscale impone límites de ancho de banda al Funnel; basta para una demo, no para carga real.
- El sistema vive en tu PC: si se apaga, suspende o pierde internet, la dirección deja de responder.
- Los eventos en tiempo real se reparten dentro de una instancia de `inventario-service` (suficiente aquí; para varias
  réplicas haría falta un bus de mensajes).

## 10. Solución de problemas

| Síntoma | Causa y solución |
|---|---|
| `tailscale` no se reconoce | Cierra y abre PowerShell, o usa la ruta `C:\Program Files\Tailscale\tailscale.exe`. |
| *Funnel is not enabled on your tailnet* | Abre el enlace que imprime el comando y aprueba Funnel (sección 2). |
| El navegador dice error de certificado justo después de activar | Tailscale emite el certificado en la primera petición; espera ~1 min y recarga. |
| `502 Bad Gateway` | Los servicios aún arrancan (1–2 min) o alguno cayó: `docker compose -p inventariostock-funnel logs --tail 50`. |
| El script dice que el puerto 8080 está en uso | Otro stack (el de desarrollo) lo ocupa: `docker compose down` en su carpeta y reintenta. |
| `Falta ... en .env` | Ejecuta `scripts\iniciar-funnel.ps1` (genera lo que falte) o completa `.env` a mano. |
| Login correcto pero la web te saca a los 15 min | La cookie de refresco no llegó: comprueba que entras por **https://** (la cookie es `Secure`). |
| Indicador ● naranja | El WebSocket no conecta: la web sigue actualizando cada pocos segundos; revisa `docker compose ... logs gateway`. |
| Cambié `DB_PASSWORD` y falla la base | PostgreSQL fija la contraseña al crear el volumen: `scripts\detener-funnel.ps1 -BorrarDatos` y reinicia. |
| Android: «No se pudo conectar» | Revisa que escribiste `https://` y el dominio completo; abre esa URL en el navegador del teléfono. |

## 11. Archivos de esta entrega

**Infraestructura:** `docker-compose.yml` (modo local), `docker-compose.funnel.yml` (nuevo), `.env.example`,
`gateway/nginx.conf`, `gateway/nginx-https.conf`, `gateway/Dockerfile`, `gateway/conf/00-mapas.conf` (nuevo),
`gateway/conf/snippets/rutas.conf` y `seguridad.conf` (nuevos), `deploy/docker-compose.nube.yml`, `deploy/docker-compose.https.yml`,
`db/schema/01_auth_schema.sql` (tabla `sesiones`), `scripts/iniciar-funnel.ps1`, `detener-funnel.ps1`, `estado-funnel.ps1`,
`probar-publico.ps1` (nuevos).

**auth-service:** `AuthController`, `AuthService`, `JwtService`, `Dtos`, `AuthApplication`, `application.yml` (modificados);
`SesionUsuario`, `SesionRepository`, `SesionService`, `LimitadorIntentos`, `RevocacionNotifier`, `HttpRevocacionNotifier`,
`InternalController`, `CorsConfig` (nuevos).

**inventario-service:** `JwtAuthFilter`, `application.yml`, `pom.xml` (modificados); `security/TokenVerificador`,
`SesionValidador`, `AuthSesionValidador`, `config/CorsConfig`, `realtime/*` (WebSocket, tickets, avisos de cambio, rutas internas) (nuevos).

**Web:** `gateway/web/app.js`, `index.html`, `styles.css`.

**Android:** `app/build.gradle.kts`, `AndroidManifest.xml`, `src/debug/AndroidManifest.xml` (nuevo), `ApiConfig`, `ApiService`,
`ApiModels`, `TokenStore`, `AuthInterceptor`, `BaseUrlInterceptor`, `AppModule`, `InventarioApp`, `MainActivity`, `MenuActivity`,
`ActualizacionAutomatica`, `ComposeScreens`; nuevos: `SesionRefresher`, `TokenAuthenticator`, `TiempoReal`, `ServidorTest`.

**Pruebas:** `pruebas-integracion/sesiones-tiempo-real.test.js`, `pruebas-front/renovacion.test.js`, `tiempo-real.test.js`,
`ayudas.js`, `sesion.test.js`, `vistas.test.js`, y tests de ambos servicios.
