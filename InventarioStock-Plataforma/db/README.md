# Base de datos de InventarioStock

PostgreSQL 16, **una base por servicio** (cada microservicio es dueño de sus datos):

| Base | Servicio | Tablas |
|---|---|---|
| `auth_db` | auth-service | `usuarios` |
| `inventario_db` | inventario-service | `productos`, `movimientos` |

## Estructura

```
db/
├── schema/   (se ejecuta solo al crear el contenedor, en orden alfabético)
│   ├── 00_crear_bases.sql
│   ├── 01_auth_schema.sql
│   └── 02_inventario_schema.sql
├── seed/     (datos de prueba, opcionales)
│   ├── 01_datos_prueba_auth.sql
│   └── 02_datos_prueba_inventario.sql
└── pruebas/  (pruebas de la base de datos)
    ├── 01_estructura.sql       tablas, llaves, índices
    ├── 02_restricciones.sql    intenta violar cada regla; la base debe rechazarlo
    ├── 03_consistencia_stock.sql  stock guardado = stock que resulta del historial
    └── 04_rendimiento.sql      RNF-06 con 1,000 productos y 50,000 movimientos
```

## Uso con Docker Compose

```bash
docker compose down -v          # solo si ya tenías datos y quieres recrear el esquema
docker compose up --build       # crea las bases y las tablas la primera vez

# Datos de prueba (opcional). Reinicia productos y movimientos.
for f in db/seed/*.sql; do docker compose exec -T postgres psql -U inventario -d postgres -v ON_ERROR_STOP=1 -f - < "$f"; done

# Pruebas de la base de datos
for f in db/pruebas/0[1-4]_*.sql; do docker compose exec -T postgres psql -U inventario -d postgres -f - < "$f"; done
```

Usuarios de prueba: `admin / admin1234` y `vendedor / vendedor1234`.

## Decisiones de diseño

- **Movimiento.producto_id es opcional.** Si se elimina un producto, el historial se conserva (RN-03):
  el movimiento guarda además `producto_nombre` y `codigo_qr` copiados al momento del registro.
  Esto resuelve la observación 6.4 del documento de diseño.
- **Movimiento.usuario es texto, no llave foránea.** `usuarios` está en `auth_db` y PostgreSQL no permite
  llaves foráneas entre bases. Así cada servicio sigue siendo independiente. (El diagrama entidad-relación del
  primer documento mostraba `usuario_id`; esta es la variante implementada.)
- **`ref_cliente` único** hace idempotente la sincronización de la app móvil: reenviar un movimiento no lo duplica.
- **Reglas que protege la base aunque falle la aplicación:** stock ≥ 0 (RN-01), QR único (RN-02),
  tipos de movimiento válidos, cantidad > 0 en entradas/salidas/ventas, roles válidos.
- Los tipos `AJUSTE` y `BAJA` se añadieron a `ALTA/ENTRADA/SALIDA/VENTA` para registrar la edición manual de stock
  y la eliminación de productos.
