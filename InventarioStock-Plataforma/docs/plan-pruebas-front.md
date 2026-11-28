# Plan de pruebas del front (manual) — responsividad, sesiones y navegación

Complementa las pruebas automatizadas de `pruebas-front/` (web) con lo que requiere un navegador o
dispositivo real, y cubre el cliente Android. Marca cada caso: ✅ pasó · ❌ falló · ➖ no aplica.

## A. Web: responsividad (RNF-03) — Chrome DevTools › Toggle device toolbar

| # | Ancho / dispositivo | Qué verificar | Esperado | Res. |
|---|---|---|---|---|
| W1 | 1366 px (laptop) | Barra lateral visible, sin botón ☰, tablas con encabezado | Layout de escritorio | |
| W2 | 768 px (tableta vertical) | Barra lateral visible (el corte es 760 px); sin scroll horizontal de la página | Tabla puede desplazarse dentro de su contenedor | |
| W3 | 759 px | Aparece ☰; barra lateral oculta; tablas pasan a tarjetas | Cambio exacto en el punto de quiebre | |
| W4 | 390 px (iPhone 12/13) | Login centrado; Productos como tarjetas con etiqueta a la izquierda y valor a la derecha | Sin texto cortado | |
| W5 | 360 px (Android común) | Botones Entrada/Salida/Editar/Eliminar se acomodan en varias líneas | Sin desbordes | |
| W6 | 320 px (mínimo) | Diálogo de QR (220 px) cabe sin recortarse | Visible completo | |
| W7 | Girar el teléfono (horizontal) | La vista se reacomoda sin perder sesión ni datos escritos | Correcto | |
| W8 | Zoom 200 % | Sigue siendo usable | Correcto | |
| W9 | Tocar un campo en iPhone real | La pantalla no hace zoom automático | Sin zoom (fuente 16 px) | |

## B. Web: sesiones (RF-01, RF-02, RNF-04)

| # | Pasos | Esperado | Res. |
|---|---|---|---|
| S1 | Entrar con `admin / admin1234` | Muestra Dashboard; encabezado "admin · administrador" | |
| S2 | Entrar con contraseña incorrecta | Mensaje "Usuario o contrasena incorrectos"; sigue en login | |
| S3 | Recargar (F5) con sesión abierta | Sigue dentro, sin pedir login | |
| S4 | DevTools › Application › Session Storage: revisar `sesion` | Contiene token, usuario, rol, expira; **no** la contraseña | |
| S5 | Abrir el enlace en una pestaña nueva | Pide login (la sesión es por pestaña) — *comportamiento actual, ver hallazgo H3* | |
| S6 | Borrar `sesion` en DevTools y pulsar Productos | Regresa al login | |
| S7 | Pulsar Salir y luego el botón Atrás del navegador | No se ve información; muestra login | |
| S8 | Entrar como `vendedor` | No aparecen Dashboard ni Historial | |
| S9 | Como vendedor escribir `/#dashboard` en la URL | Muestra Productos | |
| S10 | Con `docker compose stop auth-service`, intentar login | Mensaje de error (ver hallazgo H1) | |
| S11 | Esperar vencimiento del token (o poner `JWT_HORAS=0`) | Al siguiente clic regresa al login | |

## C. Web: navegación (RNF-01)

| # | Pasos | Esperado | Res. |
|---|---|---|---|
| N1 | Recorrer Dashboard → Productos → Ventas → Historial | La opción activa se resalta; carga cada vista | |
| N2 | Botón Atrás / Adelante del navegador | Cambia de vista correctamente | |
| N3 | Copiar la URL de `#ventas`, pegarla en otra pestaña con sesión | Abre Ventas | |
| N4 | En móvil: ☰ → elegir sección | El menú se cierra solo | |
| N5 | En móvil: ☰ abierto y tocar el contenido | (Hallazgo H2: hoy no se cierra) | |
| N6 | Contar toques: nuevo producto, entrada, venta, ver QR | ≤ 3 toques desde el menú | |

## D. Android (Kotlin / Compose) — dispositivo o emulador API 24+ (RNF-02)

| # | Pasos | Esperado | Res. |
|---|---|---|---|
| A1 | Abrir la app sin sesión | Pantalla de inicio de sesión | |
| A2 | Login correcto (gateway en `10.0.2.2:8080` en emulador) | Menú principal; token guardado (`TokenStore`) | |
| A3 | Login incorrecto | "Usuario o contraseña incorrectos" | |
| A4 | Cerrar la app desde recientes y reabrirla | Sigue con sesión (RF-02) mientras el token esté vigente | |
| A5 | Cerrar sesión | Vuelve al login; `token`, `usuario`, `rol` borrados | |
| A6 | Reabrir tras cerrar sesión | Pide login | |
| A7 | Modo avión, abrir Inventario | Muestra datos locales (RNF-05) | |
| A8 | Modo avión, pulsar Sincronizar | "Sin conexión. Mostrando datos locales." | |
| A9 | Vender sin conexión, volver a conectar y sincronizar | La venta llega al servidor una sola vez (sin duplicar) | |
| A10 | Entrar como vendedor | No debe poder dar de alta/editar/eliminar *(verificar: el servidor lo rechaza con 403 aunque la app lo permita)* | |
| A11 | Navegación: Menú → cada tarjeta → Atrás | Regresa a la pantalla anterior; Atrás desde Menú no vuelve al login | |
| A12 | Girar el dispositivo | No pierde el estado de la pantalla | |
| A13 | Pantalla pequeña (360×640) y tableta | Sin elementos cortados | |
| A14 | Escáner QR: permiso denegado | Mensaje claro, no se cierra la app | |
| A15 | Escanear QR existente / inexistente | Muestra producto / "Producto no encontrado" | |

## Hallazgos de las pruebas automatizadas (documentados como `todo`)

| ID | Hallazgo | Impacto | Propuesta |
|---|---|---|---|
| H1 | Sin red, el login muestra el texto crudo del navegador ("Failed to fetch") | Medio (usabilidad) | En `api()`, capturar el error de `fetch` y lanzar "No se pudo conectar con el servidor" |
| H2 | En móvil el menú lateral no se cierra al tocar fuera | Bajo | Agregar una capa oscura (overlay) que cierre el menú |
| H3 | Botones `.btn.small` miden ≈ 27 px de alto (recomendado ≥ 44 px) | Medio en móvil | En `@media(max-width:760px)`: `.btn.small{padding:.6rem .9rem}` |
| H4 | La sesión vive en `sessionStorage`: se pierde al cerrar la pestaña | Decisión de diseño; RF-02 pide "mantener la sesión abierta" | Aceptarlo (más seguro) o pasar a `localStorage` con vencimiento |
