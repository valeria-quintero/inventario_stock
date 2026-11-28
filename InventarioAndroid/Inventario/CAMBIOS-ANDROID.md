# InventarioStock – app Android (Primer avance corregido)

Proyecto Android Studio completo: base del **Inventario final** + integración con el backend del
**Primer avance** (`InventarioStock-Plataforma`) + correcciones para cumplir los requisitos.
Se abre directamente en Android Studio (Gradle sincroniza solo; `local.properties` lo crea el IDE).

## Cómo probarlo
1. En `InventarioStock-Plataforma`: `docker compose up --build` (gateway en el puerto 8080).
2. Emulador: no hay que configurar nada (`10.0.2.2:8080`). Teléfono físico: en la pantalla de acceso
   pulsa **Configurar servidor** y escribe `IP_DE_TU_PC:8080` (se recuerda; no hay que recompilar).
3. Usuarios: `admin / admin1234` (administrador) y `vendedor / vendedor1234`.
4. Pruebas unitarias: `./gradlew test` (reglas de dominio y repositorio, sin emulador).

## Qué se corrigió y con qué requisito se relaciona
| Tema | Antes (primer avance) | Ahora |
|---|---|---|
| Compilación al fusionar | Choque con `ProductoApi.kt` viejo y archivos sueltos | Proyecto único, ya fusionado |
| RF-17 Roles | La app dejaba al vendedor editar/eliminar/ajustar (el servidor lo rechazaba después) | El vendedor solo ve Inventario (consulta, QR, sincronizar), Ventas y Escanear QR; sin Dashboard ni Historial. El repositorio también lo exige |
| RNF-07 / RN-03 transacción | Stock y movimiento se guardaban por separado | Una sola transacción de Room por operación |
| Hilo principal (sección 10) | `allowMainThreadQueries()` | Todos los DAO son `suspend`; se eliminó esa opción |
| RN-02 QR único | Dos productos con el mismo nombre repetían el QR | Se rechaza el duplicado; nombre limitado a 90 caracteres (el servidor guarda 100 con el prefijo) |
| RF-09 / RN-01 | Salida con stock 0 no hacía nada y sin aviso | Mensaje "Stock insuficiente"; la validación vive en el dominio y usa el stock real de la base |
| RF-07 Entradas/Salidas | Solo ±1 por toque | Diálogo de cantidad (igual que la web); confirmación antes de eliminar |
| RF-02 / RNF-05 | Con el token vencido (8 h) la app pedía login y sin red no se podía entrar | La sesión se conserva hasta cerrar sesión; sin red se ven los datos locales. Sincronizar con token vencido avisa "Sesión expirada" |
| RF-15 Sincronización | Los productos eliminados en la web seguían en el teléfono | Se alinea con el servidor (agrega, actualiza y quita). Lo pendiente nunca se pisa |
| RF-11 / RN-07 | El historial/“más vendido” no incluía lo hecho en la web | El administrador baja el historial del servidor al sincronizar; los pendientes se marcan |
| CU-12 | Solo buscaba en la copia local | Local y, si no está, `GET /api/productos/qr/{codigo}` |
| Prueba A14 | Sin permiso de cámara se cerraba sin explicar | Mensaje claro |
| Prueba A12 | Girar la pantalla borraba formularios/diálogos | `rememberSaveable`; no se reabre la cámara al girar |
| Login | Dirección fija en código | Campo "Configurar servidor" + validación + botón deshabilitado mientras entra |
| Seguridad | `allowBackup=true` (respaldaba el token) | `allowBackup=false` |
| Textos | Sin acentos | Con acentos, igual que el documento de requisitos |

Reglas de sincronización relevantes: el vendedor solo envía **ventas**; sus demás movimientos (si los hubiera
de otro usuario del mismo teléfono) quedan pendientes hasta que un administrador sincronice.
Al actualizar desde la versión anterior, la migración de Room (v1→v2) recupera el QR de los movimientos
por nombre de producto.

## Archivos
Nuevos: `domain/ReglasInventario.kt`, `domain/Fechas.kt`, `data/Transacciones*.kt`, `data/DatosSesion.kt`,
`data/remote/BaseUrlInterceptor.kt`, `viewmodel/Qr*.kt`, `viewmodel/AgregarProductoUiState.kt`, `app/src/test/**`.
Reescritos: `ProductoRepository`, DAOs, `TokenStore`, `SessionManager`, `AppModule`, ViewModels,
`ComposeScreens` y las actividades. Eliminado: `data/remote/ProductoApi.kt` (ahora está en `ApiModels.kt`).

## Verificación realizada (y sus límites)
- Capa de dominio + repositorio + ViewModels: **compilados con Kotlin 1.9.24** y **30 pruebas unitarias ejecutadas, todas OK**
  (reglas RN-01/02/04/05, ventas, entradas/salidas, roles, transacción con reversa, sincronización, ERROR/IGNORADO,
  historial, QR local/remoto). Para ello se usaron stubs de Room/Retrofit.
- **No se pudo compilar** el APK completo ni correr emulador/Docker en este entorno: Compose, actividades, Hilt y
  Room (generación de código) están revisados a mano contra las mismas APIs que ya usaba el proyecto final.
  Si Android Studio marca un error, pásamelo y lo corrijo.

## Plan de pruebas manual (cubre A1–A15 de `docs/plan-pruebas-front.md`)
Extra a probar: A10 ahora debe pasar en la app (vendedor sin botones de administración); girar el teléfono
en Nuevo producto / Editar / Login conserva lo escrito; Inventario sin red → "Sin conexión. Mostrando datos locales.";
vender sin red y sincronizar → una sola vez en el servidor; borrar un producto en la web y sincronizar → desaparece en el teléfono.


## Sincronizacion automatica

- `ActualizacionAutomatica` (ui/) ejecuta una accion al abrir la pantalla y cada 8 s (15 s en Dashboard e Historial)
  solo mientras la pantalla esta visible (`repeatOnLifecycle(STARTED)`).
- `ProductoRepository.sincronizarEnSegundoPlano()`: usa el mismo flujo que el boton Sincronizar, pero sin mensajes de
  error de red. Un `Mutex` impide dos sincronizaciones simultaneas. Inventario y Ventas omiten la descarga del
  historial (es pesada); Dashboard e Historial la incluyen.
- Si el token vencio (401) la pantalla avisa una vez y pausa la sincronizacion automatica; el boton Sincronizar la reactiva.
- Dependencia nueva: `androidx.lifecycle:lifecycle-runtime-ktx:2.8.3`.
- Pruebas nuevas en `ProductoRepositoryTest` (sin conexion y omision del historial). Sin ejecutar: requieren `./gradlew test`.

---

## Despliegue público (Tailscale Funnel): sesión, tiempo real y direcciones

- **Direcciones fuera del código:** `ApiConfig.BASE_URL` sale de `BuildConfig.BASE_URL`. *debug* = `http://10.0.2.2:8080/` (solo emulador);
  *release* = `-PINVENTARIO_BASE_URL=https://tu-dominio.ts.net/` al compilar (si se omite, la app pide la dirección en
  "Configurar servidor"). La compilación *release* **no admite HTTP** (`usesCleartextTraffic=false`; solo el manifiesto de
  `src/debug` lo habilita) y `normalizarServidor` rechaza `http://` fuera de *debug*.
- **Sesión:** `TokenStore` guarda access token, refresh token, usuario y rol **cifrados** (EncryptedSharedPreferences / Keystore).
  `SesionRefresher` + `TokenAuthenticator` + `AuthInterceptor` renuevan el access token (antes de vencer y ante un 401) con
  una sola renovación a la vez. Sin conexión la sesión **no** se pierde; solo se cierra si el servidor la rechaza (`InventarioApp`
  muestra un aviso y vuelve al login). Cerrar sesión llama a `/api/auth/logout`.
- **Tiempo real:** `TiempoReal` (OkHttp WebSocket, `wss://servidor/ws/eventos`, `Authorization: Bearer`). `ActualizacionAutomatica`
  lo abre mientras hay una pantalla visible y vuelve a sincronizar con cada aviso o reconexión; el sondeo queda como respaldo
  (4 veces más espaciado cuando el socket está conectado).
- Rutas de autenticación: `api/auth/login` y `api/auth/logout`.
