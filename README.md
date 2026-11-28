# InventarioStock
### Sistema de Inventario y Ventas con QR

## Descripción

InventarioStock es un sistema de gestión de inventario y ventas diseñado para pequeños negocios. Permite administrar productos, controlar existencias, registrar movimientos y ventas, e identificar productos mediante códigos QR.

Cuenta con dos plataformas: un cliente web y una aplicación móvil Android, ambas conectadas a servicios centralizados que mantienen la información sincronizada.

## Funcionalidades principales

- **Gestión de productos:** registro, consulta, edición y eliminación de productos.
- **Control de inventario:** registro de entradas, salidas, ajustes y bajas de existencias.
- **Ventas:** registro de ventas con validación de stock disponible.
- **Códigos QR:** generación y visualización de códigos QR para identificar productos, además de escaneo desde Android.
- **Dashboard:** visualización de indicadores del negocio.
- **Historial:** consulta de movimientos de inventario y ventas.
- **Autenticación:** inicio y cierre de sesión con control de acceso por roles.
- **Sincronización:** actualización de información entre plataformas en tiempo real.
- **Modo sin conexión:** la aplicación Android permite conservar información y registrar operaciones pendientes para sincronizarlas posteriormente.

## Tecnologías utilizadas

| Componente | Tecnologías |
|---|---|
| Backend | Java 21, Spring Boot 3.3.5 |
| Frontend web | HTML, CSS, JavaScript |
| Aplicación móvil | Kotlin, Jetpack Compose |
| Base de datos | PostgreSQL 16 |
| Base de datos local Android | Room |
| Comunicación | API REST, WebSocket |
| Infraestructura | Docker, Docker Compose, Nginx |
| Seguridad | Spring Security, JWT, BCrypt |
| Herramientas adicionales | Retrofit, Hilt, ZXing |

## Arquitectura

El sistema utiliza una arquitectura basada en microservicios, organizada en capas y compuesta por:

- **auth-service:** administra la autenticación y las sesiones de usuario.
- **inventario-service:** gestiona productos, inventario, ventas, movimientos y reportes.
- **API Gateway (Nginx):** centraliza el acceso a los servicios y al cliente web.
- **Cliente web:** interfaz para administrar y consultar el sistema desde un navegador.
- **Aplicación Android:** permite gestionar el inventario y las ventas desde dispositivos móviles.

Los servicios utilizan bases de datos independientes en PostgreSQL, mientras que Android conserva una copia local mediante Room.

## Instalación y ejecución

### Requisitos

- Docker Desktop.
- Git.
- Java 21 (si se ejecutan los servicios fuera de Docker).
- Android Studio (para ejecutar la aplicación móvil).
- Un navegador web actualizado.

### Ejecutar la plataforma web y los servicios

1. Clonar el repositorio:

   ```bash
   git clone URL_DEL_REPOSITORIO
   ```

2. Acceder a la carpeta de la plataforma:

   ```bash
   cd InventarioStock-Plataforma
   ```

3. Configurar las variables de entorno utilizando el archivo `.env.example`, si está disponible.

4. Iniciar los servicios:

   ```bash
   docker compose up --build -d
   ```

5. Verificar los contenedores:

   ```bash
   docker compose ps
   ```

El sistema estará disponible localmente en:

```text
http://localhost:8080
```

### Ejecutar la aplicación Android

1. Abrir la carpeta del proyecto Android desde Android Studio.
2. Esperar a que finalice la sincronización de Gradle.
3. Ejecutar la configuración `app` en un emulador o dispositivo físico.
4. Configurar la dirección del servidor según el entorno de ejecución.

## Equipo de desarrollo

| Integrante | Rol |
|---|---|
| Pérez Landín Mauricio | Líder de proyecto / Analista |
| Almaguer Gomez Juan Pablo | Arquitecto / Desarrollador backend |
| Escobedo Ojeda Luis David | Desarrollador móvil |
| Villalpando Casillas Luz Andrea | Desarrolladora web |
| Quintero Frausto Valeria Melissa Leilani | DevOps / QA |

## Institución

**Tecnológico Nacional de México**  
Instituto Tecnológico de León

**Carrera:** Ingeniería en Sistemas Computacionales  
**Materia:** Proyectos Integradores de Aplicaciones Empresariales  
**Docente:** José Luis Fernando Suarez y Gómez

---

*Proyecto académico desarrollado como parte de la materia Proyectos Integradores de Aplicaciones Empresariales.*
