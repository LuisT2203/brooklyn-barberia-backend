# Barbería — Backend (Tajadas 1–6 + bloque de cierre de demo)

API REST de **Brooklyn Barbería 2.0** construida con **Spring Boot 4.2.1**, Java 21, MySQL 8, Flyway y Spring Security basado en sesión (sin JWT).

> **WhatsApp Fases 1–3 (26/12/2026):** migración `V10` (`cliente.telefono_verificado_en`, `cliente.opt_out_mensajes_en`, `codigo_whatsapp`, `notificacion`, `evento_whatsapp`); verificación de teléfono por OTP de WhatsApp con bloqueo de confirmación de reservas públicas sin verificar; outbox de aviso de confirmación y recordatorios 24 h/2 h con despacho programado; y webhook público firmado de YCloud (`POST /api/publico/whatsapp/webhook`) para estados de entrega y opt-out (`BAJA`/`STOP`/`NO MÁS`). El módulo queda **apagado por defecto** (`WHATSAPP_ENABLED=false`); detalle completo en «WhatsApp (Fases 1–3)».
>
> **Modo TV ligero (24/12/2026):** migración `V9` (`pantalla.modo_ligero BOOLEAN NOT NULL DEFAULT FALSE`); `PUT /api/admin/pantalla` acepta `modoLigero` opcional (si se omite conserva el valor), `GET /api/admin/pantalla` y `GET /api/publico/tv/{token}` devuelven `modoLigero`, y la auditoría `pantalla.configurar` lo registra. La TV lo aplica en el siguiente sondeo.
>
> **Vinculación de TV por código (23/12/2026):** migración `V8` (`pantalla.vinculacion_*`); la TV sin enlace pide un código de 6 dígitos + token de solicitud, el dueño aprueba con el código desde `/admin/pantallas` (o el QR que abre `?vincular=CODIGO`) y el token de la solicitud pasa a ser el token del enlace; el código vence a los 10 minutos, se guarda solo SHA-256, una solicitud nueva invalida la anterior y rotar el enlace limpia la vinculación. Detalle en “Bloque de cierre de demo → B. Migración V7, V8 y pantalla TV”.
>
> **Bloque de cierre de demo (20/12/2026):** migración `V7` (`pantalla` + `negocio.url_resena`); el barbero puede confirmar sus propias citas `PENDIENTE`; pantalla TV simple por token opaco (solo hash SHA-256 en base, polling público cada 10 s, YouTube normalizado; sin pairing en ese bloque —V8 lo agrega después—, sin SSE/heartbeat); link de reseña configurable (solo dueño, lectura para el barbero) para mostrar QR al finalizar. Detalle completo en la sección “Bloque de cierre de demo”.
>
> **Tajada 6 (20/12/2026):** migración `V6` (`tarjeta_fidelidad`, `evento_sello`, `cliente.tarjeta_token`, `cliente.tarjeta_codigo`); backfill idempotente de configuración, tarjetas y `SELLO_CITA` históricos; sello automático al finalizar cita con actor (dueño o barbero); registro de visitas sin cita por dueño y barbero con idempotencia; ajustes manuales y canje con bloqueo `FOR UPDATE`; canje concurrente seguro; tarjeta pública por token y “Quiero mi tarjeta” con mensaje genérico para teléfonos existentes/bloqueados; búsqueda staff por token/código con DTO acotado para barbero; configuración y listas de fidelidad del dueño; auditoría con actor en cada evento de sello.
>
> **Tajada 5 (20/12/2026):** migración `V5` (`cita.gestion_token`, `cita.retencion_hasta`, `cliente.acepta_datos_en`); disponibilidad pública con reglas reales; alta de reserva pública `PENDIENTE`/`PUBLICA` con retención y token; gestión sin login por token; job de expiración; límites en memoria; catálogo ampliado.
>
> **Tajadas anteriores:** Tajada 4 (clientes, citas y agenda real; migración `V4`), Tajada 3 (horarios, bloqueos, reglas de agenda y `CalculadoraDisponibilidad`), Tajada 2 (servicios, barberos, acceso `BARBERO` y catálogo público), Tajada 1 (negocio + login/sesión/CSRF).

> **Nota de versión:** Spring Initializr identifica la versión estable como `4.2.1.RELEASE`, pero el artefacto publicado en Maven Central es `4.2.1` (sin sufijo). El `pom.xml` usa `4.2.1`, que es la que resuelve el wrapper.

## Requisitos

- **Java 21** (`JAVA_HOME` configurado).
- **MySQL 8** en `127.0.0.1:3306` con las bases `barberia` (desarrollo) y `barberia_test` (pruebas) y el usuario `barberia` con permisos sobre ambas (credenciales locales por variables de entorno o valores de desarrollo en `application-dev.properties`).
- No hace falta Maven instalado: el proyecto trae **Maven Wrapper** (`mvnw.cmd` en Windows, `./mvnw` en Linux/macOS).

## Configuración

| Perfil | Base de datos | Cookie de sesión | Seed demo | Uso |
|---|---|---|---|---|
| `dev` | `barberia` (`BARBERIA_DB_USER` / `BARBERIA_DB_PASSWORD`, con valores de desarrollo locales en `application-dev.properties`) | `JSESSIONID` HttpOnly, SameSite=Lax, `Secure=false` | **Activo** | Desarrollo local |
| `test` | `barberia_test` (mismas credenciales por defecto) | `Secure=false` | Desactivado | `mvnw test` |
| `prod` | Obligatorias: `BARBERIA_DB_URL`, `BARBERIA_DB_USER`, `BARBERIA_DB_PASSWORD` | `Secure=true` | Desactivado | Producción |

- Usa siempre variables con prefijo `BARBERIA_DB_*`. **No** uses la variable global `DB_PASSWORD` del sistema.
- `mvnw spring-boot:run` levanta el perfil `dev` por defecto (configurado en el plugin de Spring Boot del `pom.xml`).
- `mvnw test` usa `@ActiveProfiles("test")` y una verificación previa comprueba que el catálogo activo sea `barberia_test` antes de limpiar datos: los tests nunca tocan `barberia`.
- La sesión dura **8 horas** (`server.servlet.session.timeout=8h`).
- `spring.jpa.hibernate.ddl-auto=validate`, `open-in-view=false`, timestamps en UTC (`Instant` + `hibernate.jdbc.time_zone=UTC`), Flyway activo.
- `server.error.include-message=never`, sin stacktraces hacia el cliente. Los errores de la API usan siempre `{ "mensaje": "..." }` (y `errores` con detalle por campo en validaciones 400; `codigo` opcional en conflictos de negocio y 429; el 409 de cruce agrega `codigo` y `cruces`).
- **Configuración pública (`app.publico.*` en `application.properties`):** `expiracion-intervalo-ms=60000`, `expiracion-inicial-ms=60000`, `limite-consulta-ip=120`, `limite-escritura-ip=20`, `limite-telefono=8`.
- Al arrancar con perfil `dev`, Flyway aplica `V5` sobre la base existente (`V1`–`V4` + seed) sin perder datos: agrega `cita.gestion_token` (CHAR(43) `ascii_bin` NULL + UNIQUE), `cita.retencion_hasta` e índice (`estado`, `retencion_hasta`), y `cliente.acepta_datos_en`; las citas y clientes existentes quedan con esos campos en `NULL`. El seed demo no cambia (7 clientes, 8 citas de hoy, sin tokens).

## Cómo correrlo

```powershell
cd C:\Users\GamingWorld\OneDrive - colegiosrl\Escritorio\IA\barberia\backend

# Desarrollo (perfil dev, puerto 8080, aplica Flyway y crea el seed demo si falta)
.\mvnw.cmd spring-boot:run

# Alternativa con jar
.\mvnw.cmd -q -DskipTests package
java -jar target\barberia-backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev

# Pruebas (contra barberia_test)
.\mvnw.cmd test

# Empaquetar sin pruebas
.\mvnw.cmd -q -DskipTests package
```

Producción (ejemplo, variables obligatorias):

```powershell
$env:BARBERIA_DB_URL = "jdbc:mysql://HOST:3306/barberia?useSSL=true&serverTimezone=America/Lima&characterEncoding=UTF-8"
$env:BARBERIA_DB_USER = "..."
$env:BARBERIA_DB_PASSWORD = "..."
java -jar target\barberia-backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=prod
```

Detrás de un proxy HTTPS, configura `server.forward-headers-strategy=framework` (o equivalente) para que la cookie se marque `Secure` y se reconozca el esquema original.

## Credenciales demo (solo perfil `dev`)

Las credenciales demo **no se publican en este README**. Las crea el seed local (`app.seed-demo=true`) y se comparten por el canal interno del equipo. Roles: `DUENO` (Administrador Brooklyn) y `BARBERO` (Leo, Dani, Santi).

- Negocio: `brooklyn` — Brooklyn Barbería 2.0 (Jr. Castilla 893, Magdalena del Mar, Lima). Zona horaria `America/Lima`.
- El seed es **idempotente**: crea solo lo que falta (negocio, admin, 6 servicios, 3 barberos, asignaciones, accesos de barberos, horario del negocio y horario de cada barbero, y clientes/citas demo) sin duplicar ni reescribir contraseñas existentes. No escribe credenciales en logs.
- Servicios demo (orden 1–6, activos): Corte clásico S/ 25 · 30 min; Corte + barba S/ 40 · 50 min; Corte fade S/ 30 · 40 min; Barba S/ 20 · 25 min; Corte niño S/ 20 · 30 min; Cejas S/ 10 · 15 min.
- Asignaciones demo: **Leo** → Corte clásico, Corte + barba, Corte fade, Barba, Cejas. **Dani** → Corte clásico, Corte fade, Corte niño. **Santi** → Corte + barba, Corte fade, Barba. (11 vínculos en `servicio_barbero`.)
- **Horario demo:** `horario_negocio` con 7 filas — lunes a sábado 10:00–21:00 y domingo 10:00–15:00. Cada barbero demo tiene copiadas esas mismas 7 filas en `horario_barbero` (21 filas en total). **No** se crean bloqueos demo.
- **Configuración de agenda demo (defaults):** agenda pública activa, retención 15, granularidad 30, antelación mínima 60, horizonte 30 días, ventana de cancelación 120, máx. citas activas por teléfono 1, umbral de no-shows 2, cooldown de reseña 60 días.
- **Clientes y citas demo (Tajada 4, solo si el negocio no tiene clientes ni citas):**
  - 7 clientes con teléfonos ficticios `+51900000001` … `+51900000007`: Juan P., Mario S., Diego M., Bruno C., Esteban R., Carlos V. y Sofía L.
  - 8 citas para la **fecha local de hoy** (si hoy no tuviera horario que cubra 10:00–14:00, busca el siguiente día en los próximos 7 días), en hora local de Lima y sin solapes por barbero:
    - Leo: 10:00 Corte clásico (Juan P.) `COMPLETADA`; 10:30 Corte + barba (Mario S.) `CONFIRMADA` con aviso "aún no llega" a las 10:25; 12:00 Corte fade (Diego M.) `CONFIRMADA` con origen `PUBLICA`.
    - Dani: 10:30 Corte clásico (Bruno C.) `COMPLETADA`; 11:30 Corte fade (Esteban R.) `EN_ATENCION`; 13:00 Corte niño (Carlos V.) `CONFIRMADA`.
    - Santi: 11:00 Corte + barba (Sofía L.) `CONFIRMADA`; 12:30 Barba (Juan P.) `CONFIRMADA`.
  - Las citas caben entre 10:00 y 13:30, por lo que funcionan incluso en domingo (cierre 15:00).
  - Para volver al seed demo limpio: detener el backend, borrar `auditoria`, `cita` y `cliente` de `barberia`, y arrancar de nuevo (el seed las vuelve a crear si ambas tablas están vacías).
- **Datos demo históricos para estadísticas (opcional, fuera de Flyway):** `backend/scripts/estadisticas-demo-2026-12.sql` agrega 8 clientes demo (`+51900000008`…`+51900000015`), 101 citas históricas entre el 03/11/2026 y el 22/12/2026 (completadas, canceladas, no-shows y expiradas, con precios snapshot reales), `SELLO_CITA` coherentes, 9 visitas sin cita y 2 canjes. Es idempotente (`INSERT IGNORE` con ids seguros: clientes 31–38, citas 101+), no toca las 8 citas del seed diario ni la pantalla/fidelidad y se aplica manualmente (no lo ejecuta Flyway). Se usó para mostrar `/admin/estadisticas` con datos ricos en la demo; para volver al seed limpio hay que borrar también `evento_sello` y `cliente` y rearrancar con el seed.
- Todas las contraseñas se guardan con **BCrypt (fuerza 12)**. El seed está controlado por `app.seed-demo` (desactivado en `prod` y `test` por defecto). En producción solo debe ejecutarse de forma puntual con `APP_SEED_DEMO=true` y volver a `false` después.

## Esquema (Flyway V1 + V2 + V3 + V4 + V5 + V6 + V7 + V8 + V9 + V10)

- **`V1__crear_negocio_y_usuario_admin.sql`**: crea `negocio` y `usuario_admin` (se conserva intacta como historial Flyway).
- **`V2__crear_servicios_barberos_y_usuario.sql`**: `barbero`, `servicio`, `servicio_barbero`; renombra `usuario_admin` → `usuario` y agrega `barbero_id` único (FK `RESTRICT`).
- **`V3__horarios_bloqueos_y_configuracion_agenda.sql`**: columnas de agenda en `negocio` (granularidad 15/30/60, etc.), `horario_negocio`, `horario_barbero` (barbero `CASCADE`) y `bloqueo` (barbero `CASCADE`, NULL = todo el negocio).
- **`V4__clientes_citas_y_auditoria.sql`**:
  - **`cliente`**: `id` BIGINT AI PK, `negocio_id` FK → `negocio` (`RESTRICT`), `telefono_e164` VARCHAR(20), `nombre` VARCHAR(120), `notas` TEXT NULL, `bloqueado_en` DATETIME(6) NULL, `no_show_total` SMALLINT NOT NULL DEFAULT 0, `ultimo_no_show_en` DATETIME(6) NULL, `creado_en`/`actualizado_en` DATETIME(6); `UNIQUE (negocio_id, telefono_e164)` (`uk_cliente_negocio_telefono`), `CHECK (no_show_total >= 0)`, índice por `negocio_id`.
  - **`cita`**: `id` BIGINT AI PK, `negocio_id`, `cliente_id`, `barbero_id`, `servicio_id` (todas FK `RESTRICT`), `inicio`/`fin` DATETIME(6) UTC, `estado` VARCHAR(20) (`PENDIENTE`, `CONFIRMADA`, `EN_ATENCION`, `COMPLETADA`, `NO_ASISTIO`, `CANCELADA`, `EXPIRADA`), `origen` VARCHAR(20) (`ADMIN`, `PUBLICA`), snapshots `servicio_nombre` VARCHAR(120), `precio` DECIMAL(10,2), `duracion_min` SMALLINT, marcas `aviso_no_llega_en`, `inicio_atencion_en`, `completado_en`, `no_show_en`, `cancelada_en` DATETIME(6) NULL, `motivo_cancelacion` VARCHAR(200) NULL, `creado_en`/`actualizado_en`; `CHECK (fin > inicio)`, `CHECK` de estado y origen, `CHECK` de precio ≥ 0 y duración 5–240; índices (`negocio_id`, `barbero_id`, `inicio`, `fin`), (`negocio_id`, `inicio`), (`cliente_id`, `estado`).
  - **`auditoria`**: `id` BIGINT AI PK, `negocio_id` FK `RESTRICT`, `usuario_id` BIGINT NULL FK → `usuario` (`ON DELETE SET NULL`), `accion` VARCHAR(80), `entidad` VARCHAR(40), `entidad_id` BIGINT NULL, `datos_json` JSON NULL, `creado_en` DATETIME(6); índices (`negocio_id`, `entidad`, `entidad_id`) y (`negocio_id`, `creado_en`).
  - **V4 no las crea**: `tarjeta_fidelidad`, `evento_sello` y los campos de tarjeta llegan en `V6` (Tajada 6); `pantalla` y `negocio.url_resena` llegan en `V7` (bloque de cierre de demo); `notificacion` y WhatsApp quedan para fase 2.
- **`V5__reserva_publica_gestion_y_retencion.sql`**:
  - `cita.gestion_token CHAR(43) CHARACTER SET ascii COLLATE ascii_bin NULL` + `UNIQUE (gestion_token)` (`uk_cita_gestion_token`). Se usa `ascii_bin` porque el token es base64url y distingue mayúsculas/minúsculas. Las citas previas quedan en `NULL` (MySQL permite varios `NULL` en un índice único). **Nunca se expone en endpoints admin/barbero**; solo se devuelve una vez en la respuesta `201` de crear la reserva y viaja en la URL pública de gestión.
  - `cita.retencion_hasta DATETIME(6) NULL` (UTC) + índice `idx_cita_estado_retencion (estado, retencion_hasta)` para el job de expiración.
  - `cliente.acepta_datos_en DATETIME(6) NULL` (UTC): consentimiento de datos (Ley 29733).
  - No crea tablas ni columnas de WhatsApp, tarjeta, sellos, notificaciones ni pantallas.
- **`V6__fidelidad_tarjeta_web.sql`**: crea `tarjeta_fidelidad` y `evento_sello`, agrega `cliente.tarjeta_token` y `cliente.tarjeta_codigo` con sus `UNIQUE`, inserta la configuración por defecto de cada negocio existente y registra un `SELLO_CITA` por cada cita `COMPLETADA` histórica. No crea tablas ni columnas de WhatsApp, notificaciones, pantalla ni Wallet. El detalle completo está en la sección “Tajada 6 — Fidelidad y tarjeta web”.
- **`V7__demo_tv_y_resena.sql`**: crea **`pantalla`** (`id` BIGINT AI PK, `negocio_id` BIGINT NOT NULL `UNIQUE` FK → `negocio` `RESTRICT`, `nombre` VARCHAR(80) NOT NULL DEFAULT `'TV local'`, `token_hash` CHAR(64) `ascii_bin` NULL `UNIQUE`, `youtube_url` VARCHAR(500) NULL, `activa` BOOLEAN NOT NULL DEFAULT TRUE, `creado_en`/`actualizado_en` DATETIME(6)) y agrega **`negocio.url_resena`** VARCHAR(500) NULL. La migración **no inserta filas**: el panel crea la pantalla por defecto al consultarla y los negocios existentes quedan con `url_resena = NULL`. No hay `codigo_emparejamiento`, `layout`, `ultimo_latido_en`, SSE ni heartbeat (queda para una TV completa posterior). Aplicada sobre la base dev existente sin perder datos (se conservaron los 7 clientes con sus tokens, 8 citas, 1 auditoría y 2 `SELLO_CITA` previos).

- **`V8__vinculacion_tv.sql`**: agrega a `pantalla` `vinculacion_solicitud_hash` CHAR(64) `ascii_bin` NULL `UNIQUE` (`uk_pantalla_vinculacion_solicitud`), `vinculacion_codigo_hash` CHAR(64) `ascii_bin` NULL `UNIQUE` (`uk_pantalla_vinculacion_codigo`), `vinculacion_expira_en` DATETIME(6) NULL y `vinculacion_aprobada_en` DATETIME(6) NULL. No crea tablas ni inserta filas.
- **`V9__modo_tv_ligero.sql`**: agrega `pantalla.modo_ligero` BOOLEAN NOT NULL DEFAULT FALSE. No crea tablas ni inserta filas; las pantallas existentes quedan en modo normal hasta que el dueño active el modo ligero.
- **`V10__whatsapp_notificaciones_y_verificacion.sql`**: agrega `cliente.telefono_verificado_en DATETIME(6) NULL` y `cliente.opt_out_mensajes_en DATETIME(6) NULL`; crea `codigo_whatsapp` (OTP por teléfono/propósito con `codigo_hash` HMAC-SHA256, vencimiento, intentos, `consumido_en`, `ultimo_envio_en` e índice `negocio_id, telefono_e164, proposito, creado_en`), `notificacion` (outbox con `idempotency_key` UNIQUE, `datos_json` TEXT, `proveedor_message_id`, `wamid`, `error`, `intentos`, `programado_para`, índices por `(estado, programado_para)`, `cita_id`, `cliente_id`, `proveedor_message_id`) y `evento_whatsapp` (`evento_id` VARCHAR(100) UNIQUE para idempotencia del webhook). Sin CHECK sobre `tipo`/`estado`/`proposito` para permitir nuevos valores; las reglas viven en el backend. `Hibernate ddl-auto=validate` pasa con las entidades `CodigoWhatsApp`, `Notificacion` y `EventoWhatsApp`.

Regla de datos de usuarios: `rol = BARBERO` exige `barbero_id` del mismo negocio y único; `rol = DUENO` lleva `barbero_id` null. Un usuario `BARBERO` solo inicia sesión si `usuario.activo = true` **y** `barbero.activo = true`; si se desactiva cualquiera de los dos, la sesión viva deja de servir (401 en endpoints protegidos y `/me`).

## Fechas, horas y teléfonos

- **Citas y bloqueos:** la API expone y recibe fecha-hora **local del negocio sin offset**, formato `YYYY-MM-DDTHH:mm` (p. ej. `"2026-12-21T16:00"`), con segundos solo si existieran. La base guarda **UTC** (`DATETIME(6)`); la conversión usa `TiempoNegocio` y `negocio.zona_horaria` (por defecto `America/Lima`, UTC-5).
- **Agenda y disponibilidad:** la fecha es `YYYY-MM-DD` y representa el día local del negocio; el rango `[00:00, 24:00)` local se convierte a UTC para consultar la base.
- Los campos `inicio`, `fin`, marcas de tiempo de acción, `creadoEn`, etc. se serializan con `@JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm")`; los timestamps de acción se truncan a segundos en base y la API muestra minutos.
- **Teléfonos de cliente (`TelefonoPeru`):** se aceptan `9XXXXXXXX` (9 dígitos que empiezan con 9), `+519XXXXXXXX` y `519XXXXXXXX`, con espacios, guiones, puntos o paréntesis. Se guarda siempre `+51XXXXXXXXX`. Solo se aceptan **celulares peruanos de 9 dígitos** (no fijos); cualquier otro formato o un teléfono en blanco → **400**. La unicidad es por negocio → **409** `"Ya existe un cliente con ese teléfono en este negocio"`.
- **Zona horaria del negocio:** si `negocio.zona_horaria` cambia, los instantes UTC ya guardados conservan su momento; las citas se reinterpretan en la nueva zona.

## Endpoints

### Autenticación (dueño y barberos)

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| `GET` | `/api/admin/auth/csrf` | Público | Emite/renueva la cookie `XSRF-TOKEN` (legible por JS) y devuelve `{ "token": "...", "headerName": "X-XSRF-TOKEN" }`. |
| `POST` | `/api/admin/auth/login` | Público + CSRF | Body `{ "correo": "...", "contrasena": "..." }`. 200 + cookie `JSESSIONID` + `{ usuario, negocio }`; 400 validación; 401 genérico; 429 bloqueo. |
| `POST` | `/api/admin/auth/logout` | Sesión (ambos roles) + CSRF | Invalida la sesión. 204 sin cuerpo. |
| `GET` | `/api/admin/auth/me` | Sesión (ambos roles) | 200 `{ usuario, negocio }`; 401 sin sesión o si el usuario/barbero fue desactivado. |
| `GET` | `/api/admin/auth/accesos` | Sesión (`DUENO`) | Últimos 50 inicios de sesión exitosos: `{ id, fecha, usuarioId, correo, rol, ip }` (fecha/hora local del negocio; sin contraseñas ni hashes). |
| `GET` | `/api/admin/negocio` | Sesión (`DUENO`) | Datos del negocio del dueño autenticado (sale de la sesión, nunca de un id/body/query). |

`usuario` en `login`/`me`:

```json
{
  "id": 2,
  "correo": "usuario@ejemplo.com",
  "nombre": "Leo",
  "rol": "BARBERO",
  "barberoId": 1,
  "barberoNombre": "Leo"
}
```

Para el dueño, `barberoId` y `barberoNombre` son `null`. Nunca se devuelve el hash. Las rutas de auth se mantienen bajo `/api/admin/auth` para ambos roles por compatibilidad.

Cada login exitoso actualiza `usuario_admin.ultimo_acceso_en` y registra `auth.login` en la tabla `auditoria` (usuario, correo, rol, IP y navegador en `datos_json`; nunca contraseña ni hash). Los intentos fallidos no se escriben en `auditoria`: siguen en los logs del backend con la IP.

### Servicios (solo `DUENO`)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/admin/servicios` | Lista todos los servicios del negocio (también inactivos), ordenados por `orden`, luego `nombre`. |
| `POST` | `/api/admin/servicios` | Crea un servicio. 201 con el servicio creado. |
| `PUT` | `/api/admin/servicios/{id}` | Reemplaza un servicio del negocio. 404 si no existe o es de otro negocio. |
| `DELETE` | `/api/admin/servicios/{id}` | Borra el servicio y sus vínculos en `servicio_barbero` (cascada). **204**; **409** `"No se puede eliminar el servicio '<nombre>' porque tiene citas asociadas. Desactívalo si ya no se ofrece."` si existen citas asociadas. |

Body de `POST`/`PUT`:

```json
{
  "nombre": "Corte clásico",
  "descripcion": "Tijera y máquina, lavado y peinado.",
  "precio": 25.00,
  "duracionMin": 30,
  "categoria": "Cortes",
  "imagenUrl": null,
  "activo": true,
  "orden": 1,
  "barberosIds": [1, 2]
}
```

Validaciones y reglas:
- `nombre` obligatorio, `trim`, máximo 120; único por negocio → **409** `"Ya existe un servicio con ese nombre en el negocio"`. El mismo nombre en otro negocio está permitido.
- `precio` obligatorio ≥ 0, hasta 8 enteros y 2 decimales; `duracionMin` entero 5–240; `activo` y `orden` (0–9999) obligatorios; `descripcion` ≤ 500, `categoria` ≤ 60, `imagenUrl` ≤ 255 (opcionales; texto vacío se guarda como `null`). Incumplimientos → **400** `Datos inválidos` con `errores` por campo.
- `barberosIds`: cada id debe existir y pertenecer al mismo negocio; si no → **400** `"Uno o más barberos no existen en este negocio"`. En `PUT`, `barberosIds` ausente/null conserva los vínculos actuales; una lista (incluso `[]`) los reemplaza.
- **Borrado protegido:** si el servicio tiene citas asociadas (en cualquier estado) → **409** con mensaje claro; el servicio y sus citas quedan intactos. Para dejar de ofrecerlo se usa `activo = false`.

### Barberos y acceso al panel (solo `DUENO`)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/admin/barberos` | Lista los barberos del negocio (orden `orden`, `nombre`), con `serviciosIds` y `acceso`. |
| `POST` | `/api/admin/barberos` | Crea un barbero. 201. **Copia el horario del negocio** a `horario_barbero` si el negocio tiene tramos; si no, queda sin horario. |
| `PUT` | `/api/admin/barberos/{id}` | Edita nombre, foto, activo, orden y servicios. 404 si es de otro negocio. No toca su horario. |
| `DELETE` | `/api/admin/barberos/{id}` | 204 si no tiene acceso ni citas. **409** con mensaje claro si tiene usuario de acceso o si tiene citas asociadas (`"No se puede eliminar a Leo porque tiene citas asociadas. Desactívalo si ya no atiende."`). |
| `PUT` | `/api/admin/barberos/{id}/acceso` | Crea **o actualiza** el usuario `BARBERO` vinculado. 200 `{ "correo": "..." }`. |
| `GET`/`PUT` | `/api/admin/barberos/{id}/horarios` | Horario semanal del barbero (ver «Horarios»). |

Body de `POST`/`PUT` barbero:

```json
{ "nombre": "Leo", "fotoUrl": null, "activo": true, "orden": 1, "serviciosIds": [1, 2, 3] }
```

Respuesta:

```json
{
  "id": 1,
  "nombre": "Leo",
  "fotoUrl": null,
  "activo": true,
  "orden": 1,
  "serviciosIds": [1, 2, 3, 4, 6],
  "acceso": { "correo": "barbero@ejemplo.com" }
}
```

- `acceso` es `null` si el barbero todavía no tiene usuario; nunca incluye hash ni contraseña. `serviciosIds` en `PUT`: `null`/ausente conserva, lista reemplaza. El nombre de barbero es obligatorio (≤120) y único por negocio (validado en el servicio → **409**). Al renombrar un barbero con acceso, el `nombre` de su usuario se sincroniza.
- `PUT /api/admin/barberos/{id}/acceso`: body `{ "correo": "barbero@ejemplo.com", "contrasena": "<clave>" }`. Crea o actualiza el usuario `BARBERO` (correo normalizado, contraseña mínimo 10 → BCrypt 12), lo deja activo. Respuesta 200 `{ "correo": "..." }`. Correo repetido en el negocio → **409**. Barbero inexistente o de otro negocio → **404**.
- **Borrado protegido:** si el barbero tiene citas asociadas → **409**; si tiene acceso → **409** (con correo). Sin acceso ni citas, borra y en cascada su `horario_barbero`, `bloqueo` propios y vínculos `servicio_barbero`.

### Configuración de agenda (solo `DUENO`)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/admin/agenda/configuracion` | Devuelve los 9 parámetros de agenda del negocio de la sesión. |
| `PUT` | `/api/admin/agenda/configuracion` | Reemplaza los 9 parámetros. 200 con el estado guardado; 400 con `mensaje` y `errores` por campo. |

```json
{
  "agendaPublicaActiva": true,
  "retencionMin": 15,
  "granularidadMin": 30,
  "antelacionMinimaMin": 60,
  "horizonteDias": 30,
  "ventanaCancelacionMin": 120,
  "maxCitasActivasTelefono": 1,
  "umbralNoShows": 2,
  "resenaCooldownDias": 60
}
```

| Campo | Default | Rango / valores |
|---|---|---|
| `agendaPublicaActiva` | `true` | booleano obligatorio |
| `retencionMin` | 15 | 1–120 |
| `granularidadMin` | 30 | **15, 30 o 60** (`@GranularidadValida` + `CHECK` en MySQL) |
| `antelacionMinimaMin` | 60 | 0–1440 |
| `horizonteDias` | 30 | 1–365 |
| `ventanaCancelacionMin` | 120 | 0–10080 |
| `maxCitasActivasTelefono` | 1 | 1–10 |
| `umbralNoShows` | 2 | 1–20 |
| `resenaCooldownDias` | 60 | 0–365 |

### Horarios semanales y bloqueos (solo `DUENO`)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/admin/horarios/negocio` | Tramos del negocio ordenados por `diaSemana` y `horaInicio`. |
| `PUT` | `/api/admin/horarios/negocio` | **Reemplaza** todos los tramos del negocio en una transacción. 200. |
| `GET` | `/api/admin/barberos/{id}/horarios` | Tramos del barbero del negocio. **404** si no existe o es de otro negocio. |
| `PUT` | `/api/admin/barberos/{id}/horarios` | **Reemplaza** solo los tramos de ese barbero. |
| `GET` | `/api/admin/bloqueos` | Lista los bloqueos del negocio ordenados por `inicio` ascendente. |
| `POST` | `/api/admin/bloqueos` | Crea un bloqueo. **201**. |
| `DELETE` | `/api/admin/bloqueos/{id}` | **204**; **404** `"Bloqueo no encontrado"` si no existe o es de otro negocio. |

- Horarios: body `{ "tramos": [ { "diaSemana": 1, "horaInicio": "10:00", "horaFin": "21:00" } ] }`. `diaSemana` ISO 1 = lunes … 7 = domingo; `horaInicio < horaFin`; sin tramos superpuestos en el mismo día (tocarse sí). Lista vacía = cerrado siempre. Editar el negocio no propaga a los barberos existentes.
- Bloqueos: body `{ "barberoId": null, "inicio": "2026-12-24T10:00", "fin": "2026-12-24T21:00", "motivo": "Feriado" }`; `barberoId` null = todo el negocio; `motivo` obligatorio ≤ 200; `inicio < fin`; hora local del negocio sin offset, guardado UTC. No se valida solape entre bloqueos (se restan todos). `barberoId` inexistente o de otro negocio → **404** `"Barbero no encontrado"`.

### Agenda del dueño y citas manuales (solo `DUENO`)

> Todas las fechas-hora de esta sección viajan en **hora local del negocio sin offset** (`YYYY-MM-DDTHH:mm`); las fechas de agenda como `YYYY-MM-DD`. La base guarda UTC.

#### DTO `CitaDto`

```json
{
  "id": 9,
  "cliente": { "id": 1, "nombre": "Juan P.", "telefono": "+51900000001" },
  "barberoId": 1,
  "barberoNombre": "Leo",
  "servicioId": 1,
  "servicioNombre": "Corte clásico",
  "inicio": "2026-12-21T16:00",
  "fin": "2026-12-21T16:30",
  "estado": "CONFIRMADA",
  "origen": "ADMIN",
  "precio": 25.00,
  "duracionMin": 30,
  "avisoNoLlegaEn": null,
  "inicioAtencionEn": null,
  "completadoEn": null,
  "noShowEn": null,
  "canceladaEn": null,
  "motivoCancelacion": null,
  "retencionHasta": null,
  "creadoEn": "2026-12-20T10:10"
}
```

- `estado`: `PENDIENTE` · `CONFIRMADA` · `EN_ATENCION` · `COMPLETADA` · `NO_ASISTIO` · `CANCELADA` · `EXPIRADA`. `origen`: `ADMIN` · `PUBLICA`.
- `retencionHasta` (Tajada 5): hora local del negocio hasta la que una reserva pública `PENDIENTE` retiene su horario; `null` en citas manuales o ya confirmadas. `gestionToken` **no** forma parte de `CitaDto`.
- `cliente.telefono` solo se incluye en respuestas del dueño; en la agenda/acciones del barbero el campo se **omite** (`@JsonInclude(NON_NULL)`).
- `servicioNombre`, `precio` y `duracionMin` son snapshots del servicio al crear la cita (RN-11): editar o desactivar el servicio no altera citas existentes.
- `"Aún no llega"` no es estado: es `avisoNoLlegaEn` sobre una cita `CONFIRMADA`.

#### `GET /api/admin/agenda?fecha=YYYY-MM-DD&barberoId=`

- `fecha` opcional: si falta, usa la fecha local de hoy del negocio. `barberoId` opcional: si viene, debe existir en el negocio (si no → **404** `"Barbero no encontrado"`).
- Devuelve las citas cuyo `inicio` cae en el día local `[00:00, 24:00)` convertido a UTC, ordenadas por `inicio` ascendente y luego `id` (incluye todos los estados).

```json
{
  "fecha": "2026-12-21",
  "horaInicio": "10:00",
  "horaFin": "21:00",
  "barberos": [
    { "id": 1, "nombre": "Leo" },
    { "id": 2, "nombre": "Dani" },
    { "id": 3, "nombre": "Santi" }
  ],
  "citas": [ { "id": 9, "cliente": { "id": 1, "nombre": "Juan P.", "telefono": "+51900000001" }, "barberoId": 1, "barberoNombre": "Leo", "servicioId": 1, "servicioNombre": "Corte clásico", "inicio": "2026-12-21T16:00", "fin": "2026-12-21T16:30", "estado": "CONFIRMADA", "origen": "ADMIN", "precio": 25.00, "duracionMin": 30, "avisoNoLlegaEn": null, "inicioAtencionEn": null, "completadoEn": null, "noShowEn": null, "canceladaEn": null, "motivoCancelacion": null, "creadoEn": "2026-12-20T10:10" } ]
}
```

- `horaInicio` / `horaFin` son el mínimo `hora_inicio` y máximo `hora_fin` de los tramos del **negocio** para ese día de la semana (`null` si el negocio no atiende ese día). Sirven para el eje del calendario en la UI.
- `barberos` lista todos los barberos del negocio (orden `orden`, `nombre`, `id`), para el filtro y las columnas.
- Fecha inválida → **400** `"Solicitud inválida"`.

#### `GET /api/admin/disponibilidad?fecha=&servicioId=&barberoId=`

- Los tres parámetros son obligatorios; si falta alguno → **400** `"Los parámetros fecha, servicioId y barberoId son obligatorios"`.
- Servicio/barbero inexistente o de otro negocio → **404** `"Servicio no encontrado"` / `"Barbero no encontrado"`. Servicio o barbero inactivo → **400** `"El servicio no está activo"` / `"El barbero no está activo"`. Barbero no habilitado para el servicio → **400** `"El barbero no realiza este servicio"`.
- Calcula las horas de inicio con `CalculadoraDisponibilidad` usando:
  - horario del negocio ∩ horario del barbero para ese día local;
  - bloqueos del negocio y del barbero (convertidos a hora local);
  - **citas activas reales** del barbero (`PENDIENTE`, `CONFIRMADA`, `EN_ATENCION`) como intervalos ocupados; las terminales (`COMPLETADA`, `NO_ASISTIO`, `CANCELADA`, `EXPIRADA`) no ocupan;
  - **granularidad del negocio** (15/30/60) y duración del servicio;
  - **antelación mínima = 0** y **sin horizonte** (36500 días): el dueño puede crear citas el mismo día o a meses vista;
  - se excluyen las horas anteriores a `ahora` local (la hora exactamente igual a `ahora` se permite).
- Fecha pasada, día cerrado o sin horas → **200** con `"horas": []`.

```json
{ "fecha": "2026-12-21", "horas": ["10:00", "10:30", "11:00", "15:00"] }
```

#### `POST /api/admin/citas` — cita manual (CU-12)

Body:

```json
{ "servicioId": 1, "barberoId": 2, "clienteId": 3, "inicio": "2026-12-21T16:00", "forzarCruce": false }
```

`clienteId` es obligatorio: el cliente se busca/crea antes con la API de clientes. `forzarCruce` es opcional (default `false`).

Validaciones (en orden):
1. Body inválido/campos faltantes → **400** `Datos inválidos` con `errores` por campo; fecha-hora mal formada → **400** `"Solicitud inválida"`.
2. Servicio y barbero existen en el negocio (**404** si no) y están activos (**400**); el barbero debe estar habilitado para el servicio en `servicio_barbero` (**400**).
3. Cliente existe en el negocio (**404** `"Cliente no encontrado"`) y **no está bloqueado** (**400** `"El cliente está bloqueado; desbloquéalo antes de crearle una cita"`).
4. `inicio` debe ser **≥ ahora local** (**400** `"La cita debe iniciar en el futuro"`).
5. `[inicio, inicio + duracionMin]` debe caer **completamente dentro** de la intersección horario negocio ∩ horario barbero para ese día local (**400** `"La cita está fuera del horario de atención del negocio o del barbero para ese día"`), y no superponerse con ningún bloqueo del negocio ni del barbero (**400** `"La cita se superpone con un bloqueo de la agenda"`). **No** exige alineación a la grilla ni antelación mínima.
6. **Anti-solape (RN-04, RN-14, RN-15):** en la misma transacción se bloquea la fila del barbero con `SELECT … FOR UPDATE` (`BarberoRepository.bloquearPorId`) y se buscan citas activas (`PENDIENTE`, `CONFIRMADA`, `EN_ATENCION`) del mismo barbero que se superpongan (`inicio < otra.fin && fin > otra.inicio`) con lectura bloqueante. Si no hay solape → crea. Si hay solape:
   - Si **todas** las citas cruzadas son `CONFIRMADA` con `aviso_no_llega_en` no nulo:
     - `forzarCruce != true` → **409** `{ "mensaje": "...", "codigo": "CRUCE_AUN_NO_LLEGA", "cruces": [ { "citaId": 9, "clienteNombre": "Juan P.", "inicio": "2026-12-21T16:00", "fin": "2026-12-21T16:30" } ] }`.
     - `forzarCruce == true` → crea la cita.
   - Si **alguna** cita cruzada no cumple (otra `CONFIRMADA` sin aviso, `PENDIENTE` o `EN_ATENCION`) → **409** `{ "mensaje": "...", "codigo": "CRUCE_NO_PERMITIDO", "cruces": [...] }` **aunque** `forzarCruce=true`.
7. Crea la cita en estado **`CONFIRMADA`**, `origen = ADMIN`, snapshots del servicio, `fin = inicio + duracion_min`. Audita `cita.crear` en la misma transacción.
8. Respuesta **201** con `CitaDto` (incluye teléfono).

#### `POST /api/admin/citas/{id}/reprogramar`

Body: `{ "inicio": "2026-12-21T17:00", "forzarCruce": false }`.

- Solo permitido desde `PENDIENTE` o `CONFIRMADA`; en `EN_ATENCION`, estados finales o `EXPIRADA` → **409** `{ "mensaje": "No se puede reprogramar una cita en estado <ESTADO>" }`.
- Cita inexistente o de otro negocio → **404** `"Cita no encontrada"`.
- Aplica las mismas validaciones de futuro, horario negocio ∩ barbero, bloqueos y solape (excluyendo la propia cita), con el mismo flujo de cruce (`CRUCE_AUN_NO_LLEGA` / `CRUCE_NO_PERMITIDO`) y `forzarCruce`.
- Conserva estado, origen, servicio, barbero y snapshots; actualiza `inicio`, `fin` y `actualizado_en`. Audita `cita.reprogramar` con `inicioAnterior`, `inicio` y `fin`. Respuesta **200** `CitaDto`.

#### Acciones de estado (dueño) — `POST /api/admin/citas/{id}/<accion>`

| Acción | Estados permitidos | Efecto | Auditoría |
|---|---|---|---|
| `confirmar` | `PENDIENTE` | → `CONFIRMADA` | `cita.confirmar` |
| `aviso-no-llega` | `CONFIRMADA` | set/refresh `aviso_no_llega_en = ahora`; no cambia estado; repetible | `cita.aviso_no_llega` |
| `atender` | `CONFIRMADA` | → `EN_ATENCION`; `inicio_atencion_en = ahora` (el aviso previo queda como antecedente) | `cita.atender` |
| `finalizar` | `EN_ATENCION` | → `COMPLETADA`; `completado_en = ahora`; en la misma transacción crea `SELLO_CITA` (+1, actor = quien finaliza) si la fidelidad está activa (Tajada 6) | `cita.finalizar` + `sello.otorgar_cita` |
| `no-asistio` | `CONFIRMADA` | → `NO_ASISTIO`; `no_show_en = ahora`; `cliente.no_show_total += 1` y `cliente.ultimo_no_show_en = ahora` | `cita.no_asistio` |
| `cancelar` | `PENDIENTE` o `CONFIRMADA` | → `CANCELADA`; `cancelada_en = ahora`; `motivo_cancelacion` opcional (body `{ "motivo": "..." }` o vacío; ≤ 200, `trim`, vacío → `null`) | `cita.cancelar` |
| `volver-a-espera` | `EN_ATENCION` | → `CONFIRMADA`; limpia `inicio_atencion_en` (corrección admin) | `cita.volver_a_espera` |

- Cualquier otra transición, doble acción o estado final → **409** `{ "mensaje": "No se puede <verbo> una cita en estado <ESTADO>" }` sin cambios en base.
- Cita inexistente o de otro negocio → **404** `"Cita no encontrada"`.
- Respuesta **200** con `CitaDto` actualizado (con teléfono). Todas las acciones se auditan en la misma transacción con el usuario de la sesión.

### Clientes (solo `DUENO`)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/admin/clientes?buscar=` | Lista/busca clientes del negocio (orden `nombre`, `id`; máximo **100**). Sin `buscar` devuelve todos. `buscar` hace `LIKE` (sin distinguir mayúsculas) por nombre o por dígitos del teléfono (acepta `912 345 678`, `+51912345678`, etc.); los comodines `%`/`_` se escapan. |
| `POST` | `/api/admin/clientes` | Alta: body `{ "nombre": "Rosa Quispe", "telefono": "912 345 678" }`. **201**. Normaliza nombre (trim, espacios colapsados) y teléfono a `+51XXXXXXXXX`. |
| `GET` | `/api/admin/clientes/{id}` | Ficha con historial: mismos campos del cliente + `citas: [CitaDto]` ordenadas por `inicio` descendente. **404** si no existe o es de otro negocio. |
| `PUT` | `/api/admin/clientes/{id}` | Edita `{ "nombre": "...", "notas": "..." }` (notas ≤ 2000; vacío → `null`). **200**. Audita `cliente.editar`. |
| `POST` | `/api/admin/clientes/{id}/bloquear` | Setea `bloqueadoEn = ahora`. Idempotente (si ya estaba bloqueado no duplica auditoría). **200**. |
| `POST` | `/api/admin/clientes/{id}/desbloquear` | Limpia `bloqueadoEn`. Idempotente. **200**. |

Respuesta de cliente (`ClienteResponse`), usada en listado, alta, edición y bloqueo/desbloqueo:

```json
{
  "id": 1,
  "nombre": "Juan P.",
  "telefono": "+51900000001",
  "notas": "Prefiere cita por la tarde",
  "bloqueado": false,
  "bloqueadoEn": null,
  "noShowTotal": 0,
  "ultimoNoShowEn": null,
  "citasCount": 2,
  "creadoEn": "2026-12-20T10:00",
  "actualizadoEn": "2026-12-20T10:30"
}
```

Respuesta de `GET /api/admin/clientes/{id}` (`ClienteDetalleResponse`): los mismos campos + `"citas": [ CitaDto, ... ]`.

- `400`: nombre vacío o > 120, teléfono inválido (ver «Teléfonos»), notas > 2000, JSON ilegible.
- `409`: teléfono ya registrado en el negocio → `"Ya existe un cliente con ese teléfono en este negocio"`.
- El mismo teléfono en otro negocio está permitido. Un cliente de otro negocio → **404** `"Cliente no encontrado"`.
- **Bloqueo:** un cliente bloqueado no se puede usar en `POST /api/admin/citas` (**400**). Sus citas existentes no se cancelan ni modifican; bloquear/desbloquear no borra historial.
- Auditoría: `cliente.crear`, `cliente.editar`, `cliente.bloquear`, `cliente.desbloquear` (misma transacción; `datos_json` con `clienteId`, teléfono o campos; sin contraseñas).

### Estadísticas del negocio (solo `DUENO`, 24/12/2026)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/admin/estadisticas?desde=YYYY-MM-DD&hasta=YYYY-MM-DD` | Indicadores del negocio en el rango local inclusivo `[desde, hasta]`. `desde` y `hasta` son opcionales: si faltan ambos usa del 1.º del mes en curso a hoy en la zona del negocio (`America/Lima`); si viene solo uno → **400** `"Debes indicar desde y hasta juntos"`; `desde > hasta` → **400**; más de 366 días → **400** `"El rango de fechas no puede superar 366 días"`; fecha inválida → **400** `"Solicitud inválida"`. Solo `DUENO`: sin sesión **401**, barbero **403**. Sin migración nueva (la base sigue en `V9`). |

Respuesta (`EstadisticasResponse`), resumida:

```json
{
  "desde": "2026-12-01",
  "hasta": "2026-12-24",
  "zonaHoraria": "America/Lima",
  "moneda": "PEN",
  "generadoEn": "2026-12-24T15:00:00Z",
  "resumen": {
    "ingresosTotales": 50.00,
    "serviciosCompletados": 2,
    "ticketPromedio": 25.00,
    "citasTotales": 8,
    "citasCanceladas": 0,
    "citasNoAsistio": 0,
    "clientesAtendidos": 2,
    "clientesNuevos": 2,
    "clientesRecurrentes": 0,
    "reservasPublicas": 1,
    "reservasManuales": 7
  },
  "fidelidad": { "sellosOtorgados": 2, "sellosDescontados": 0, "visitasRegistradas": 0, "premiosCanjeados": 0 },
  "serieDiaria": [ { "fecha": "2026-12-23", "citas": 8, "completadas": 2, "ingresos": 50.00 } ],
  "porServicio": [ { "servicio": "Corte clásico", "completadas": 2, "ingresos": 50.00 } ],
  "porBarbero": [ { "barberoId": 2, "barberoNombre": "Dani", "citasTotales": 3, "completadas": 1, "canceladas": 0, "noAsistio": 0, "ingresos": 25.00, "ticketPromedio": 25.00 } ],
  "porEstado": [ { "estado": "PENDIENTE", "cantidad": 0 } ],
  "porOrigen": [ { "origen": "ADMIN", "cantidad": 7 }, { "origen": "PUBLICA", "cantidad": 1 } ],
  "porDiaSemana": [ { "dia": "LUN", "citas": 0 } ],
  "porHora": [ { "hora": "10:00", "citas": 3 } ],
  "topClientes": [ { "clienteId": 4, "nombre": "Bruno C.", "completadas": 1, "ingresos": 25.00 } ]
}
```

- **Sin cambios de esquema:** lee `cita` (con `cliente` y `barbero`) y `evento_sello` del negocio de la sesión. Agrupa por fecha/hora **local** del negocio: `cita.inicio` convertido con `TiempoNegocio.zona(negocio.zonaHoraria)` y `evento_sello.creado_en`; la consulta se hace con límites UTC `[desde 00:00, hasta+1 00:00)`.
- **Ingresos:** `SUM(cita.precio)` de citas `COMPLETADA` del rango = facturación bruta **estimada** con el precio snapshot. No incluye visitas sin cita (`VISITA_LOCAL`), descuentos, propinas ni medios de pago; no hay cierre de caja. `ticketPromedio = ingresos / serviciosCompletados` (2 decimales, `0.00` si no hay).
- **Series y rankings:** `serieDiaria` devuelve un elemento por cada fecha del rango (aunque quede en cero); `porServicio` solo servicios con citas `COMPLETADA` agrupados por `servicio_nombre` snapshot; `porBarbero` incluye a los barberos con citas en el rango (de cualquier estado), con `ingresos` y `ticketPromedio` de sus completadas; `porEstado` devuelve los 7 estados del enum en orden y `porOrigen` ambos orígenes (`ADMIN`, `PUBLICA`), incluso en cero.
- **Demanda:** `porDiaSemana` (LUN…DOM) y `porHora` (horas locales con citas, 00:00–23:00) cuentan **todas** las citas agendadas del rango, sin importar su estado.
- **Clientes:** `clientesAtendidos` = clientes distintos con al menos una cita `COMPLETADA` en el rango. "Nuevo" = su primera cita `COMPLETADA` histórica cae dentro del rango; "recurrente" = ya tenía una anterior. `topClientes` = máximo 5 por completadas e ingresos.
- **Fidelidad (por `evento_sello.creado_en` en el rango):** `sellosOtorgados` = suma de deltas positivos; `sellosDescontados` = suma de valores absolutos de deltas negativos (canjes y ajustes negativos); `visitasRegistradas` = eventos `VISITA_LOCAL`; `premiosCanjeados` = eventos `CANJE`.
- **Solo lectura:** no escribe auditoría ni modifica datos. Aislamiento por `negocio_id` de la sesión (probado con dos negocios).
- **Pantalla:** `/admin/estadisticas` (enlace "Estadísticas" en el panel) con presets Hoy / 7 días / Este mes / Mes anterior, rango personalizado, tarjetas, gráfico de barras diario y secciones; muestra siempre el aviso de que los ingresos son estimados. Detalle en `frontend/README.md`.

### Agenda y acciones del barbero (solo `BARBERO`)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/barbero/agenda?fecha=YYYY-MM-DD` | Agenda del barbero autenticado. El `barbero_id` sale **siempre de la sesión**; cualquier `barberoId` enviado por query/header se ignora. `fecha` opcional (default hoy local). |
| `POST` | `/api/barbero/citas/{id}/confirmar` | `PENDIENTE` → `CONFIRMADA` + auditoría `cita.confirmar` (solo citas propias; ver bloque de cierre de demo). |
| `POST` | `/api/barbero/citas/{id}/aviso-no-llega` | `CONFIRMADA` → set/refresh del aviso; repetible. |
| `POST` | `/api/barbero/citas/{id}/atender` | `CONFIRMADA` → `EN_ATENCION` + `inicio_atencion_en`. |
| `POST` | `/api/barbero/citas/{id}/finalizar` | `EN_ATENCION` → `COMPLETADA` + `completado_en`. |
| `POST` | `/api/barbero/citas/{id}/no-asistio` | `CONFIRMADA` → `NO_ASISTIO` + contador del cliente. |

Respuesta de la agenda:

```json
{
  "fecha": "2026-12-21",
  "horaInicio": "10:00",
  "horaFin": "21:00",
  "citas": [
    {
      "id": 9,
      "cliente": { "id": 1, "nombre": "Juan P." },
      "barberoId": 1,
      "barberoNombre": "Leo",
      "servicioId": 1,
      "servicioNombre": "Corte clásico",
      "inicio": "2026-12-21T16:00",
      "fin": "2026-12-21T16:30",
      "estado": "CONFIRMADA",
      "origen": "ADMIN",
      "precio": 25.00,
      "duracionMin": 30,
      "avisoNoLlegaEn": null,
      "inicioAtencionEn": null,
      "completadoEn": null,
      "noShowEn": null,
      "canceladaEn": null,
      "motivoCancelacion": null,
      "creadoEn": "2026-12-20T10:10"
    }
  ]
}
```

- `cliente.telefono` **no se incluye** en la agenda ni en las respuestas de acciones del barbero.
- Las acciones del barbero devuelven **200** con el `CitaDto` actualizado (sin teléfono), con las mismas reglas de estado (transición inválida → **409**) y auditoría con el usuario del barbero (mismas acciones `cita.*`).
- Si la cita no existe, es de otro barbero o de otro negocio → **404** `"Cita no encontrada"` (no revela existencia).
- El barbero **sí confirma sus propias citas `PENDIENTE`** (`POST /api/barbero/citas/{id}/confirmar`), pero **no** puede crear, reprogramar, cancelar ni devolver a espera: esas rutas no existen bajo `/api/barbero` (**404**) y todo `/api/admin/**` le responde **403**. Además lee el link de reseña del negocio con `GET /api/barbero/negocio/resena`.

### Catálogo público (sin autenticación)

`GET /api/publico/b/{slug}/catalogo` → 200 o **404** `"Negocio no encontrado"`.

```json
{
  "negocio": {
    "slug": "brooklyn",
    "nombre": "Brooklyn Barbería 2.0",
    "direccion": "Jr. Castilla 893, Magdalena del Mar, Lima",
    "telefono": "+51912559429",
    "emailContacto": "hola@brooklyn.pe",
    "instagramUrl": "https://www.instagram.com/brooklynbarberia2.0/",
    "logoUrl": null,
    "colorMarca": "#C8FF3D",
    "moneda": "PEN",
    "zonaHoraria": "America/Lima",
    "agendaPublicaActiva": true,
    "antelacionMinimaMin": 60,
    "horizonteDias": 30,
    "granularidadMin": 30,
    "horario": [
      { "diaSemana": 1, "horaInicio": "10:00", "horaFin": "21:00" },
      { "diaSemana": 7, "horaInicio": "10:00", "horaFin": "15:00" }
    ]
  },
  "servicios": [
    {
      "id": 1, "nombre": "Corte clásico", "descripcion": "...",
      "precio": 25.00, "duracionMin": 30, "categoria": null, "imagenUrl": null,
      "orden": 1, "barberosIds": [1, 2]
    }
  ],
  "barberos": [
    { "id": 1, "nombre": "Leo", "fotoUrl": null, "orden": 1, "serviciosIds": [1, 2, 3, 4, 6] }
  ]
}
```

- Solo servicios **activos** (ordenados por `orden`, `nombre`) y barberos **activos** (ordenados por `orden`, `nombre`).
- `servicios[].barberosIds` solo incluye barberos activos asignados a ese servicio; `barberos[].serviciosIds` solo incluye servicios activos asignados a ese barbero.
- **Ampliado en Tajada 5:** `agendaPublicaActiva`, `antelacionMinimaMin`, `horizonteDias`, `granularidadMin` y `horario` (tramos activos de `horario_negocio` como `{diaSemana, horaInicio, horaFin}`, `diaSemana` ISO 1–7 y horas `HH:mm`; `[]` si el negocio no tiene horario). La landing usa estos datos para mostrar el horario real y el estado “Reservas en línea pausadas”.
- Sin campos internos: no expone `id` del negocio, `activo`, `negocioId`, timestamps, correos de acceso, hashes ni parámetros internos no públicos (`retencionMin`, `ventanaCancelacionMin`, `maxCitasActivasTelefono`, `umbralNoShows`, `resenaCooldownDias`).

### Agenda en vivo pública (sin autenticación, 25/12/2026)

`GET /api/publico/b/{slug}/agenda-en-vivo` → 200 `{ fecha, horaActual, abierto, agendaPublicaActiva, barberos: [{ id, nombre, estado, disponibleAhora, ocupadoHasta, proximaCita, progreso }] }`; 404 si el slug no existe; siempre `Cache-Control: no-store` y límite de consultas por IP (120/min).

- Reutiliza las citas de hoy `CONFIRMADA`/`EN_ATENCION` y los barberos activos (misma fuente que la pantalla TV), sin exponer nombres de clientes, teléfonos, servicios, notas, tokens ni IDs de citas.
- `estado`: `LIBRE` (en horario y sin cita/bloqueo), `EN_ATENCION` (cita en `EN_ATENCION`), `OCUPADO` (cita `CONFIRMADA` cuyo rango cubre la hora actual), `BLOQUEADO` (bloqueo vigente) o `FUERA_DE_HORARIO` (negocio cerrado o barbero fuera de su jornada).
- `ocupadoHasta` y `proximaCita` viajan como `YYYY-MM-DDTHH:mm` en hora local del negocio; `progreso` es 0–100 para la cita en curso; `abierto` indica si el negocio atiende en este momento.

### Reserva pública y gestión por token (Tajada 5, sin autenticación)

> **Fechas y horas:** igual que el panel, la API pública usa **hora local del negocio sin offset** (`YYYY-MM-DDTHH:mm`, p. ej. `"2026-12-21T16:00"`) y fechas `YYYY-MM-DD`; la base guarda UTC. El cliente nunca envía offset.
> **CSRF:** `/api/publico/**` está exceptuado del filtro CSRF (no usa sesión ni cookies); los `POST` públicos no requieren `X-XSRF-TOKEN`.
> **Errores:** `{ "mensaje": "...", "codigo": "..." }` (el `codigo` es opcional; se incluye en conflictos de negocio y 429). Códigos usados: `AGENDA_INACTIVA`, `CLIENTE_NO_HABILITADO`, `LIMITE_CITAS_ACTIVAS`, `HORARIO_NO_DISPONIBLE`, `FUERA_DE_VENTANA`, `ESTADO_NO_PERMITIDO`, `DEMASIADAS_SOLICITUDES`, `RESERVA_EN_CURSO`.
> **Privacidad:** las respuestas públicas nunca incluyen el teléfono del cliente, IDs internos de la cita/cliente/barbero/servicio ni el `gestionToken` (salvo en la respuesta `201` de creación, donde se entrega una única vez).

#### `GET /api/publico/b/{slug}/disponibilidad?fecha=YYYY-MM-DD&servicioId=&barberoId=`

- Parámetros obligatorios (si faltan → **400** `"Los parámetros fecha, servicioId y barberoId son obligatorios"`; fecha mal formada → **400** `"Solicitud inválida"`).
- Negocio inexistente → **404** `"Negocio no encontrado"`. Si `agendaPublicaActiva = false` → **409** `{ "mensaje": "La agenda pública no está activa", "codigo": "AGENDA_INACTIVA" }`.
- Servicio/barbero inexistente o de otro negocio → **404** `"Servicio no encontrado"` / `"Barbero no encontrado"`. Servicio o barbero inactivo → **400** `"El servicio no está activo"` / `"El barbero no está activo"`. Barbero no habilitado en `servicio_barbero` → **400** `"El barbero no realiza este servicio"`.
- Calcula con `CalculadoraDisponibilidad` y las reglas públicas del negocio:
  - `granularidadMin`, `antelacionMinimaMin` y `horizonteDias` del negocio;
  - horario del negocio ∩ horario del barbero, menos bloqueos del negocio y del barbero;
  - **citas activas reales** del barbero (`PENDIENTE`, `CONFIRMADA`, `EN_ATENCION`) como ocupadas; `COMPLETADA`, `NO_ASISTIO`, `CANCELADA` y `EXPIRADA` no ocupan;
  - duración real del servicio; candidato debe empezar en `ahora + antelación` o después y terminar dentro del tramo libre.
- Respuesta **200**: `{ "fecha": "2026-12-21", "horas": ["11:30", "12:00", ...] }`. Fecha pasada, fuera de horizonte, día cerrado o sin cupo → **200** con `"horas": []`.

#### `POST /api/publico/b/{slug}/citas` — crear reserva pública (CU-01)

Body:

```json
{
  "servicioId": 1,
  "barberoId": 2,
  "inicio": "2026-12-21T16:00",
  "nombre": "Ana P.",
  "telefono": "987654321",
  "aceptaDatos": true
}
```

Validaciones y reglas (en orden):
1. Límite de escritura por IP (ver «Límites de uso»).
2. `nombre` obligatorio (trim + espacios colapsados, 1–120), teléfono normalizado con `TelefonoPeru` (`+51XXXXXXXXX`; inválido → **400**), `aceptaDatos == true` (si no → **400** `"Debes aceptar el uso de tus datos personales para reservar"`), `servicioId`/`barberoId`/`inicio` obligatorios.
3. Límite de creaciones por teléfono normalizado.
4. Negocio (**404**) y agenda pública activa (**409** `AGENDA_INACTIVA`).
5. Servicio y barbero existen en el negocio (**404**), están activos (**400**) y el barbero está habilitado para el servicio (**400**).
6. `inicio` debe estar en la grilla de disponibilidad pública de ese día (misma antelación, horizonte, granularidad, horario, bloqueos y citas activas). Si no → **409** `HORARIO_NO_DISPONIBLE` con mensaje específico: anticipación mínima (`"Debes reservar con al menos 60 minutos de anticipación."`), horizonte (`"Solo puedes reservar hasta 30 días adelante."`) o genérico (`"El horario seleccionado no está disponible. Elige otra hora."`).
7. **Concurrencia y anti-solape:** la transacción usa aislamiento `READ_COMMITTED`; bloquea la fila del barbero con `SELECT … FOR UPDATE`, relee citas activas solapadas con lectura bloqueante y si hay solape responde **409** `HORARIO_NO_DISPONIBLE` `"Ese horario ya no está disponible. Elige otra hora."`.
8. **Cliente por teléfono:** upsert atómico `INSERT … ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)` sobre la restricción única (`negocio_id`, `telefono_e164`) y luego `SELECT … FOR UPDATE` de la fila del cliente. Así dos reservas simultáneas del mismo teléfono se serializan sin duplicar al cliente ni superar el tope. Si el cliente existía, **no se pisa su nombre**; si `acepta_datos_en` era `NULL`, se completa con `ahora` (si ya tenía fecha, se conserva). Si el cliente está bloqueado → **409** `CLIENTE_NO_HABILITADO` con mensaje neutro que no revela el bloqueo ni datos.
9. **Tope de citas activas (RN-05):** cuenta citas del cliente en estado `PENDIENTE` o `CONFIRMADA` con `fin > ahora`; si `>= max_citas_activas_telefono` (default 1) → **409** `LIMITE_CITAS_ACTIVAS` (`"Ya tienes una cita activa. Gestiona tu cita desde tu enlace o escríbenos por WhatsApp."` o variante para topes mayores). `EN_ATENCION`, pasadas y cerradas no cuentan.
10. Crea la cita: `estado = PENDIENTE`, `origen = PUBLICA`, snapshots (`servicio_nombre`, `precio`, `duracion_min`), `inicio`, `fin = inicio + duracion`, `retencion_hasta = ahora + retencion_min`, `gestion_token` nuevo (32 bytes `SecureRandom` en base64url sin padding = 43 chars `[A-Za-z0-9_-]`, único). En esta fase **el dueño confirma desde el panel**; no hay auto-confirmación ni WhatsApp.
11. Auditoría `cita.crear_publica` con `usuario_id = NULL` (datos: `citaId`, `clienteId`, `barberoId`, `servicioId`, `inicio`, `fin`, `estado`, `origen`, `retencionHasta`; nunca teléfono ni token).

Respuesta **201**:

```json
{
  "gestionToken": "Tcin7yC-fji9xDbMTiWou_zTgNET5scnBsGWBb-Ogak",
  "estado": "PENDIENTE",
  "retencionHasta": "2026-12-21T10:25",
  "inicio": "2026-12-21T16:00",
  "fin": "2026-12-21T16:30",
  "servicioNombre": "Corte clásico",
  "barberoNombre": "Leo",
  "precio": 25.00,
  "duracionMin": 30,
  "clienteNombre": "Ana P.",
  "negocio": {
    "slug": "brooklyn",
    "nombre": "Brooklyn Barbería 2.0",
    "direccion": "Jr. Castilla 893, Magdalena del Mar, Lima",
    "telefono": "+51912559429"
  }
}
```

#### `GET /api/publico/citas/{token}` — gestionar mi cita (CU-02)

- Token inexistente o vacío → **404** `{ "mensaje": "Enlace no válido" }` (mismo mensaje para cualquier token inválido).
- Respuesta **200** (`CitaPublicaDetalleResponse`): sin teléfono, sin IDs internos y sin token:

```json
{
  "negocio": { "slug": "brooklyn", "nombre": "Brooklyn Barbería 2.0", "direccion": "...", "telefono": "+51912559429" },
  "clienteNombre": "Ana P.",
  "servicioNombre": "Corte clásico",
  "barberoNombre": "Leo",
  "inicio": "2026-12-21T16:00",
  "fin": "2026-12-21T16:30",
  "estado": "PENDIENTE",
  "precio": 25.00,
  "duracionMin": 30,
  "retencionHasta": "2026-12-21T10:25",
  "puedeReprogramar": true,
  "puedeCancelar": true
}
```

- `retencionHasta` **solo se incluye si `estado = PENDIENTE`** (en `CONFIRMADA` o cerradas se omite).
- `puedeReprogramar` y `puedeCancelar` = `(estado ∈ {PENDIENTE, CONFIRMADA}) && ahora <= inicio - ventana_cancelacion_min` (RN-07). Ambos usan la misma ventana.

#### `GET /api/publico/citas/{token}/disponibilidad?fecha=YYYY-MM-DD`

- Horas disponibles del mismo servicio/barbero de la cita **excluyendo la propia cita** (para reprogramar), con las mismas reglas públicas (antelación, horizonte, granularidad, horario, bloqueos y otras citas activas). Respuesta `{ "fecha": "...", "horas": [...] }`; fecha pasada/lejana/día cerrado → `horas: []`.
- Token → **404** `"Enlace no válido"`; fecha faltante/mal formada → **400**; agenda pública inactiva → **409** `AGENDA_INACTIVA`; estado distinto de `PENDIENTE`/`CONFIRMADA` → **409** `ESTADO_NO_PERMITIDO`; fuera de ventana → **409** `FUERA_DE_VENTANA` `"Ya no puedes reprogramar esta cita en línea. Contacta al negocio."`.

#### `POST /api/publico/citas/{token}/reprogramar`

Body `{ "inicio": "2026-12-22T15:00" }`.

- Solo `PENDIENTE` o `CONFIRMADA` y dentro de la ventana (`ahora <= inicio - ventana_cancelacion_min`); si no → **409** `ESTADO_NO_PERMITIDO` / `FUERA_DE_VENTANA`. Agenda pública inactiva → **409** `AGENDA_INACTIVA`. Inicio faltante → **400**.
- Valida la nueva hora con las reglas públicas anteriores (excluyendo la propia cita) y luego, en transacción `READ_COMMITTED`, bloquea el **barbero** (`FOR UPDATE`), bloquea la **cita** y revalida estado/ventana y solape con otras citas activas. Hora ocupada, fuera de grilla, bloqueada, antes de antelación o fuera de horizonte → **409** `HORARIO_NO_DISPONIBLE`.
- Conserva estado, origen, servicio, barbero y snapshots; actualiza `inicio`, `fin` y `actualizado_en`. Si estaba `PENDIENTE`, **renueva** `retencion_hasta = ahora + retencion_min`; si estaba `CONFIRMADA`, **no toca** la retención. Audita `cita.reprogramar_publica` (`usuario_id = NULL`, datos `inicioAnterior`, `inicio`, `fin`, `estado`, `retencionRenovada`). Respuesta **200** con `CitaPublicaDetalleResponse`.

#### `POST /api/publico/citas/{token}/cancelar`

Body opcional `{ "motivo": "..." }` (si no se envía cuerpo o `motivo` está vacío, funciona igual; `motivo` máximo **150** caracteres → **400**).

- Solo `PENDIENTE`/`CONFIRMADA` y dentro de la ventana; si no → **409** `ESTADO_NO_PERMITIDO` / `FUERA_DE_VENTANA` `"Ya no puedes cancelar esta cita en línea. Contacta al negocio."`. Funciona aunque la agenda pública esté pausada (no crea cupo nuevo).
- Pasa a `CANCELADA`, setea `cancelada_en = ahora` y `motivo_cancelacion` = `"Cancelada por el cliente"` o `"Cancelada por el cliente: <motivo>"` (compuesto, truncado defensivamente a 200). Libera el horario y el cupo por teléfono. Audita `cita.cancelar_publica` (`usuario_id = NULL`, datos `citaId`, `estadoAnterior`, `estado`, `motivo`). Respuesta **200** con `CitaPublicaDetalleResponse` actualizado.

#### `GET /api/publico/citas/{token}/calendario.ics`

- `200` con `Content-Type: text/calendar; charset=utf-8`, `Content-Disposition: attachment; filename="cita-{slug}-{YYYY-MM-DD}.ics"` y `Cache-Control: no-store`. Token inválido → **404** `"Enlace no válido"`.
- iCalendar RFC 5545 con CRLF, texto escapado y plegado a 75 octetos: `BEGIN:VCALENDAR`, `VERSION:2.0`, `PRODID`, `METHOD:PUBLISH`, `BEGIN:VEVENT`, `UID:{token}@{slug}`, `DTSTAMP` (ahora UTC), `DTSTART`/`DTEND` en **UTC** (`yyyyMMdd'T'HHmmss'Z'`), `SUMMARY` (`"{servicio} en {negocio}"`), `LOCATION` (dirección), `DESCRIPTION` breve, `STATUS` (`TENTATIVE` en `PENDIENTE`, `CONFIRMED` en `CONFIRMADA`/`EN_ATENCION`/`COMPLETADA`, `CANCELLED` en cerradas). No incluye el teléfono del cliente.

#### Job de expiración de reservas (`ExpiracionCitasService` + `ExpiracionCitasScheduler`)

- `@Scheduled` cada 60 s (`app.publico.expiracion-intervalo-ms`, con retraso inicial configurable) pasa a `EXPIRADA` las citas `PENDIENTE` con `retencion_hasta <= ahora` (límite inclusive) y audita `cita.expirar` con `usuario_id = NULL`. Libera el horario y el cupo del teléfono. Las `CONFIRMADA` (aunque conserven `retencion_hasta`) y las manuales (`retencion_hasta` NULL) no se tocan. Idempotente.
- El scheduler se registra con `@Profile("!test")`: en pruebas se invoca directamente `ExpiracionCitasService.expirarVencidas()` / `expirarVencidas(Instant)` sin esperas.
- Al confirmar una cita pública `PENDIENTE` desde el panel (`POST /api/admin/citas/{id}/confirmar`, ya existente) pasa a `CONFIRMADA` y el job deja de expirarla.

#### Límites de uso (`LimiteUsoService` + `LimitesPublicos`, en memoria)

- Por **IP** (`request.getRemoteAddr()`, nunca `X-Forwarded-For`): consultas públicas (disponibilidad, detalle, disponibilidad de gestión, `.ics`) **120 por minuto**; escrituras públicas (crear, reprogramar, cancelar) **20 cada 10 minutos**.
- Por **teléfono normalizado**: creaciones de reserva **8 cada 10 minutos**.
- **Tajada 6 — “Quiero mi tarjeta”** (buckets independientes de la reserva): **10 por hora por IP** (`app.publico.limite-tarjeta-ip`, scope `tarjeta-ip`) y **3 por hora por teléfono normalizado** (`app.publico.limite-tarjeta-telefono`, scope `tarjeta-telefono`). `GET /api/publico/tarjetas/{token}` consume el mismo bucket de consultas por IP (120/min).
- Valores configurables en `app.publico.limite-consulta-ip`, `app.publico.limite-escritura-ip`, `app.publico.limite-telefono`, `app.publico.limite-tarjeta-ip` y `app.publico.limite-tarjeta-telefono`. Al exceder → **429** con header `Retry-After` (segundos) y `{ "mensaje": "...", "codigo": "DEMASIADAS_SOLICITUDES" }`. Las escrituras cuentan también las solicitudes inválidas (el límite se evalúa antes de validar el cuerpo). Estado en memoria del proceso (un solo nodo) y reiniciable (`LimiteUsoService.reiniciar()`); el `BaseIntegracionTest` lo reinicia entre pruebas.

### Matriz de acceso

| Ruta | Sin sesión | `BARBERO` | `DUENO` |
|---|---|---|---|
| `GET /api/admin/auth/csrf`, `POST /api/admin/auth/login` | Público (login con CSRF) | Público | Público |
| `POST /api/admin/auth/logout`, `GET /api/admin/auth/me` | 401 | 200 / 204 | 200 / 204 |
| Resto `/api/admin/**` (negocio, **reseña del negocio**, servicios, barberos, configuración, horarios, bloqueos, **agenda, disponibilidad, citas, clientes, fidelidad, sellos, canje, rotar tarjeta, buscar tarjeta, pantalla TV y enlace TV**) | 401 | **403** | 200 |
| `/api/barbero/**` (**agenda, confirmar/acciones de citas propias**, perfil, **reseña del negocio (solo lectura)**, servicios propios, buscar tarjeta acotada y registrar visita) | 401 | 200 | **403** |
| `/api/publico/**` (catálogo, disponibilidad, crear reserva, gestión por token, `.ics`, tarjeta pública, “Quiero mi tarjeta” y **TV por token**) | Público | Público | Público |
| Cualquier otra ruta | 404 / denegado (`anyRequest().denyAll()`) | — | — |

- `POST`/`PUT`/`PATCH`/`DELETE` requieren **CSRF**: cookie `XSRF-TOKEN` + header `X-XSRF-TOKEN` con el mismo valor, **excepto `/api/publico/**`** (API pública sin sesión ni cookies: `SecurityConfig` ignora CSRF en ese prefijo y los `POST` públicos funcionan sin token CSRF). Si falta o no coincide en el panel → `403 { "mensaje": "Token CSRF inválido o ausente" }` (el filtro CSRF actúa antes de evaluar la sesión; con CSRF válido y sin sesión, las rutas protegidas responden 401).
- Sin sesión → `401 { "mensaje": "No autenticado" }`; rol incorrecto → `403 { "mensaje": "Acceso denegado" }` (JSON, sin redirects). No hay `formLogin`, `httpBasic`, CORS ni registro público.
- Cada endpoint protegido revalida contra la base que el usuario siga activo y, si es barbero, que su barbero siga activo.
- Todos los endpoints toman el negocio (y la pertenencia de un barbero/cliente/cita) de la sesión; nunca de un `negocioId` enviado por el cliente.

## Auditoría

- Tabla `auditoria`; se escribe en la **misma transacción** que la acción (`Propagation.MANDATORY`). `usuario_id` es el usuario de la sesión que ejecuta; `datos_json` guarda un JSON breve (IDs, estados, motivo, forzarCruce, etc.) sin contraseñas.
- Acciones registradas en Tajada 4: `cita.crear`, `cita.reprogramar`, `cita.confirmar`, `cita.aviso_no_llega`, `cita.atender`, `cita.finalizar`, `cita.no_asistio`, `cita.cancelar`, `cita.volver_a_espera`, `cliente.crear`, `cliente.editar`, `cliente.bloquear`, `cliente.desbloquear`.
- Acciones nuevas de Tajada 5 (siempre con `usuario_id = NULL` porque son acciones públicas o del sistema): `cita.crear_publica`, `cita.reprogramar_publica`, `cita.cancelar_publica`, `cita.expirar`. La confirmación desde el panel sigue auditando `cita.confirmar` con el usuario dueño.
- Acciones nuevas de Tajada 6: `fidelidad.configurar` (entidad `tarjeta_fidelidad`), `sello.otorgar_cita` y `sello.registrar_visita` y `sello.ajuste` y `sello.canje` (entidad `evento_sello`), `tarjeta.rotar` (entidad `cliente`), `tarjeta.crear_publica` (entidad `cliente`, `usuario_id = NULL`). Las acciones del dueño/barbero guardan su `usuario_id`; nunca se guardan tokens ni códigos en `datos_json`.
- Acciones nuevas del bloque de cierre de demo: `pantalla.configurar` (entidad `pantalla`, datos `pantallaId`, `nombre`, `activa`, `youtubeUrl`, `youtubeTipo`, `youtubeId`), `pantalla.rotar_enlace` (entidad `pantalla`, solo `pantallaId` y `enlaceRotado: true`; **nunca** el token ni su hash) y `negocio.configurar_resena` (entidad `negocio`, `negocioId` y `urlResena`). `cita.confirmar` ahora también lo audita el barbero sobre su propia cita (actor barbero). Los tokens de TV/tarjeta nunca se guardan en auditoría ni se imprimen en logs.
- Ejemplo de `datos_json`: `{"citaId":9,"estadoAnterior":"CONFIRMADA","estado":"EN_ATENCION"}`. MySQL normaliza el JSON con espacios; el contenido es el mismo.

## Calculadora de disponibilidad (dominio puro)

`pe.terandigital.barberia.disponibilidad.CalculadoraDisponibilidad` no depende de Spring ni lee relojes internos: recibe `fecha`, `ahora` (hora local del negocio), `granularidadMin`, `antelacionMinimaMin`, `horizonteDias`, `duracionMin`, `barberoId`, tramos del negocio y del barbero, bloqueos (ya convertidos a hora local) e intervalos ocupados; devuelve los inicios `LocalDateTime` ordenados. Reglas (RN-02):

1. `fecha < hoy` o `fecha > hoy + horizonteDias` → vacío (día límite inclusive). `diaSemana` ISO 1–7.
2. Sin tramos de negocio o sin tramos del barbero para ese día → vacío.
3. Intersección de tramos negocio ∩ barbero.
4. Se restan los bloqueos del negocio (`barberoId` null → todos) y los del propio barbero.
5. Candidatos alineados a **múltiplos de `granularidadMin` desde las 00:00** (15, 30 o 60 minutos); el candidato debe caer dentro del intervalo libre y `candidato + duracionMin` debe terminar dentro (≤ fin).
6. Se descartan los candidatos que se superponen con un intervalo ocupado (tocar borde está permitido).
7. Se descartan los candidatos anteriores a `ahora + antelacionMinimaMin` (si coincide exactamente con el mínimo, se permite).

En Tajada 4 se usa desde `GET /api/admin/disponibilidad` con `antelacionMinimaMin = 0` y un horizonte amplio (36500 días), y con las citas activas reales como intervalos ocupados. En Tajada 5 se usa además en `GET /api/publico/b/{slug}/disponibilidad`, `GET /api/publico/citas/{token}/disponibilidad`, la validación de `POST /api/publico/b/{slug}/citas` y `POST /api/publico/citas/{token}/reprogramar`, ahora con la granularidad, antelación mínima, horizonte y ventana de citas activas reales (incluidas las `PENDIENTE`) del negocio.

## Ejemplos con `curl.exe` (PowerShell)

```powershell
$tmp = "$env:TEMP\barberia-cookies.txt"
[IO.File]::WriteAllText("$env:TEMP\barberia-login.json", '{"correo":"usuario@ejemplo.com","contrasena":"<clave>"}')

# 1) Bootstrap CSRF y login del dueño
curl.exe -s -c $tmp http://127.0.0.1:8080/api/admin/auth/csrf
$token = ((Get-Content $tmp | Where-Object { $_ -match 'XSRF-TOKEN' }) -split "`t")[6]
curl.exe -s -i -b $tmp -c $tmp -X POST http://127.0.0.1:8080/api/admin/auth/login `
  -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $token" `
  --data-binary "@$env:TEMP\barberia-login.json"

# 2) Agenda de hoy, clientes y disponibilidad
curl.exe -s -b $tmp "http://127.0.0.1:8080/api/admin/agenda"
curl.exe -s -b $tmp "http://127.0.0.1:8080/api/admin/agenda?fecha=2026-12-21&barberoId=1"
curl.exe -s -b $tmp "http://127.0.0.1:8080/api/admin/clientes?buscar=Juan"
curl.exe -s -b $tmp "http://127.0.0.1:8080/api/admin/disponibilidad?fecha=2026-12-21&servicioId=1&barberoId=1"

# 3) Crear cliente y cita manual (201; 409 con codigo CRUCE_* si se cruza)
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas `
  -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $token" `
  -d '{"servicioId":1,"barberoId":1,"clienteId":1,"inicio":"2026-12-21T16:00","forzarCruce":false}'

# 4) Reprogramar y acciones (reemplazar 9 por el id de la cita)
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas/9/reprogramar `
  -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $token" -d '{"inicio":"2026-12-21T17:00"}'
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas/9/aviso-no-llega -H "X-XSRF-TOKEN: $token"
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas/9/atender -H "X-XSRF-TOKEN: $token"
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas/9/finalizar -H "X-XSRF-TOKEN: $token"
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas/9/cancelar `
  -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $token" -d '{"motivo":"Cliente avisó"}'
curl.exe -s -b $tmp -X POST http://127.0.0.1:8080/api/admin/citas/9/volver-a-espera -H "X-XSRF-TOKEN: $token"

# 5) Login de barbero: GET /api/barbero/agenda?fecha=2026-12-21 y acciones sobre SUS citas
#    POST /api/barbero/citas/3/atender (con X-XSRF-TOKEN del barbero)
#    Un BARBERO en /api/admin/agenda -> 403; el dueño en /api/barbero/agenda -> 403.
```

Para probar el 429, repite 5 veces un login con contraseña incorrecta desde la misma IP (y luego prueba con la contraseña correcta: seguirá dando 429 hasta que pase el bloqueo o se reinicie el backend).

## Tajada 6 — Fidelidad y tarjeta web

### Modelo (migración `V6__fidelidad_tarjeta_web.sql`)
- `tarjeta_fidelidad` (una por negocio): `negocio_id UNIQUE`, `nombre VARCHAR(120)`, `sellos_requeridos SMALLINT DEFAULT 10 CHECK 2..20`, `premio VARCHAR(160)`, `activa BOOLEAN DEFAULT TRUE`, `creado_en`, `actualizado_en`. V6 inserta la configuración por defecto (`Tarjeta de fidelidad`, 10, `Corte gratis`, activa) para los negocios existentes.
- `evento_sello` (historial inmutable, sin edición ni borrado): `negocio_id`, `cliente_id`, `cita_id BIGINT NULL UNIQUE`, `tipo` (`SELLO_CITA|VISITA_LOCAL|AJUSTE|CANJE`), `delta SMALLINT <> 0`, `motivo VARCHAR(200) NULL`, `servicio_id NULL`, `barbero_id NULL`, `usuario_id BIGINT NULL` (FK `usuario`, actor que selló), `clave_idempotencia VARCHAR(64) NULL UNIQUE`, `creado_en DATETIME(6)`. Índices (`negocio_id`,`cliente_id`,`creado_en`) y (`negocio_id`,`tipo`,`creado_en`).
- `cliente`: `tarjeta_token CHAR(43) ascii_bin NULL UNIQUE`, `tarjeta_codigo CHAR(6) ascii_bin NULL`, UNIQUE (`negocio_id`,`tarjeta_codigo`).
- **Backfill**: V6 ya inserta la configuración y un `SELLO_CITA` (+1, `usuario_id NULL`) por cada cita `COMPLETADA` existente; `FidelidadBackfillService` + `FidelidadBackfillRunner` (`@Order(HIGHEST_PRECEDENCE)`, corre al iniciar antes del seed) completan de forma idempotente la configuración que falte, el token/código de clientes sin credenciales y los `SELLO_CITA` históricos faltantes. Token = 32 bytes `SecureRandom` base64url sin padding (43 chars); código = 6 chars de `ABCDEFGHJKMNPQRSTUVWXYZ23456789` (sin 0/O/1/I/L), único por negocio con reintentos; nunca derivados de teléfono/ID. `TarjetaCredencialService` asigna credenciales en toda alta de cliente (panel, reserva pública, “Quiero mi tarjeta”, seed).
- `GET /api/admin/clientes` y altas aceptan `aceptaDatos?: true` opcional (compatible con las llamadas existentes) para el alta exprés del escáner; guarda `cliente.acepta_datos_en`.
- No se crean tablas/columnas de WhatsApp, notificaciones, pantalla ni Wallet.
- `DemoDataSeeder` crea los 7 clientes demo con token/código y, vía backfill al final de su transacción, 1 `tarjeta_fidelidad` y 2 `SELLO_CITA` (sistema) para las 2 citas `COMPLETADA`; el resto de clientes queda en 0 sellos.

### Actor de cada sello y auditoría
- `evento_sello.usuario_id` guarda **quién otorgó el sello** (dueño o barbero). `NULL` = sistema/migración (backfill histórico). El DTO de historial expone `registradoPor: { usuarioId, nombre, rol, correo }` o `null`; la UI del dueño muestra `Nombre (ROL)` o “Sistema (migración)”.
- **Finalizar cita** (`CitaService.finalizar` / `finalizarBarbero`): en la misma transacción crea `SELLO_CITA` (+1, `cita_id` único, contexto `servicio_id`/`barbero_id` de la cita) con `usuario_id` = quien finaliza (dueño o el barbero de su propia cita), audita `sello.otorgar_cita` y devuelve 409 si se repite Finalizar. Si `tarjeta_fidelidad.activa = false`, no suma sello nuevo (la cita sí pasa a `COMPLETADA`).
- **Visitas** (dueño o barbero): `VISITA_LOCAL` (+1) con `usuario_id` de la sesión, `servicio_id`/`barbero_id` opcionales validados activos del negocio; en el barbero `barbero_id` se fuerza desde la sesión (nunca del body) y se ignora cualquier `barberoId` enviado. Audita `sello.registrar_visita`.
- **Ajustes y canje**: solo dueño; auditan `sello.ajuste` y `sello.canje`.
- Otras auditorías nuevas: `fidelidad.configurar` (entidad `tarjeta_fidelidad`), `tarjeta.rotar` (entidad `cliente`, sin tokens/códigos en `datos_json`), `tarjeta.crear_publica` (usuario `NULL`). Los tokens/códigos nunca se guardan en auditoría ni se imprimen en logs.

### Endpoints de fidelidad (formas exactas)

| Método y ruta | Rol | Descripción / respuesta / errores |
|---|---|---|
| `GET /api/admin/fidelidad` | `DUENO` | Configuración vigente (la crea por defecto si falta): `{ nombre, sellosRequeridos, premio, activa }`. |
| `PUT /api/admin/fidelidad` | `DUENO` | Body `{ nombre (1–120), sellosRequeridos (2–20), premio (1–160), activa }`. 400 por validación; recorta espacios; audita `fidelidad.configurar`; devuelve la configuración. No recalcula saldos. |
| `GET /api/admin/fidelidad/tarjetas?filtro=premio_listo\|a_un_sello\|inactivos\|todos` | `DUENO` | `{ filtro, contadores:{todos,premioListo,aUnSello,inactivos}, tarjetas:[{clienteId,nombre,telefono,sellosActuales,sellosRequeridos,premio,premioListo,programaActivo,bloqueado,inactivo,tarjetaCodigo}] }`. `filtro` inválido → 400. `a_un_sello` = saldo == requeridos−1. **Inactivo** = última actividad (máximo entre alta del cliente, inicio de citas no `CANCELADA`/`EXPIRADA` y `creado_en` de su último evento de sello) anterior a hace 60 días; un cliente recién creado sin movimientos no es inactivo hasta cumplir 60 días desde su alta. |
| `GET /api/admin/clientes/{id}/sellos` | `DUENO` | `{ clienteId, sellosActuales, sellosRequeridos, premio, premioListo, programaActivo, eventos:[{ id, tipo, delta, motivo, fecha (`yyyy-MM-dd'T'HH:mm` local), citaId, servicioId, servicioNombre, barberoId, barberoNombre, registradoPor }] }` (desc por fecha/id). `registradoPor` = actor o `null`. |
| `POST /api/admin/clientes/{id}/visitas` | `DUENO` | Body `{ servicioId?, barberoId?, claveIdempotencia }`. Crea `VISITA_LOCAL` (+1). **201** con `{ eventoId, tipo, delta, sellosActuales, sellosRequeridos, premio, premioListo, programaActivo, registradoPor, replay:false }`; misma clave + mismo cliente → **200** con el evento existente (`replay:true`); clave de otro cliente → **409** `CLAVE_IDEMPOTENCIA_REUTILIZADA`; fidelidad inactiva → **409** `FIDELIDAD_INACTIVA`; clave 8–64 chars `[A-Za-z0-9._:-]`; servicio/barbero inactivo 400, ajeno/inexistente 404; cliente ajeno 404. |
| `POST /api/barbero/clientes/{id}/visitas` | `BARBERO` | Body `{ servicioId?, claveIdempotencia }`; `barberoId` y `usuario_id` salen de la sesión. Misma respuesta y reglas de idempotencia. |
| `POST /api/admin/clientes/{id}/sellos` | `DUENO` | Body `{ delta, motivo }`: `delta` entero ≠ 0, `|delta| ≤ 100`; `motivo` 3–200. Bloquea cliente `FOR UPDATE`; si saldo quedaría negativo → **409** `SALDO_INSUFICIENTE`; crea `AJUSTE`; audita `sello.ajuste`; **201** con `SelloOperacionResponse` (`replay:false`). Permitido aunque el programa esté inactivo. |
| `POST /api/admin/clientes/{id}/canjear` | `DUENO` | Body opcional `{ motivo? }`. Bloquea cliente `FOR UPDATE` en `READ_COMMITTED`; exige saldo ≥ `sellos_requeridos` (si no → **409** `PREMIO_NO_DISPONIBLE`); crea `CANJE` con `delta = −sellos_requeridos` y motivo `"Canje: {premio}"` + `" · {nota}"` (máx. 200); funciona con programa inactivo; **200** con `SelloOperacionResponse` (replay=false). Dos canjes concurrentes con saldo justo → uno 200 y otro 409 (probado con hilos reales). |
| `POST /api/admin/clientes/{id}/tarjeta/rotar` | `DUENO` | Bloquea cliente; genera token/código nuevos (únicos), invalida los anteriores al instante; audita `tarjeta.rotar` sin credenciales; **200** `{ tarjetaToken, tarjetaCodigo }`. |
| `POST /api/admin/tarjetas/buscar` | `DUENO` | Body `{ codigo? | token? }` (exactamente uno; `codigo` se recorta y pasa a mayúsculas). Busca en el negocio de la sesión; 404 `Tarjeta no encontrada` (también para tarjeta de otro negocio). **200** `{ clienteId, nombre, telefono, bloqueado, tarjetaToken, tarjetaCodigo, sellosActuales, sellosRequeridos, premio, premioListo, programaActivo }`. |
| `POST /api/barbero/tarjetas/buscar` | `BARBERO` | Mismo body y 404 genérico; DTO **acotado** con exactamente `{ clienteId, nombre, sellosActuales, sellosRequeridos, premio, premioListo, programaActivo }` (sin teléfono, notas, token, código ni historial). |
| `GET /api/barbero/servicios` | `BARBERO` | Servicios activos habilitados para el barbero de la sesión: `[{ id, nombre }]` (para el selector opcional de la visita). |
| `GET /api/publico/tarjetas/{token}` | Público | **200** `{ negocio:{slug,nombre,logoUrl,colorMarca,telefono}, tarjetaNombre, clienteNombre, tarjetaCodigo, sellosActuales, sellosRequeridos, premio, premioListo, programaActivo, proximaCita }`; `clienteNombre` = nombre corto seguro (primer nombre + inicial del primer apellido, p. ej. “María G.”, ignorando partículas); `proximaCita` = primera cita `PENDIENTE`/`CONFIRMADA` con `inicio > ahora` (`inicio, fin, servicioNombre, barberoNombre, gestionToken, estado`) o `null`. Sin teléfono del cliente, IDs internos, email ni otros clientes; `Cache-Control: no-store`; token inválido/rotado → **404** `Enlace no válido`. Consume límite de consultas por IP (120/min). |
| `POST /api/publico/b/{slug}/tarjeta` | Público | Body `{ nombre, telefono, aceptaDatos }` (“Quiero mi tarjeta”). Valida nombre 1–120, consentimiento `true` (400), `TelefonoPeru` (400), negocio (404), fidelidad activa (**409** `FIDELIDAD_INACTIVA`); límites 10/hora IP y 3/hora teléfono (**429** `DEMASIADAS_SOLICITUDES` + `Retry-After`). Teléfono nuevo → **201** `{ tarjetaToken, mensaje }`, crea cliente con `acepta_datos_en`, token/código y audita `tarjeta.crear_publica` (usuario `NULL`). Teléfono existente o bloqueado → **200** `{ tarjetaToken: null, mensaje: "Si ese número ya tiene tarjeta, pídele al negocio que te comparta el enlace." }` sin datos; carrera de dos altas simultáneas del mismo teléfono (`INSERT IGNORE` sobre unique de teléfono) → una 201 y la otra 200 genérica, un solo cliente. |
| `GET /api/publico/b/{slug}/catalogo` | Público | Ampliado con `fidelidad: { activa, nombre, sellosRequeridos, premio }` (sin sellos internos). |
| `POST /api/publico/b/{slug}/citas` | Público | Sin cambios de contrato salvo `tarjetaToken` (@JsonInclude NON_NULL): solo viaja en el **201** cuando el cliente fue creado en esa misma reserva; si el cliente ya existía no se incluye. El cliente nuevo recibe token/código. El alta admin (`POST /api/admin/clientes`) también genera token/código. |

### Reglas y decisiones de fidelidad
- **Saldo** = `SUM(delta)` de `evento_sello` del cliente (nunca negativo); **Premio listo** = saldo ≥ `sellos_requeridos`. Cambiar `sellos_requeridos` no recalcula el historial ni el saldo.
- **Concurrencia**: visitas, ajustes, canje y rotación usan `@Transactional(isolation = READ_COMMITTED)` y bloquean la fila del cliente con `SELECT … FOR UPDATE`; el canje concurrente con saldo justo está probado con hilos reales (1 éxito / 1 `PREMIO_NO_DISPONIBLE`). Las visitas usan `INSERT IGNORE` + UNIQUE(`clave_idempotencia`) (y `cita_id` para `SELLO_CITA`) para evitar duplicados incluso en carreras.
- **Historial inmutable**: no existe endpoint para editar ni borrar eventos; los eventos de sistema tienen `usuario_id NULL` y el frontend los rotula “Sistema (migración)”.
- **Seed demo limpio final** (verificado): 7 clientes (todos con token/código únicos), 8 citas de hoy (2 `COMPLETADA`, 5 `CONFIRMADA`, 1 `EN_ATENCION`, 1 con aviso), 0 bloqueos, 0 auditorías, 1 `tarjeta_fidelidad` por defecto y 2 `SELLO_CITA` (sistema) coherentes con las citas completadas.
- **Archivos nuevos principales**: paquete `fidelidad/` (`TarjetaFidelidad`, `EventoSello`, `TipoEventoSello`, repositorios, `FidelidadService`, `SelloService`, `TarjetaPublicaService`, `TarjetaCredenciales`, `TarjetaCredencialService`, `NombreCorto`, `FidelidadBackfillService`, `FidelidadBackfillRunner`, controllers y DTOs), migración `V6__fidelidad_tarjeta_web.sql`, tests en `src/test/java/.../fidelidad/`.

## Bloque de cierre de demo — confirmación del barbero, TV simple real y reseña QR

### A. Confirmación de citas por el barbero

- Endpoint nuevo: `POST /api/barbero/citas/{id}/confirmar` (solo `BARBERO`, con CSRF como todo `/api/barbero/**`).
- Reglas: solo citas propias (el `barbero_id` sale de la sesión; cita de otro barbero, de otro negocio o inexistente → **404** `"Cita no encontrada"` sin revelar cuál); solo estado `PENDIENTE` → `CONFIRMADA` (cualquier otro estado → **409** `"No se puede confirmar una cita en estado <ESTADO>"`); misma transacción; auditoría `cita.confirmar` con el usuario barbero y `estadoAnterior`/`estado`; respuesta **200** `CitaDto` sin `cliente.telefono`. Repetir sobre `CONFIRMADA` → 409 sin nueva auditoría.
- El dueño conserva su confirmación admin (`POST /api/admin/citas/{id}/confirmar`, 200). El barbero no puede usar el endpoint admin (403); el dueño no puede usar el del barbero (403); sin sesión 401; sin CSRF 403.
- Una reserva pública `PENDIENTE` confirmada por su barbero pasa a `CONFIRMADA` y el job de expiración deja de expirarla (aunque conserve `retencion_hasta`).

### B. Migración V7, V8, V9 y pantalla TV

- **`V7__demo_tv_y_resena.sql`**: `pantalla` (una por negocio, `negocio_id UNIQUE`, `nombre` VARCHAR(80) default `'TV local'`, `token_hash` CHAR(64) `ascii_bin` NULL UNIQUE, `youtube_url` VARCHAR(500) NULL, `activa` BOOLEAN default TRUE, timestamps) y `negocio.url_resena` VARCHAR(500) NULL. Sin emparejamiento por código en ese momento (llega en `V8`), sin SSE ni heartbeat; la migración no inserta filas.
- **`V8__vinculacion_tv.sql`**: suma a `pantalla` `vinculacion_solicitud_hash`, `vinculacion_codigo_hash` (CHAR(64) `ascii_bin` NULL `UNIQUE` cada uno), `vinculacion_expira_en` y `vinculacion_aprobada_en` (DATETIME(6) NULL). La migración no inserta filas ni toca `token_hash`: los enlaces ya generados siguen sirviendo hasta que se apruebe una vinculación o se rote el enlace.
- **`V9__modo_tv_ligero.sql`**: suma `modo_ligero` BOOLEAN NOT NULL DEFAULT FALSE (modo normal por defecto).

#### Endpoints del dueño (solo `DUENO`, con CSRF)

- `GET /api/admin/pantalla` → crea la fila por defecto (`nombre: "TV local"`, `activa: true`, sin YouTube ni enlace) si falta y devuelve:
```json
{ "id": 1, "nombre": "TV local", "activa": true, "modoLigero": false, "youtubeUrl": null, "youtube": null, "tieneEnlace": false }
```
  Nunca devuelve token ni hash. `youtubeUrl` es la URL canónica guardada; `youtube` es `{ "tipo": "VIDEO" | "PLAYLIST", "id": "..." }` o `null`; `modoLigero` indica si la TV está en modo ligero; `tieneEnlace` indica si existe `token_hash`.
- `PUT /api/admin/pantalla` body `{ "youtubeUrl": "string|null", "activa": boolean, "nombre"?: "string", "modoLigero"?: boolean }`:
  * `youtubeUrl`: vacío/null → borra el video; si no, valida YouTube, canonicaliza y guarda; inválido → **400** con mensaje claro y sin cambios.
  * `activa` obligatorio (null → 400). `nombre` opcional: si viene se recorta/colapsa (vacío → 400, >80 → 400); si se omite conserva el actual. `modoLigero` opcional: si viene `true`/`false` se guarda; si se omite conserva el actual.
  * Audita `pantalla.configurar` (sin tokens; incluye `modoLigero`) y devuelve la configuración (mismo shape que GET).
- `POST /api/admin/pantalla/enlace` → genera un token aleatorio de 32 bytes en base64url sin padding (43 caracteres `[A-Za-z0-9_-]`), guarda **solo su SHA-256 en hex** (64 caracteres `[0-9a-f]`) en `pantalla.token_hash`, reemplaza el hash anterior (el enlace viejo deja de servir al instante), limpia los cuatro campos de vinculación (`vinculacion_solicitud_hash`, `vinculacion_codigo_hash`, `vinculacion_expira_en`, `vinculacion_aprobada_en`) y devuelve **200** `{ "urlTv": "/tv/{token}" }`. El token plano se muestra únicamente en esta respuesta; nunca se guarda, no va en GET, ni en auditoría (`pantalla.rotar_enlace` guarda solo `pantallaId` y `enlaceRotado: true`) ni en logs.
- `POST /api/admin/pantalla/vincular` body `{ "codigo": "123456" }` (solo `DUENO`, CSRF): aprueba la solicitud pendiente iniciada por la TV. Recorta espacios/guiones y exige exactamente 6 dígitos (si no → **400**). Valida en orden: solicitud pendiente existente, no aprobada antes, no vencida (10 minutos) y código coincidente (comparación en tiempo constante sobre el SHA-256); cualquier fallo → **400** con mensaje claro y sin cambios. Al aprobar: `token_hash = vinculacion_solicitud_hash` (el enlace anterior deja de servir), limpia `vinculacion_codigo_hash` y `vinculacion_expira_en`, conserva `vinculacion_solicitud_hash` y guarda `vinculacion_aprobada_en`; audita `pantalla.vincular` (`pantallaId`, `vinculada: true`, sin token/código/hash) y devuelve el mismo shape que `GET /api/admin/pantalla` con `tieneEnlace: true`. El código usado no se puede reutilizar (→ 400). Mientras la solicitud está pendiente, el enlace activo anterior sigue sirviendo; solo se reemplaza al aprobar.

#### Endpoints públicos de vinculación TV

- `POST /api/publico/tv/vinculaciones` (público sin sesión ni CSRF; bucket de escritura por IP de 20/min → **429** `DEMASIADAS_SOLICITUDES` + `Retry-After`; `Cache-Control: no-store`): la TV sin enlace pide una solicitud. Hay un único negocio (se toma el primero por id) y una única `pantalla` por negocio (se crea la default si falta). Genera `solicitudToken` (32 bytes base64url = 43 chars) y `codigo` de 6 dígitos (hasta 25 intentos para que el hash del código sea único), guarda solo SHA-256 de ambos y `vinculacion_expira_en = ahora + 10 minutos`, reemplaza cualquier solicitud anterior y devuelve **200** `{ "codigo": "483920", "solicitudToken": "43 chars", "expiraEn": "2026-12-23T..." }`. El código y el token de solicitud quedan solo en la TV; `token_hash` no cambia (el enlace activo sigue sirviendo hasta la aprobación).
- `GET /api/publico/tv/vinculaciones/{solicitudToken}` (público sin sesión ni CSRF; bucket de consulta por IP de 120/min; `no-store`): busca por SHA-256 en `vinculacion_solicitud_hash`; si no existe → **404** `"Vinculación no encontrada"` genérico. Devuelve **200** `{ "estado": "PENDIENTE" | "APROBADA" | "EXPIRADA" }`: `APROBADA` si `vinculacion_aprobada_en` está guardado; `EXPIRADA` si `vinculacion_expira_en` es null o ya venció (límite inclusive); si no, `PENDIENTE`. No devuelve token, código, negocio ni agenda; el token de la solicitud solo abre `GET /api/publico/tv/{token}` cuando la solicitud fue aprobada.

#### Parser `YouTubeUrl`

- Formatos aceptados (http/https, dominios `youtube.com`, `www.youtube.com`, `m.youtube.com`, `music.youtube.com`, `youtu.be`, `www.youtu.be`; sin puerto ni userinfo):
  * Video (`VIDEO`): `youtube.com/watch?v=ID`, `youtu.be/ID`, `youtube.com/shorts/ID`, `youtube.com/embed/ID` y `music.youtube.com/watch?v=ID`.
  * Playlist (`PLAYLIST`): `youtube.com/playlist?list=ID` y `music.youtube.com/playlist?list=ID`.
- `ID` = `[A-Za-z0-9_-]{1,64}`; URL máxima 500 caracteres. Canonicalización: video → `https://www.youtube.com/watch?v=ID`; playlist → `https://www.youtube.com/playlist?list=ID`. Otros dominios, esquemas (javascript/data/ftp/file), parámetros faltantes, ids inválidos, puerto o userinfo → **400** `SolicitudInvalidaException` con mensaje claro.

#### Endpoint público TV (`/api/publico/tv/{token}`)

- `GET /api/publico/tv/{token}` (sin sesión ni CSRF; consume el bucket de consultas por IP de 120/min; excedido → **429** `DEMASIADAS_SOLICITUDES` + `Retry-After`).
- Hashea el token (SHA-256 hex), busca `pantalla.token_hash` y exige `activa = true`. Cualquier token inválido, inexistente, rotado o pantalla inactiva → **404** `{ "mensaje": "Enlace de pantalla no válido" }` genérico, sin datos. Respuesta **200** con `Cache-Control: no-store`:
```json
{
  "negocio": { "slug": "brooklyn", "nombre": "Brooklyn Barbería 2.0", "logoUrl": null, "colorMarca": "#C8FF3D" },
  "fecha": "2026-12-21",
  "barberos": [ { "id": 1, "nombre": "Leo" }, { "id": 2, "nombre": "Dani" }, { "id": 3, "nombre": "Santi" } ],
  "citas": [
    { "inicio": "11:00", "fin": "11:50", "servicioNombre": "Corte + barba", "clienteNombre": "Sofía L.", "barberoId": 3, "barberoNombre": "Santi", "estado": "CONFIRMADA" },
    { "inicio": "11:30", "fin": "12:10", "servicioNombre": "Corte fade", "clienteNombre": "Esteban R.", "barberoId": 2, "barberoNombre": "Dani", "estado": "EN_ATENCION" }
  ],
  "youtube": { "tipo": "VIDEO", "id": "dQw4w9WgXcQ" },
  "modoLigero": false
}
```
- `fecha` = fecha local actual del negocio (`America/Lima`, Clock inyectable). Solo citas de hoy en estado `CONFIRMADA` o `EN_ATENCION` (excluye `PENDIENTE`, `COMPLETADA`, `NO_ASISTIO`, `CANCELADA`, `EXPIRADA` y otros días), ordenadas por `inicio` y luego por nombre de barbero (+ id). `barberos` = todos los activos del negocio en orden estable (`orden`, `nombre`, `id`), tengan o no citas. `clienteNombre` = nombre corto seguro (`NombreCorto`: p. ej. “Juan P.”). `youtube` = `{tipo,id}` derivado de la URL guardada o `null`; `modoLigero` = valor guardado en `pantalla.modo_ligero`. **Nunca** incluye teléfonos, IDs de cliente, correos, notas ni IDs internos de cita.
- La `pantalla` puede desactivarse o rotarse en cualquier momento: el próximo poll recibe 404 y la TV borra la agenda.

### C. Reseña post-atención (link configurable)

- `GET /api/admin/negocio/resena` (solo `DUENO`) → `{ "urlResena": "https://..." | null }`.
- `PUT /api/admin/negocio/resena` body `{ "urlResena": "string|null" }` (solo `DUENO`, CSRF): recorta espacios; `null`, vacío o sin body → guarda `NULL`; si no, exige URL absoluta `http`/`https` con host y máximo 500 caracteres (acepta Google Maps u otra URL; rechaza `javascript:`, `data:`, `ftp:`, `mailto:`, sin host, mal formadas o >500 → **400**). Guarda en `negocio.url_resena`, audita `negocio.configurar_resena` y devuelve `{ "urlResena": ... }`.
- `GET /api/barbero/negocio/resena` (solo `BARBERO`) → `{ "urlResena": ... }` (solo lectura; el barbero no necesita permisos de dueño). `urlResena` también viaja en `GET /api/admin/negocio` y en `GET /api/barbero/perfil` (`negocio.urlResena`).
- La reseña es **manual** para la demo: el frontend muestra un QR real de la URL y el link al finalizar una cita. No hay envío automático por WhatsApp, ni cooldown, ni `ultima_resena_solicitada_en` (fase 2). No modifica citas, sellos ni auditoría.

### Permisos, límites y seguridad del bloque

- `/api/admin/pantalla`, `/api/admin/pantalla/enlace`, `/api/admin/pantalla/vincular`, `/api/admin/negocio/resena`: solo `DUENO` (401 sin sesión, 403 barbero, 403 sin CSRF).
- `/api/barbero/negocio/resena` y `/api/barbero/citas/{id}/confirmar`: solo `BARBERO` (401 sin sesión, 403 dueño).
- `/api/publico/tv/{token}`, `/api/publico/tv/vinculaciones` (POST) y `/api/publico/tv/vinculaciones/{solicitudToken}` (GET): públicos sin sesión ni CSRF; `Cache-Control: no-store`; buckets por IP (consulta 120/min, escritura 20/min); 404 genérico.
- Tokens de TV: 32 bytes `SecureRandom`, base64url sin padding (43 chars), solo SHA-256 hex en `pantalla.token_hash`; respuesta del enlace una única vez; nunca en logs/auditoría/GET. En la vinculación V8, el token de solicitud (43 chars) y el código de 6 dígitos se guardan solo como SHA-256 hex en `vinculacion_solicitud_hash` / `vinculacion_codigo_hash`; el código vence a los 10 minutos, es de un solo uso y se compara en tiempo constante; al aprobar, el hash de la solicitud se copia a `token_hash` y el código/vencimiento se limpian; nunca se exponen token, código ni hash en respuestas de administración, auditoría o logs. El frontend nunca construye URLs de YouTube con URLs arbitrarias: valida `[A-Za-z0-9_-]{1,64}` y arma el embed con `youtube-nocookie.com`.

### Limitaciones y deuda del bloque

- TV con vinculación por código de 6 dígitos + QR (V8), modo TV ligero (V9) y polling cada 10 s; sigue sin SSE, sin heartbeat/estado “en línea”, sin múltiples pantallas ni layout configurable: una fila `pantalla` por negocio (instalación de negocio único: la solicitud pública toma el primer negocio por id). El código vence a los 10 minutos, es de un solo uso y pedir una solicitud nueva reemplaza la anterior; el enlace directo se muestra una sola vez y rotarlo invalida la TV.
- YouTube depende del navegador y de la red del local: autoplay/mute sujetos a la política del navegador (se inicia muteado y hay botón opcional “Activar sonido” que recarga el `src` con `mute=0`); anuncios, restricciones regionales o videos no embebibles los maneja YouTube (el iframe `youtube-nocookie.com` puede mostrar “Este video no está disponible” o “Este contenido no se puede reproducir”). La TV suma un botón **“Reintentar video”** que recrea el iframe (`&reintento=N`) sin recargar la agenda ni perder el polling. En la verificación headless el embed cargó el reproductor pero YouTube mostró video no disponible por red/región; el `src`, `allow`, `referrerpolicy` y el reintento quedaron verificados y la agenda sigue visible. **Recomendación de producción:** no usar mixes autogenerados de YouTube (`list=RDEM...`, como `RDEMZYwlUwlvmWRDhd-y80gzig` guardado en producción) porque YouTube los marca como no reproducibles de forma intermitente; reemplazarlo desde el panel por un video o playlist propio y estable.
- Sin pantalla completa automática/kiosco: se abre con el botón Abrir TV; en producción conviene HTTPS para cámara/escáner y para el kiosco.
- Reseña solo al Finalizar (dueño en acción rápida/banner o detalle, y barbero en su agenda); no se muestra tras “Registrar visita (+1)” en escáner (queda como mejora opcional). Sin envío automático por WhatsApp ni cooldown.
- Límites de uso siguen en memoria de un solo nodo; sin Turnstile.
- Base dev al cerrar el bloque V7 (histórico): V7 aplicada; seed limpio con 7 clientes (tokens/códigos), 8 citas de hoy (2 `COMPLETADA`, 5 `CONFIRMADA`, 1 `EN_ATENCION`, 1 con aviso), 0 auditorías, 0 bloqueos, 1 `tarjeta_fidelidad`, 2 `SELLO_CITA` de sistema, 0 filas `pantalla`, `negocio.url_resena = NULL`. Después se aplicó `V8` sobre dev y se probó la vinculación real (TV vinculada 1, enlace en uso) con datos demo temporales; no se tocó producción desde el deploy inicial.

## WhatsApp (Fases 1–3): verificación, avisos, recordatorios y webhook

Esta sección documenta el módulo de WhatsApp (YCloud) implementado en el backend. Todo el módulo está **apagado por defecto** con `WHATSAPP_ENABLED=false`: sin el interruptor maestro no se piden OTP, no se encolan notificaciones, no se despacha nada y el webhook responde **404**.

### Feature flags y variables de entorno

| Property | Variable de entorno | Default | Uso |
|---|---|---|---|
| `app.whatsapp.habilitado` | `WHATSAPP_ENABLED` | `false` | Interruptor maestro. En `false` el sistema se comporta igual que antes de WhatsApp. |
| `app.whatsapp.verificacion-habilitada` | `WHATSAPP_VERIFICACION_ENABLED` | `true` | Sub-interruptor de verificación de teléfono (solo aplica con el maestro encendido). |
| `app.whatsapp.proveedor` | `WHATSAPP_PROVIDER` | `ycloud` | `ycloud` en producción; `fake` en pruebas/local sin red (implementación falsa solo en `src/test`). |
| `app.whatsapp.api-key` | `YCLOUD_API_KEY` | vacío | API key de YCloud; viaja solo en el header `X-API-Key`. Obligatoria si el maestro está encendido. |
| `app.whatsapp.from-phone` | `YCLOUD_FROM_PHONE` | vacío | Número emisor E.164 del negocio (p. ej. `+51912559429`), **no** un phone number ID. Obligatorio si el maestro está encendido. |
| `app.whatsapp.base-url` | `YCLOUD_BASE_URL` | `https://api.ycloud.com/v2` | URL base de la API de YCloud (se le quitan barras finales). |
| `app.whatsapp.webhook-secret` | `YCLOUD_WEBHOOK_SECRET` | vacío | Secreto compartido para firmar/validar el webhook. Obligatorio si el maestro está encendido. |
| `app.whatsapp.otp-pepper` | `WHATSAPP_OTP_PEPPER` | vacío | Pepper del HMAC-SHA256 de los códigos OTP. Obligatorio si el maestro está encendido. |
| `app.whatsapp.idioma` | — | `es_PE` | Código de idioma enviado a YCloud (`template.language.code`). |
| `app.whatsapp.plantilla-verificacion` | — | `verificacion_telefono` | Plantilla Authentication (Copy code) del OTP: el código va en body y en botón. |
| `app.whatsapp.plantilla-confirmacion` | — | `confirmacion_cita` | Plantilla Utility del aviso de confirmación. |
| `app.whatsapp.plantilla-recordatorio-24h` | — | `recordatorio_cita_24h` | Plantilla Utility del recordatorio 24 h antes. |
| `app.whatsapp.plantilla-recordatorio-2h` | — | `recordatorio_cita_2h` | Plantilla Utility del recordatorio 2 h antes. |
| `app.whatsapp.boton-url-habilitado` | `WHATSAPP_BOTON_URL_HABILITADO` | `true` | Controla el botón URL de las plantillas Utility (con `gestionToken`). No aplica al botón Copy code del OTP Authentication, que siempre se envía con el código. |
| `app.whatsapp.despacho-intervalo-ms` | — | `30000` | Frecuencia del scheduler de despacho (fuera del perfil `test`). |
| `app.whatsapp.despacho-inicial-ms` | — | `60000` | Retardo inicial del scheduler de despacho. |

- Las credenciales viven **solo** en variables de entorno/propiedades; no hay valores reales en el repositorio. En `application-test.properties` hay valores ficticios y `proveedor=fake`.
- Con `habilitado=true`, si faltan `YCLOUD_API_KEY`, `YCLOUD_FROM_PHONE`, `WHATSAPP_OTP_PEPPER` o `YCLOUD_WEBHOOK_SECRET` (o el remitente no tiene formato E.164) el arranque falla rápido con un mensaje que lista lo faltante. Con `habilitado=false` no valida y arranca aunque falten todas.
- El webhook además es **fail-closed**: si el secreto estuviera vacío, la verificación de firma devuelve `false` y responde 401.

### Plantillas YCloud esperadas

| Plantilla | Categoría | Endpoint YCloud | Variables de body (en orden) | Botón |
|---|---|---|---|---|
| `verificacion_telefono` | Authentication (Copy code) | `POST {base}/whatsapp/messages/sendDirectly` (síncrono) | `[codigo]` (6 dígitos) | Sí (Copy code): `{ "type": "button", "sub_type": "url", "index": 0, "parameters": [{ "type": "text", "text": "<codigo>" }] }` con el mismo código del body |
| `confirmacion_cita` | Utility | `POST {base}/whatsapp/messages` (cola) | `[nombreCliente, nombreNegocio, nombreServicio, fechaHoraLocal, nombreBarbero]` | Sí (URL), `https://<dominio>/b/<slug>/cita/{{1}}`; se envía `gestionToken` como parámetro |
| `recordatorio_cita_24h` | Utility | `POST {base}/whatsapp/messages` | igual orden que `confirmacion_cita` | igual (URL con `gestionToken`) |
| `recordatorio_cita_2h` | Utility | `POST {base}/whatsapp/messages` | igual orden que `confirmacion_cita` | igual (URL con `gestionToken`) |

- `fechaHoraLocal` se formatea en la zona horaria del negocio (por defecto `America/Lima`) con el patrón **`dd/MM/yyyy HH:mm`** (p. ej. `23/12/2026 12:00`), de forma determinista.
- El payload de YCloud arma `from`, `to`, `type: "template"`, `externalId` opcional y `template: { name, language: { code }, components: [body, button?] }`. El componente `button` siempre es `{ "type": "button", "sub_type": "url", "index": 0, "parameters": [{ "type": "text", "text": "<valor>" }] }`.
  - **Authentication / OTP (`sendDirectly`, `directo=true`):** el botón es el **Copy code** de la plantilla y es parte de su contrato; se envía **siempre** que haya parámetro de botón, con el **mismo `[codigo]`** que el body, aunque `app.whatsapp.boton-url-habilitado=false`.
  - **Utility (`/whatsapp/messages`, `directo=false`):** el botón es un botón URL con sufijo dinámico (`gestionToken`); recién se agrega si `app.whatsapp.boton-url-habilitado=true` y hay sufijo. Si el flag está en `false`, las Utility se envían solo con el componente `body`.
- Los avisos de reprogramación/cancelación **no se envían** todavía: quedan pendientes de plantillas aprobadas (`cita_reprogramada`/`cita_cancelada`); reprogramar/cancelar sí cancela los pendientes y reprograma recordatorios.

### Verificación de teléfono (OTP, Fase 2)

- `POST /api/publico/b/{slug}/citas` (reserva pública): si WhatsApp y la verificación están activos y el cliente no tiene `telefono_verificado_en`, genera un OTP de 6 dígitos (`SecureRandom`), guarda solo HMAC-SHA256 hex con `WHATSAPP_OTP_PEPPER`, envía `verificacion_telefono` (Authentication Copy code) por `sendDirectly` con el **mismo código en el body y en el parámetro del botón** (`components: [body [codigo], button [codigo]]`) y responde **201** con `requiereVerificacionTelefono: true`. Si el cliente ya está verificado o el módulo/sub-interruptor está apagado → `false`, sin OTP. El envío al proveedor ocurre después del commit de la reserva (`afterCommit` + transacción `REQUIRES_NEW`) y un fallo de YCloud **no rompe la reserva**: el código queda creado, se audita `telefono.codigo_fallido` y el reenvío inmediato funciona.
- Reglas OTP: vence a los **10 minutos**; máximo **5 intentos** por código (al agotarlos se invalida); **un solo código activo** por teléfono y propósito (emitir invalida los anteriores); cooldown de **60 s** para reenvío; máximo **3 emisiones por teléfono en una hora** (incluye la emisión inicial; la cuarta → 429); comparación en tiempo constante; nunca se guarda ni loguea el código en claro ni el hash.
- `POST /api/publico/citas/{gestionToken}/verificar-telefono` body `{"codigo":"123456"}` → **200** `CitaPublicaDetalleResponse` con el estado de la cita y el teléfono ya verificado (`telefonoVerificado: true`); **400** genérico `{ "mensaje": "Código inválido o vencido. Solicita un nuevo código." }` para formato inválido/incorrecto/vencido/consumido/agotado; **404** `"Enlace no válido"`; **409** `VERIFICACION_NO_HABILITADA` si el módulo o sub-interruptor está apagado; **429** con `Retry-After` y `DEMASIADAS_SOLICITUDES` por límites.
- `POST /api/publico/citas/{gestionToken}/reenviar-codigo` (sin body): **200** `CitaPublicaDetalleResponse`; solo citas `PENDIENTE`; si el teléfono ya está verificado responde **200** idempotente sin crear ni enviar código; cita no `PENDIENTE` → **409** `ESTADO_NO_PERMITIDO`; apagado → **409** `VERIFICACION_NO_HABILITADA`; `404` token inválido; **429** cooldown/límites.
- `GET /api/publico/citas/{gestionToken}` (y respuestas de reprogramar/cancelar/verificar/reenviar) devuelve `telefonoVerificado: boolean` y `requiereVerificacionTelefono: boolean` (`true` si habilitado + verificación activa + teléfono no verificado + cita `PENDIENTE`).
- Confirmación de citas: al confirmar (dueño o barbero) una cita `origen=PUBLICA` con `telefonoVerificadoEn == null` y verificación activa → **409** `TELEFONO_NO_VERIFICADO` (`"El cliente debe verificar su teléfono por WhatsApp antes de confirmar la cita."`). Las citas manuales (`ADMIN`) y los teléfonos verificados siguen normal; con el maestro/sub-interruptor apagado no bloquea.
- `CitaDto` del panel incluye `telefonoVerificado: boolean` (también en la agenda del barbero, sin exponer el teléfono).
- Límites antiabuso OTP en memoria (además de los existentes, sin modificarlos): `app.publico.limite-verificacion-ip=10` (cada 10 min), `limite-verificacion-telefono=20` (por hora), `limite-reenvio-ip=10` (por hora) y `limite-reenvio-telefono=3` (por hora, se consume solo en reenvíos que pasaron cooldown/tope). IP = `request.getRemoteAddr()` (nunca `X-Forwarded-For`).
- Auditoría OTP: `telefono.codigo_enviado`, `telefono.codigo_fallido` y `telefono.verificado` (entidad `cliente`, usuario NULL, sin código/hash/teléfono).

### Notificaciones y recordatorios (outbox, Fase 3)

- **Solo citas `origen=PUBLICA`** generan avisos; las citas manuales no generan notificaciones en este corte.
- Al **confirmar** una cita pública (dueño o barbero), si WhatsApp está habilitado y el cliente no tiene `opt_out_mensajes_en`, se encolan en la misma transacción:
  - `CONFIRMACION`: `programado_para = ahora`, plantilla `confirmacion_cita`, clave `CONFIRMACION:{citaId}`.
  - `RECORDATORIO_24H`: `programado_para = inicio - 24 h`, solo si sigue siendo futuro, clave `RECORDATORIO_24H:{citaId}:{inicioEpoch}`.
  - `RECORDATORIO_2H`: `programado_para = inicio - 2 h`, solo si sigue siendo futuro, clave `RECORDATORIO_2H:{citaId}:{inicioEpoch}`.
- `datos_json` congela las variables al programar con la forma `{"parametrosCuerpo":[...],"parametroBotonUrl":"<gestionToken>"}`; `parametrosCuerpo` siempre en el orden `[nombreCliente, nombreNegocio, nombreServicio, fechaHoraLocal, nombreBarbero]`. No guarda códigos OTP ni secretos.
- **Idempotencia:** si ya existe una fila con la misma `idempotency_key`: si está `CANCELADA` se **reactiva** (reutiliza la fila con nuevo `programado_para`, datos, `PENDIENTE`, `intentos=0`, limpia error/ids de proveedor); si está `PENDIENTE`/`ENVIANDO`/`ENVIADA` o posterior no se duplica ni modifica.
- **Hooks de ciclo de vida:**
  - Reprogramar (panel `CitaService.reprogramar` o público `ReservaPublicaService.reprogramarPublica`): cancela las notificaciones `PENDIENTE` de la cita y, si sigue `CONFIRMADA`, vuelve a programar los recordatorios para el nuevo `inicio` (misma regla de futuro; reprogramar a la misma hora reutiliza claves y no duplica filas).
  - Cancelar (panel/público), atender (`EN_ATENCION`), marcar `NO_ASISTIO`, finalizar (`COMPLETADA`) y expirar (`ExpiracionCitasService`): cancelan las notificaciones `PENDIENTE` de la cita. Volver a espera (`CONFIRMADA`) reprograma recordatorios futuros.
  - Con `opt_out_mensajes_en != null` no se encolan nuevas notificaciones.
- **Estados:** `PENDIENTE`, `ENVIANDO`, `ENVIADA`, `ENTREGADA`, `LEIDA`, `FALLIDA`, `CANCELADA`. `tipo`: `CONFIRMACION`, `RECORDATORIO_24H`, `RECORDATORIO_2H` (se reservan `AVISO_REPROGRAMACION` y `AVISO_CANCELACION`). `proveedor` guarda el proveedor configurado en mayúsculas (`YCLOUD` en producción, `FAKE` en tests).
- **Despacho (`NotificacionScheduler` / `NotificacionService.despacharPendientes()`):**
  - `@Scheduled` con `fixedDelay` de `app.whatsapp.despacho-intervalo-ms` (30 s) y retardo inicial `app.whatsapp.despacho-inicial-ms` (60 s). La clase lleva `@Profile("!test")` (igual que `ExpiracionCitasScheduler`): en tests se llama directamente a `NotificacionService.despacharPendientes()`.
  - Toma lotes de hasta **20** `PENDIENTE` con `programado_para <= ahora` ordenadas por `programado_para`/`id`, las pasa a `ENVIANDO` en transacción corta con bloqueo pesimista, y llama al proveedor **fuera** de la transacción (`POST /whatsapp/messages`, cola).
  - Antes de enviar revalida: si el maestro está apagado, el cliente está en opt-out, o la notificación tiene cita y la cita ya no está `CONFIRMADA` o su `inicio` ya no es futuro → pasa a `CANCELADA` sin llamar al proveedor.
  - Éxito: `ENVIADA`, `proveedor_message_id`, `wamid` (si viene), `enviado_en`, `error = NULL`; auditoría `whatsapp.enviada`. No reenvía si se despacha de nuevo.
  - Fallo del proveedor: incrementa `intentos`; con 1.er fallo vuelve a `PENDIENTE` con backoff de **5 minutos**, con el 2.º de **15 minutos**; al **3.er** fallo queda `FALLIDA`. Guarda `error` truncado a **500** caracteres (sin payload sensible); auditoría `whatsapp.notificacion_fallida` en cada intento fallido.
- **Opt-out:** al recibir un entrante con texto normalizado `BAJA`, `STOP` o `NO MAS`/`NO MÁS` (trim, mayúsculas, sin acentos) se marca `cliente.opt_out_mensajes_en = ahora` en todos los clientes con ese teléfono (si aún era null), se cancelan sus notificaciones `PENDIENTE` y se audita `whatsapp.opt_out` (sin guardar el texto del mensaje ni el teléfono). El despacho también cancela sin enviar si el opt-out llegó después de encolar.
- **Auditoría:** `whatsapp.notificacion_creada`, `whatsapp.enviada`, `whatsapp.notificacion_fallida`, `whatsapp.estado`, `whatsapp.opt_out`; las de notificación usan entidad `notificacion` (id de la fila) y `usuario_id NULL`; nunca guardan tokens (`gestionToken`), teléfonos, textos entrantes ni secretos.

### Webhook YCloud (`POST /api/publico/whatsapp/webhook`)

- **URL pública de producción:** `https://brooklyn.terandigital.com/api/publico/whatsapp/webhook`.
- Queda bajo `/api/publico/**` (`permitAll`, sin CSRF) y **no consume** `LimitesPublicos`/`LimiteUsoService` (excluido de los límites por IP/teléfono) para soportar ráfagas de YCloud sin 429.
- **Eventos requeridos en YCloud:** `whatsapp.message.updated` y `whatsapp.inbound_message.received`.
- **Firma obligatoria** (docs YCloud “Implement a webhook receiver”): header `YCloud-Signature: t=<epoch_segundos>,s=<hex>` (puede traer varios `s` separados por coma; se acepta si alguno coincide; hex en mayúsculas/minúsculas). Se calcula `HMAC-SHA256(secret = YCLOUD_WEBHOOK_SECRET, mensaje = bytes ASCII de "t" + "." + bytes exactos del body crudo)` y se compara en hexadecimal en tiempo constante (`MessageDigest.isEqual`). Tolerancia de reloj **±300 s**; header ausente/malformado, firma inválida, body alterado o fuera de tolerancia → **401** sin procesar ni persistir. La firma se valida **antes** de parsear el JSON; el controller recibe `byte[]` crudo y nunca re-serializa el body.
- **Respuestas HTTP:**

| Caso | Status |
|---|---|
| `WHATSAPP_ENABLED=false` (feature deshabilitada) | **404** |
| Body mayor a **256 KB** (256 × 1024 bytes) | **413** |
| Firma ausente/inválida/malformada o timestamp fuera de ±300 s | **401** |
| JSON inválido, raíz no objeto, o falta `id`/`type` (texto no vacío; `id` ≤ 100, `type` ≤ 80) | **400** |
| Evento aceptado, duplicado, desconocido o `whatsappMessage.id` desconocido | **204** |
| Error de persistencia (o fallo al procesar la transacción) | **503** (YCloud reintenta) |

- **Envelope:** `{ "id": "evt_...", "type": "whatsapp.message.updated", "apiVersion": "...", "createTime": "...", ...payload }`. `id` es el id único del evento para idempotencia.
- **Idempotencia:** en la misma transacción se verifica/inserta `evento_whatsapp(evento_id UNIQUE, tipo, recibido_en)`. Un `evento_id` repetido responde **204** sin reprocesar (aunque cambie el payload); si el procesamiento falla se hace rollback también del evento para permitir el reintento.
- **`whatsapp.message.updated`:** `whatsappMessage { id, wamid, status, errorCode, errorMessage }`. Busca la notificación por `proveedor_message_id = whatsappMessage.id` y, si no, por `wamid`. Guarda `wamid` si llega. Mapeo y orden:
  - `accepted`: no cambia el estado.
  - `sent` → `ENVIADA`; `delivered` → `ENTREGADA`; `read` → `LEIDA`; `failed` → `FALLIDA` con `error` = `errorCode: errorMessage` truncado a 500 (o `FALLO_WHATSAPP` si faltan).
  - `CANCELADA` no cambia; `LEIDA` es final; no baja de `ENTREGADA`/`LEIDA` a `ENVIADA`; `FALLIDA` puede pasar a `ENTREGADA`/`LEIDA` si un webhook posterior lo confirma (no vuelve a `ENVIADA`); `failed` no degrada una `ENTREGADA`.
  - Solo audita `whatsapp.estado` cuando el estado cambia (datos: `notificacionId`, `citaId`, `estadoAnterior`, `estado`, `statusProveedor`). `id`/`wamid` desconocidos o payload sin datos → 204 sin cambios.
- **`whatsapp.inbound_message.received`:** `whatsappInboundMessage { from, type, text.body }`. Si `type` es distinto de `text` o no hay texto se ignora. `from` se normaliza con `TelefonoPeru`; si es un celular peruano válido y el texto (trim + mayúsculas + sin diacríticos) es exactamente `BAJA`, `STOP` o `NO MAS`: marca `opt_out_mensajes_en` (si estaba null), cancela notificaciones `PENDIENTE` del cliente/teléfono y audita `whatsapp.opt_out`. Otros textos (p. ej. “Hola…”), tipos no texto, teléfonos inválidos o desconocidos se ignoran con **204**. Nunca se guarda el contenido del mensaje ni conversaciones.
- **Infra:** verificar en Cloudflare/Traefik que `/api/publico/whatsapp/webhook` llegue a `bk-web` → `bk-api` sin bloqueo WAF ni challenge; no requiere CSRF ni sesión.

### Probar localmente sin red (proveedor fake)

- El perfil `test` (`src/test/resources/application-test.properties`) usa `app.whatsapp.proveedor=fake`, `WHATSAPP_ENABLED=true`, verificación activa y credenciales ficticias (`app.whatsapp.otp-pepper=test-pepper-ficticio-para-pruebas`, `app.whatsapp.webhook-secret=test-webhook-secret-ficticio`, etc.). La implementación `ProveedorWhatsAppFalso` y su configuración viven solo en `src/test/java/.../soporte/` (el jar de producción no las incluye).
- `application-test.properties` limita el pool Hikari a 4 conexiones (`spring.datasource.hikari.maximum-pool-size=4`) porque la suite levanta varios contextos Spring contra el mismo MySQL local.
- El scheduler está excluido en `test` (`@Profile("!test")`): las pruebas de despacho llaman `notificacionService.despacharPendientes()`, avanzan el reloj con `MutableClock` y capturan los envíos con `ProveedorWhatsAppFalso` (incluye `fallarProximo()`, `fallarSiempre(true)` y mensaje de error configurable).
- Para probar el webhook localmente se firma el body con `FirmaWebhookYCloud.firmar(epochSegundos, bytesBody, webhookSecret)` y se envía el header `YCloud-Signature` resultante; `FirmaWebhookYCloudTest` cubre la verificación unitaria y `WhatsAppWebhookIntegracionTest` el flujo HTTP completo.

### Pendientes de WhatsApp (fuera de este corte)

- Plantillas/avisos de **reprogramación** y **cancelación** al cliente (`cita_reprogramada`/`cita_cancelada`): hoy solo se cancelan/reprograman recordatorios internos.
- Verificación manual de teléfono por el dueño/admin (hoy solo por OTP desde el enlace público).
- Visor de notificaciones en el panel (`GET /api/admin/notificaciones`, reenvío manual) y botón de prueba de plantillas.
- Recuperación de notificaciones que queden en `ENVIANDO` si el proceso cae entre el claim y la actualización de resultado (hoy no hay job de rescate; el reintento es por webhook/observación).
- Límites de uso en memoria de un solo nodo (mover a Redis/Bucket4j si hay varias instancias), Turnstile/captcha si apareciera abuso, y multi-WABA/credenciales por negocio para clientes futuros (hoy configuración por entorno para Brooklyn).
- Plantillas `confirmacion_cita`/recordatorios requieren aprobación previa en Meta/YCloud; probar primero con el número del dueño.

## Anti-abuso: Cloudflare Turnstile en la reserva pública

- **Properties / variables de entorno:**
  - `app.publico.turnstile.habilitado` ← `TURNSTILE_ENABLED` (default `false`).
  - `app.publico.turnstile.secret-key` ← `TURNSTILE_SECRET_KEY` (default vacío; obligatoria si Turnstile está habilitado).
  - `app.publico.turnstile.verify-url` ← `TURNSTILE_VERIFY_URL` (default `https://challenges.cloudflare.com/turnstile/v0/siteverify`).
  - Con `habilitado=true` y `secret-key` vacía el arranque falla rápido (`TURNSTILE_SECRET_KEY`); con `habilitado=false` no valida secreto ni llama a ningún verificador.
- **DTO:** `POST /api/publico/b/{slug}/citas` (`CrearReservaPublicaRequest`) acepta al final el campo opcional `turnstileToken: string | null`. Se mantiene el constructor de 6 argumentos por compatibilidad.
- **Validación:** con Turnstile habilitado, `ReservaPublicaService.crearReservaPublica` (sin `@Transactional` en el método) aplica el límite de escritura por IP, las validaciones de entrada y `VerificadorTurnstile.verificar(token, ip)` con la IP recibida (`request.getRemoteAddr()`, sin cambios en el manejo de IP/proxy) **antes** de abrir la transacción explícita READ_COMMITTED con `TransactionTemplate` que envuelve el acceso a base de datos; así el HTTP a Cloudflare no retiene conexiones del pool. No guarda el token en base ni en auditoría.
- **Verificador real (`VerificadorTurnstileCloudflare`):** `POST` a `verify-url` con `application/x-www-form-urlencoded` (`secret`, `response`, `remoteip` si hay IP), timeouts de conexión/lectura de 5 s y parseo del JSON de respuesta (`success` booleano). Token nulo/vacío, mayor a 2048 caracteres o con formato inválido → `false` sin hacer HTTP. Error de red/HTTP/timeout/JSON inválido o `success` no verdadero → `false` (**fail-closed**), registrando solo un warning genérico sin token ni secreto.
- **Error en reserva:** token faltante o rechazado → **400** con `ApiError` `{ "mensaje": "No pudimos verificar que eres una persona. Actualiza la página e inténtalo de nuevo.", "codigo": "VERIFICACION_HUMANA_FALLIDA" }`; no se crea cita ni cliente.
- **Deshabilitado:** comportamiento idéntico al existente: no se exige `turnstileToken` y no se llama al verificador. En pruebas el verificador falso en memoria se activa con `app.publico.turnstile.verificador=fake` (configuración solo en `src/test`); `application-test.properties` deja `app.publico.turnstile.habilitado=false`.

## Pruebas

`src/test/java/...` cubre **296 pruebas** (todas en verde); `.\mvnw.cmd test` → 296 tests / 0 failures; `.\mvnw.cmd clean package` OK.

- **Pruebas nuevas de anti-abuso Turnstile (9):** `TurnstilePropertiesTest` (3, defaults/fail-fast/normalización), `VerificadorTurnstileCloudflareTest` (2, rechazo de tokens inválidos sin red y formulario urlencoded con/sin `remoteip`), `TurnstileReservaIntegracionTest` (3, sin token → 400 `VERIFICACION_HUMANA_FALLIDA` sin crear cita, token rechazado → 400, token válido → 201 y verificador recibe token + IP sin guardar el token en auditoría) y `TurnstileDeshabilitadoIntegracionTest` (1, deshabilitado no llama al verificador y la reserva sigue igual).

- **Pruebas nuevas de WhatsApp Fases 1–2 (32):** `CodigoWhatsAppServiceTest` (8), `WhatsAppPropertiesTest` (5), `YCloudWhatsAppClientTest` (5, incluye OTP directo con body + botón Copy code y el flag `boton-url-habilitado` solo para Utility), `WhatsAppOtpIntegracionTest` (10), `WhatsAppOtpRateLimitIntegracionTest` (2), `WhatsAppDeshabilitadoIntegracionTest` (1), `WhatsAppVerificacionDeshabilitadaIntegracionTest` (1). Cubren OTP/hash/expiración/intentos/cooldown/límites, payload YCloud, reserva con/sin verificación, bloqueo de confirmación, fallo del proveedor, deshabilitado y aislamiento de DTOs.
- **Pruebas nuevas de WhatsApp Fase 3 (40):** `FirmaWebhookYCloudTest` (5, unitarias de firma/tolerancia/múltiples `s`/formato), `NotificacionProgramacionIntegracionTest` (6, confirmación pública con recordatorios futuros, <24 h, <2 h, barbero, opt-out y citas manuales), `NotificacionCicloCitaIntegracionTest` (9, reprogramación panel/pública/same-time/pendiente, cancelación panel/pública, no-show, atender/finalizar, expiración), `NotificacionDespachoIntegracionTest` (6, orden/parámetros/botón, lotes >20, backoff 5/15 min y `FALLIDA`, error truncado, opt-out y revalidación de cita/inicio), `NotificacionDeshabilitadaIntegracionTest` (1), `WhatsAppWebhookIntegracionTest` (11, firma, 204/400/401/413, duplicados, estados/desorden, `failed`, wamid, inbound `BAJA`/`STOP`/`NO MÁS`, texto normal y ráfaga sin límite público), `WhatsAppWebhookDeshabilitadoIntegracionTest` (1, 404), `WhatsAppWebhookErrorPersistenciaIntegracionTest` (1, 503).

- **Nuevas de estadísticas del negocio (3, 24/12/2026):** `EstadisticasIntegracionTest` (reloj fijo 24/12/2026 21:30 Lima) valida: agregación de citas y fidelidad en el rango con límites UTC/hora local (`23:30` del 21 cuenta en el 21; `00:15` del 22 en el 22; `23:45` del 20 y `00:00` del 23 excluidas), solo `COMPLETADA` suma ingresos con precio snapshot (ej. `22.00`), ticket promedio, rankings por servicio/barbero, estados (7 en orden), origen, demanda por día de semana y hora, clientes nuevos vs. recurrentes (primera completada histórica), top clientes, sellos otorgados/descontados/visitas/premios y exclusión de otro negocio; el otro dueño solo ve lo suyo. Valida rango por defecto (1.º del mes a hoy local aunque en UTC ya sea el día siguiente), rango invertido, fecha faltante, 366 días permitidos vs. 367 rechazados, un solo día, fecha mal formada y permisos (401 sin sesión, 403 barbero, 200 dueño). Cubre además el JSON de la respuesta y la ausencia de migración nueva.
- **Cobertura V9:** `PantallaAdminIntegracionTest` valida `modoLigero` por defecto `false`, guardar `true`, conservarlo al omitirlo, volver a `false` y auditoría `pantalla.configurar`; `PantallaPublicaIntegracionTest` valida que el endpoint público exponga `modoLigero`. La verificación manual del modo ligero en la TV se hizo en el frontend (ver README del frontend).
- **Nuevas de vinculación de TV por código — V8 (4):**
  - `PantallaVinculacionIntegracionTest` (4, extiende `PublicoBaseIntegracionTest`, reloj mutable): la TV pide código/solicitud (43 chars) → `PENDIENTE` y el token de solicitud todavía no abre la agenda (404); el dueño aprueba con el código → `tieneEnlace` true sin exponer token/hash, la solicitud pasa a `APROBADA`, el mismo token abre la agenda y el enlace anterior queda 404; en base `token_hash = vinculacion_solicitud_hash = SHA-256(solicitud)`, código/vencimiento se limpian, `vinculacion_aprobada_en` queda y la auditoría `pantalla.vincular` no guarda token/hash; reusar el código → 400. Código incorrecto o formato inválido → 400 sin tocar la solicitud; con el reloj +11 min el estado pasa a `EXPIRADA`, aprobar → 400 y el token de solicitud sigue 404. Una solicitud nueva invalida la anterior (estado 404, código viejo 400); rotar el enlace invalida la solicitud aprobada. Permisos: sin sesión 401 (con CSRF válido), barbero 403, dueño sin CSRF 403.
- **Nuevas del bloque de cierre de demo (18):**
  - `ConfirmarBarberoIntegracionTest` (5): barbero confirma su `PENDIENTE` propia → 200 `CONFIRMADA` sin teléfono y auditoría `cita.confirmar` actor barbero; repetir 409 sin duplicar auditoría; cita de otro barbero o inexistente 404; estados distintos de `PENDIENTE` 409; dueño conserva confirmación admin y no puede usar endpoint barbero (403), barbero no puede usar admin (403), 401 sin sesión y 403 sin CSRF; reserva pública `PENDIENTE` confirmada por el barbero deja de expirar (control sin confirmar sí expira).
  - `YouTubeUrlTest` (4, unitarias): watch, youtu.be, shorts, embed, playlist y music (con query/trailing slash/URL-encoding), canonicalización a VIDEO/PLAYLIST + id; rechazo de dominios ajenos/sufijos, esquemas no http(s), falta de id/parámetros, puerto/userinfo, ids inválidos y >500; mensajes claros.
  - `PantallaAdminIntegracionTest` (4): GET crea default sin duplicar y sin token/hash; PUT valida/canonicaliza YouTube, nombre y `activa`, limpia con vacío/null, 400 sin cambios, auditoría `pantalla.configurar` sin tokens; enlace de 43 chars devuelto una vez, `token_hash` = SHA-256 hex ≠ token, rotar invalida el anterior (público 404) y audita `pantalla.rotar_enlace` sin token/hash; permisos 401/403/CSRF.
  - `PantallaPublicaIntegracionTest` (3, extiende `PublicoBaseIntegracionTest`): token válido → 200 con `Cache-Control: no-store`, negocio, fecha, todos los barberos activos, solo citas de hoy `CONFIRMADA`/`EN_ATENCION` ordenadas por inicio y barbero, nombre corto sin teléfonos/IDs/notas, YouTube normalizado, exclusión de otros estados/días y `youtube` null al limpiar; token inválido/inactivo/rotado → 404 genérico sin datos; rate limit 120/min → 429 con `Retry-After` e ignorando `X-Forwarded-For`.
  - `NegocioResenaIntegracionTest` (2): dueño lee/guarda/valida (http/https, máx 500, rechazo de javascript/data/ftp/etc y sin host), limpia con vacío/null/sin body, audita `negocio.configurar_resena` y expone `urlResena` en `/api/admin/negocio`; barbero obtiene la URL por `/api/barbero/negocio/resena` y `/api/barbero/perfil` aun con valor null, no puede editar (403), dueño no usa endpoint barbero (403), sin sesión 401, sin CSRF 403 y aislamiento entre negocios.
  - `BaseIntegracionTest` ahora limpia `pantalla` antes de las demás tablas; `AccionesCitaIntegracionTest` actualizado (confirmar cita ajena 404, `/api/barbero/citas/{id}/confirmar` ya existe, dueño 403 en endpoint barbero).
- **Existentes actualizadas (180):** incluyen la cobertura previa de Tajadas 1–6 (fidelidad, tarjeta, reserva pública, TV sin endpoints aún, etc.).

### Pruebas previas (Tajada 6)

- **Nuevas de Tajada 6 (34):**
  - `NombreCortoTest` (3, unitarias): nombre corto seguro (“María G.”, “Juan P.”, partículas), formato/alfabeto de credenciales sin ambiguos (0/O/1/I/L) y normalización de código.
  - `FidelidadBackfillIntegracionTest` (3): V6 aplicada; backfill crea configuración por negocio, tokens/códigos únicos para clientes históricos, un único `SELLO_CITA` (usuario NULL) por cita `COMPLETADA` con fecha `completado_en` y contexto; re-ejecutar no duplica ni pisa configuración/tokens; alta admin genera credenciales y consentimiento opcional; restricciones de base (config única, sellos 2–20, `cita_id` único, delta ≠ 0, tipo válido, clave única, token global único y código único por negocio); historial muestra `registradoPor` null para sistema.
  - `FidelidadConfigIntegracionTest` (3): defaults GET; PUT válido con recorte y auditoría `fidelidad.configurar`; validaciones 400 (sellos 1/21/null, nombre/premio vacíos o largos, activa null, body inválido); cambiar umbral no recalcula saldo y sí cambia `premioListo`; catálogo público con `fidelidad` y sin campos internos; permisos 401/403, aislamiento por negocio y CSRF.
  - `TarjetaPublicaIntegracionTest` (4): tarjeta por token con marca, nombre corto, saldo, premio, código y próxima cita con `gestionToken`; privacidad (sin teléfono, nombre completo, IDs, email ni otro cliente) y `no-store`; 404 genérico para token inválido/rotado; programa inactivo conserva saldo; 429 por IP (120/min) con `Retry-After`.
  - `QuieroMiTarjetaIntegracionTest` (4): teléfono nuevo 201 con token y cliente con `acepta_datos_en`, auditoría `tarjeta.crear_publica` usuario NULL sin credenciales; teléfono existente y bloqueado 200 genérico idéntico sin datos, sin cliente nuevo y sin auditoría; límite por teléfono 3/hora → 429; validaciones 400 (consentimiento, teléfono, nombre, body), slug 404, fidelidad inactiva 409, límite por IP 10/hora → 429; **carrera real** de dos altas simultáneas del mismo teléfono → un solo cliente, una 201 y una 200 genérica, una auditoría.
  - `ReservaPublicaTarjetaIntegracionTest` (2): reserva pública con cliente nuevo crea tarjeta y devuelve `tarjetaToken` en el 201 (abre la tarjeta con próxima cita); cliente existente no incluye `tarjetaToken` ni expone token/código y su tarjeta queda intacta.
  - `SellosCitaIntegracionTest` (4): finalizar como dueño crea `SELLO_CITA` con actor dueño, contexto, auditoría `sello.otorgar_cita`, ficha ampliada e historial con `registradoPor`; repetir 409 sin duplicar; finalizar como barbero de su cita deja actor barbero visible en el historial admin; programa inactivo no suma; evento de backfill se muestra sin actor (`registradoPor` null).
  - `VisitasSellosIntegracionTest` (4): visita dueño con contexto/actor/auditoría y replay idempotente 200; clave reutilizada en otro cliente 409; validaciones de clave/servicio/barbero/cliente ajeno; programa inactivo 409 (replay existente sigue 200); barbero con DTO acotado (claves exactas), `/api/barbero/servicios`, visita forzando su barbero de sesión aunque el body envíe otro, replay 200, historial admin “Leo (BARBERO)”; permisos cruzados 403/401 y CSRF; **concurrencia real** misma clave → un solo evento y una respuesta replay.
  - `AjustesYCanjesIntegracionTest` (3): ajuste +5/−2 con motivo, auditoría, historial descendente y actor dueño; saldo negativo 409 `SALDO_INSUFICIENTE`; deltas/motivos inválidos 400; permisos/aislamiento; ajuste permitido con programa inactivo. Canje descuenta N con nota, remanente, `PREMIO_NO_DISPONIBLE` 409, doble premio con remanente aún listo, canje con programa inactivo, permisos. **Concurrencia real** de dos canjes con saldo justo → 1 éxito y 1 409, un solo evento/auditoría.
  - `RotarYBuscarTarjetaIntegracionTest` (2): rotar invalida token/código anteriores (público 404, búsqueda staff 404), nuevos funcionan, auditoría `tarjeta.rotar` sin credenciales y permisos; búsqueda admin por token/código (minúsculas/espacios), DTO barbero con conjunto exacto de 7 campos, validaciones 400 (ambos/ninguno), 404, aislamiento entre negocios y 401/403.
  - `ListasFidelidadIntegracionTest` (1): contadores y filtros `premio_listo`, `a_un_sello`, `inactivos`, `todos`; criterio de inactividad a 60 días con alta/sello reciente; cambiar umbral no recalcula saldos; filtro inválido 400; permisos y aislamiento.
  - `DatosYSeedTest` (+1 = 15): el seed demo crea 7 clientes con token/código únicos, 1 configuración por defecto y 2 `SELLO_CITA` de sistema, sin auditorías ni bloqueos, y es idempotente.
  - Tests existentes actualizados: `CatalogoPublicoIntegracionTest` (bloque `fidelidad`), `ReservaPublicaIntegracionTest` (`tarjetaToken` presente en cliente nuevo y ausente en reutilización de cliente) y `BaseIntegracionTest` (limpia `evento_sello` y `tarjeta_fidelidad`).

- **Nuevas de Tajada 5 (38):**
  - `LimiteUsoServiceTest` (4, unitarias con reloj mutable): ventana deslizante y `Retry-After`, claves/ámbitos independientes, `reiniciar()`, máximo 0 desactiva.
  - `CalendarioIcsTest` (3, unitarias): VEVENT en UTC con CRLF, UID, resumen/ubicación escapados, estados (`TENTATIVE`/`CONFIRMED`/`CANCELLED`), sin teléfono; escape y plegado a 75 octetos UTF-8.
  - `PublicoDisponibilidadIntegracionTest` (5): antelación 60, granularidad 30/60, horizonte 30 (límite inclusive), días cerrados/sin horario, tramos partidos negocio ∩ barbero, bloqueos de negocio/barbero/otro barbero, citas `PENDIENTE`/`CONFIRMADA` ocupan y `COMPLETADA`/`CANCELADA` no; validaciones 400/404 (parámetros, fecha inválida, servicio/barbero inactivo o no habilitado, inexistentes o de otro negocio) y agenda inactiva 409 `AGENDA_INACTIVA`.
  - `ReservaPublicaIntegracionTest` (9): caso feliz 201 (`PENDIENTE`/`PUBLICA`, token 43 chars, retención `ahora+15`, snapshots, UTC en base, cliente nuevo con `acepta_datos_en`, auditoría `cita.crear_publica` con usuario NULL sin teléfono/token, slot ocupado en disponibilidad); reutilización de cliente existente completando consentimiento sin pisar nombre ni fecha previa; consentimiento/teléfono/nombre/campos inválidos 400; cliente bloqueado 409 neutro sin revelar datos; agenda inactiva/servicio-barbero inactivo/no habilitado/ajenos/slug inexistente; fuera de reglas (antelación, grilla, horario, horizonte, bloqueo, ocupado) y sin clientes huérfanos; tope por teléfono (default 1, configurable a 2, cancelar libera, pasada/`EN_ATENCION` no cuentan); **concurrencia real**: dos hilos al mismo horario → 1 creada / 1 `HORARIO_NO_DISPONIBLE` y una sola auditoría; mismo teléfono en distintos barberos (3 rondas con alta de cliente) → 1 activa / 1 `LIMITE_CITAS_ACTIVAS`.
  - `ExpiracionCitasIntegracionTest` (3): `PENDIENTE` vencida (límite inclusive) → `EXPIRADA`, libera horario público y del dueño, audita `cita.expirar` con usuario NULL, detalle sin retención y permite reservar de nuevo; `CONFIRMADA` y manual no expiran, `PENDIENTE` antes de vencer tampoco; el dueño lista la cita pública en `/api/admin/agenda` (con retención y sin `gestionToken`), el barbero la ve sin teléfono ni token, el dueño la confirma y el job ya no la expira.
  - `GestionCitaPublicaIntegracionTest` (11): detalle por token sin teléfono/IDs/token y flags en ventana (límite exacto y +1 min), `CONFIRMADA` omite retención y estados cerrados sin acciones; 404 genérico en todos los endpoints; disponibilidad de gestión excluye la propia cita, respeta antelación/otras citas y devuelve `[]` fuera de rango; reprogramar `PENDIENTE` renueva retención y audita con usuario NULL; reprogramar `CONFIRMADA` conserva estado y retención original; rechazos fuera de ventana, estados finales, hora ocupada/grilla/antelación/bloqueo/horizonte; agenda pausada bloquea reprogramar y disponibilidad de gestión pero permite ver/cancelar; cancelar con/sin motivo y motivo > 150; cancelar fuera de ventana/estados finales; `.ics` 200 `text/calendar; charset=utf-8` con attachment, DTSTART/DTEND UTC y sin teléfono.
  - `PublicoRateLimitIntegracionTest` (3, con umbrales bajos por propiedades): consulta por IP → 429 con `Retry-After`/`DEMASIADAS_SOLICITUDES` ignorando `X-Forwarded-For` y reinicio; escritura por IP contando solicitudes inválidas; límite por teléfono normalizado cambiando IP.
  - `CatalogoPublicoIntegracionTest` (3 existentes actualizadas): nuevos campos de agenda, horario real y ausencia de campos internos.
- **Existentes de Tajada 4 (26):**
  - `TelefonoPeruTest` (3, unitarias): formatos válidos (`9XXXXXXXX`, `+519XXXXXXXX`, `519XXXXXXXX`, con espacios/guiones/puntos/paréntesis) → `+51XXXXXXXXX`; rechazo de fijos, longitudes incorrectas, otro país y basura; helper de 9 dígitos.
  - `ClienteAdminIntegracionTest` (4, MockMvc + MySQL `barberia_test`, reloj fijo): alta normaliza nombre/teléfono y rechaza duplicados con otros formatos (409) e inválidos (400) y valida el body; búsqueda por nombre y por teléfono (con espacios, `+51`, comodines escapados), orden, `citasCount`, detalle con historial descendente; editar nombre/notas, bloquear/desbloquear idempotentes y auditoría con usuario admin; permisos (401/403/CSRF), aislamiento multi-negocio (404 y mismo teléfono permitido en otro negocio), cliente bloqueado no usable en citas (400) y ajeno → 404; desbloqueado crea cita 201.
  - `AgendaIntegracionTest` (2): agenda del dueño con citas de las 10:00, 11:00, 23:30 del día local, cita 00:15 del día siguiente y 23:45 del anterior asignadas al día correcto (UTC ↔ Lima verificados en base), forma JSON (`fecha`, `horaInicio`, `horaFin`, `barberos`, `citas`), filtro por `barberoId`, default hoy, domingo cierra 15:00, fecha inválida 400 y barbero ajeno 404; agenda del barbero solo con sus citas aunque envíe `barberoId` de otro, sin `cliente.telefono`, default hoy, 400 fecha inválida, dueño 403, barbero 403 en admin y 401 sin sesión.
  - `DisponibilidadAdminIntegracionTest` (3): horarios partidos negocio ∩ barbero, bloqueo de negocio, de Leo y de otro barbero, citas activas `CONFIRMADA`/`PENDIENTE`/`EN_ATENCION` que ocupan y terminales `COMPLETADA`/`CANCELADA` que no, cancelación libera hora, servicio de 40 min cambia las horas; ignora antelación 600 y horizonte 1 (fecha a 6 meses), granularidades 15/30/60, fecha pasada y día cerrado → `[]`, bloqueo total → `[]`; parámetros faltantes (400), fecha inválida (400), servicio/barbero inexistente o de otro negocio (404), inactivos y no habilitado (400), permisos 401/403.
  - `CitaManualIntegracionTest` (4): cita feliz 201 (`CONFIRMADA`, `ADMIN`, snapshots, precio/duración, `fin = inicio + duración`, UTC en base), inicio exactamente igual a ahora sin grilla, inicio en el pasado 400, inmutabilidad de snapshots al editar el servicio, auditoría `cita.crear` con usuario admin; rechazos 400/404 por fuera de horario (incluido domingo), horario de barbero estrecho, bloqueo de negocio (bordes permitidos), bloqueo de barbero (otro barbero libre), servicio/barbero inactivo, no habilitado, IDs inexistentes o de otro negocio, validación del body y fecha mal formada; solapes: `CRUCE_NO_PERMITIDO` con y sin `forzarCruce`, aviso → `CRUCE_AUN_NO_LLEGA` (con `cruces`: citaId, clienteNombre, inicio, fin) y `forzarCruce=true` → 201, mezcla aviso + sin aviso → `CRUCE_NO_PERMITIDO` aunque se fuerce, ambas con aviso → 201 forzando, borde permitido, citas `COMPLETADA`/`CANCELADA`/`NO_ASISTIO` no bloquean, `PENDIENTE` (aun con aviso) no se puede cruzar; **concurrencia real**: dos hilos con `CitaService.crear` simultáneos para el mismo barbero y rango → exactamente una cita creada, un 201 lógico y un `CruceCitaException` `CRUCE_NO_PERMITIDO`, una sola auditoría.
  - `ReprogramarCitaIntegracionTest` (3): reprogramar válido conserva estado y snapshots, UTC actualizado, auditoría con `inicioAnterior`/`inicio`; misma hora permitida (excluye la propia cita); `PENDIENTE` sigue `PENDIENTE`; otro día; body inválido 400 y cita inexistente 404; solape sin aviso `CRUCE_NO_PERMITIDO`, con aviso `CRUCE_AUN_NO_LLEGA` → `forzarCruce=true` 200; pasado, fuera de horario y bloqueo 400 sin mover la cita; `EN_ATENCION`, `COMPLETADA`, `CANCELADA`, `NO_ASISTIO` → 409 sin cambios.
  - `AccionesCitaIntegracionTest` (4, reloj mutable): `PENDIENTE` → confirmar → aviso (se refresca al repetir, no cambia estado) → atender (conserva aviso como antecedente) → finalizar; transiciones inválidas y doble acción 409; auditoría en orden con usuario admin; no asistió incrementa `no_show_total` y `ultimo_no_show_en` del cliente y se refleja en la ficha, dos inasistencias suman, sobre `EN_ATENCION`/`CANCELADA` 409 y sobre `CONFIRMADA` con aviso permitido; cancelar con motivo (trim), motivo vacío/ausente/body ausente → `null`, motivo > 200 → 400, desde `PENDIENTE`; `volver-a-espera` limpia `inicioAtencionEn`, permite volver a atender y audita; barbero: aviso/atender/finalizar/no-asistio sobre sus citas propias con auditoría de su usuario y sin teléfono en la respuesta, 409 en transición inválida, cita de otro barbero o de otro negocio → 404 sin tocarla, 403 en todos los endpoints admin, rutas de dueño bajo `/api/barbero` → 404, dueño en acciones de barbero → 403, sin sesión 401 y sin CSRF 403.
  - `BorradoProtegidoIntegracionTest` (2): `DELETE` de servicio o barbero con citas → 409 con mensaje claro y sin borrar la cita; sin citas → 204 (y cascada de horario/vínculos del barbero).
  - `DatosYSeedTest` (+1 = 14): `seedDemoCreaClientesYCitasDeHoySinSolapesYConEstadosVariados` verifica 7 clientes con teléfonos `+5190000000x`, 8 citas del día local con reloj fijo (domingo 20/12/2026) dentro de 10:00–15:00, duración coherente, 2 completadas, 1 en atención, 5 confirmadas, 1 con aviso, presencia de Leo/Dani/Santi, sin solapes por barbero e idempotencia al repetir el seed.
- **Existentes de Tajadas 1–3 (82):** `AgendaConfiguracionIntegracionTest` (4), `HorarioAgendaIntegracionTest` (5), `BloqueoAgendaIntegracionTest` (4), `CalculadoraDisponibilidadTest` (16), `DatosYSeedTest` (13 previas), `AuthIntegracionTest` (12), `SesionCookieRealTest` (1), `IntentosLoginServiceTest` (5), `ServicioAdminIntegracionTest` (7), `BarberoAdminIntegracionTest` (8), `RolesAislamientoIntegracionTest` (4), `CatalogoPublicoIntegracionTest` (3). `BaseIntegracionTest` limpia ahora `auditoria`, `cita` y `cliente` antes de las tablas previas respetando las FKs.

## Decisiones y limitaciones (Tajadas 1–6)

- **Reserva pública `PENDIENTE`/`PUBLICA` con retención y token (D-30):** `gestion_token` es un token aleatorio de 32 bytes en base64url sin padding (43 caracteres, `CHAR(43) ascii_bin` único) que solo se entrega en la respuesta `201` de creación; nunca se expone en admin/barbero ni en el detalle. La reserva retiene `retencion_hasta = ahora + retencion_min`; en esta fase **no hay auto-confirmación ni WhatsApp**: el dueño confirma desde el panel (acción `confirmar` existente) o el barbero de la cita desde su agenda (`POST /api/barbero/citas/{id}/confirmar`) y el job deja de expirarla. El `.ics` se genera en UTC con UID basado en el token.
- **Disponibilidad pública (D-31):** `DisponibilidadPublicaService` reutiliza `CalculadoraDisponibilidad` con los parámetros del negocio (`granularidadMin`, `antelacionMinimaMin`, `horizonteDias`), horario negocio ∩ barbero, bloqueos y citas activas reales (`PENDIENTE`, `CONFIRMADA`, `EN_ATENCION`). Al reprogramar se excluye la propia cita. La agenda pública inactiva bloquea disponibilidad pública, crear reserva y reprogramar/disponibilidad de gestión (409 `AGENDA_INACTIVA`), pero permite ver el detalle, cancelar y descargar el `.ics`.
- **Concurrencia de la reserva pública (D-32):** escrituras con `@Transactional(isolation = READ_COMMITTED)` para evitar gap locks entre barberos distintos; se bloquea el barbero (`FOR UPDATE`), se revalidan solapes con lectura bloqueante y se resuelve el cliente con un upsert atómico sobre `uk_cliente_negocio_telefono` + `SELECT … FOR UPDATE` de su fila. Así el mismo horario no se duplica y dos reservas simultáneas del mismo teléfono (aun con barberos distintos) no superan `max_citas_activas_telefono`. El tope cuenta `PENDIENTE`/`CONFIRMADA` con `fin > ahora`. Probado con hilos reales.
- **Gestión por token y ventana (RN-07, D-33):** `puedeReprogramar` y `puedeCancelar` se calculan con `ahora <= inicio - ventana_cancelacion_min`. Reprogramar conserva el estado y renueva la retención solo si sigue `PENDIENTE`; cancelar guarda `"Cancelada por el cliente"[: motivo]`. Los endpoints de token usan 404 genérico `"Enlace no válido"`. Auditorías `cita.crear_publica`, `cita.reprogramar_publica`, `cita.cancelar_publica` y `cita.expirar` con `usuario_id NULL`.
- **Job de expiración (D-34):** `ExpiracionCitasService.expirarVencidas()` (invocable en pruebas con `Instant`) + `ExpiracionCitasScheduler` `@Scheduled` cada 60 s con `@Profile("!test")`; el perfil de pruebas no registra el scheduler. Pasa `PENDIENTE` con `retencion_hasta <= ahora` a `EXPIRADA` (límite inclusive), sin tocar `CONFIRMADA`.
- **Límites de uso en memoria (D-35):** `LimiteUsoService` (ventana deslizante, reloj inyectable, `reiniciar()`) + `LimitesPublicos`: 120 consultas/min por IP, 20 escrituras/10 min por IP y 8 creaciones/10 min por teléfono (configurables). IP = `request.getRemoteAddr()`; nunca `X-Forwarded-For`. 429 con `Retry-After` y `DEMASIADAS_SOLICITUDES`. **Limitación:** estado local de un solo nodo; para varias instancias haría falta un almacén compartido (Redis/Bucket4j) y, si se despliega detrás de un proxy, configurar `server.forward-headers-strategy` de forma controlada. Sin Turnstile/captcha todavía (deuda RF-SE-03).
- **CSRF:** `/api/publico/**` está exceptuado del filtro CSRF porque no usa sesión ni cookies; el panel mantiene cookie + `X-XSRF-TOKEN`. La API pública no confía en `X-Forwarded-For` para límites.
- **Fechas en hora local del negocio:** toda la API de agenda/citas/disponibilidad usa `YYYY-MM-DD` y `YYYY-MM-DDTHH:mm` en la zona del negocio (`America/Lima`) sin offset; la base guarda UTC y convierte con `TiempoNegocio`. La UI usa helpers con `Intl.DateTimeFormat` y zona `America/Lima` (nunca `toISOString().slice(0,10)` para "hoy").
- **Anti-solape real:** `POST /api/admin/citas` y `/reprogramar` bloquean la fila del barbero (`SELECT … FOR UPDATE`) y hacen la lectura de citas solapadas también con bloqueo para ver siempre lo último confirmado; dos peticiones simultáneas para el mismo barbero y rango producen exactamente una cita y un 409 `CRUCE_NO_PERMITIDO` (probado con hilos reales).
- **Cruces con "aún no llega":** solo se permite cruzar citas `CONFIRMADA` con `aviso_no_llega_en` no nulo y con `forzarCruce=true`; si hay mezcla con citas sin aviso, `PENDIENTE` o `EN_ATENCION`, se responde `CRUCE_NO_PERMITIDO` aunque se fuerce. La UI del dueño muestra los `cruces` y ofrece "Continuar igual" solo para `CRUCE_AUN_NO_LLEGA`.
- **Estados terminales no ocupan:** `COMPLETADA`, `NO_ASISTIO`, `CANCELADA` y `EXPIRADA` no bloquean solapes ni aparecen como ocupadas en disponibilidad. `PENDIENTE`, `CONFIRMADA` y `EN_ATENCION` sí ocupan.
- **Cita manual sin grilla ni antelación:** la creación manual acepta cualquier minuto `HH:mm` dentro del horario y a partir de `ahora` local; la disponibilidad del dueño sí respeta la granularidad del negocio para sugerir horas, con antelación 0 y sin horizonte.
- **`crear` y `reprogramar` no validan servicio/barbero activos en reprogramación:** crear exige servicio y barbero activos y habilitados. Reprogramar una cita existente valida futuro, horario, bloqueos y solape, pero no vuelve a exigir que el servicio/barbero sigan activos (la cita ya existe y conserva sus snapshots).
- **`no-asistio` solo desde `CONFIRMADA`:** en `EN_ATENCION` primero se usa `volver-a-espera` si fue un error. `no_show_total` es un contador acumulado; el umbral de no-shows / `requiere_aprobacion` y el bloqueo automático llegarán en una tajada posterior (el cliente bloqueado sí se rechaza ya en la reserva pública).
- **Sello al finalizar (Tajada 6):** `finalizar` (dueño o barbero de su cita) pasa la cita a `COMPLETADA`, registra `completado_en` y crea `SELLO_CITA` (+1, único por `cita_id`) en la misma transacción con `usuario_id` = quien finaliza; si `tarjeta_fidelidad.activa = false` no suma. La lógica de sellos vive en `SelloService`. `gestion_token` y `retencion_hasta` ya existen desde la V5 (Tajada 5).
- **Fidelidad (Tajada 6, D-36/D-37):** saldo = `SUM(delta)`; cambiar `sellos_requeridos` no recalcula saldos; `evento_sello` es inmutable; visitas con `claveIdempotencia` única (replay 200, clave de otro cliente 409); ajustes/canje solo dueño con `FOR UPDATE` en `READ_COMMITTED`; canje permitido con programa inactivo; visitas y “Quiero mi tarjeta” bloqueadas con `FIDELIDAD_INACTIVA` (409). La tarjeta pública nunca expone teléfono del cliente, IDs internos ni datos de otros clientes; `tarjeta_token`/`tarjeta_codigo` se rotan desde la ficha y el anterior queda inválido al instante; el QR contiene solo la URL `/b/{slug}/tarjeta/{token}`. “Quiero mi tarjeta” responde igual para teléfono existente o bloqueado (sin revelar tarjeta ajena) y resuelve carreras con `INSERT IGNORE` sobre el teléfono único. Límites nuevos: 10/hora IP y 3/hora teléfono para “Quiero mi tarjeta” (además de 120/min IP para leer tarjetas). Sin recuperación por código/WhatsApp todavía (fase 2): si el cliente pierde el link, el staff le comparte el link/QR o rota el acceso. `acepta_datos_en` se registra en “Quiero mi tarjeta”, reserva pública y alta exprés con consentimiento.
- **Cita manual nace `CONFIRMADA` con `origen ADMIN`:** no hay retención ni aprobación para citas del panel. La acción `confirmar` confirma las reservas públicas `PENDIENTE` creadas en la Tajada 5 (y el job deja de expirarlas).
- **Cliente bloqueado:** responde **400** al intentar crearle una cita; bloquear/desbloquear son idempotentes (no duplican auditoría) y no cancelan citas existentes.
- **Teléfonos:** solo celulares peruanos de 9 dígitos que empiezan con 9; no se aceptan fijos. `cliente.telefono_e164` guarda `+51XXXXXXXXX`.
- **Borrado protegido:** servicios y barberos con citas asociadas devuelven 409; la alternativa es `activo=false` (desactivar). Un barbero con acceso también devuelve 409.
- **Auditoría:** `usuario_id` usa `ON DELETE SET NULL` para conservar el registro si se eliminara un usuario; no hay endpoint de borrado de usuarios. `datos_json` se serializa con un helper mínimo (mapas/listas/strings/números/booleanos) y se guarda en columna JSON de MySQL.
- **Multi-negocio:** todos los endpoints filtran por el negocio de la sesión; un cliente, cita, servicio, barbero, bloqueo o configuración de otro negocio responde 404 (o 400 para referencias dentro de un body) sin revelar si existe.
- **Seed demo:** crea clientes/citas solo si el negocio no tiene ni clientes ni citas (`count == 0` en ambas). Si el negocio ya tiene clientes o citas, no agrega nada. No crea bloqueos demo. En `test` y `prod` no corre.
- **Errores:** cualquier `DataIntegrityViolationException` no traducida responde 409 genérico sin filtrar detalles de la base; las validaciones de negocio se traducen a 400/404/409 con mensaje claro antes de tocar la base.
- **Deuda / próximas tajadas (actualizado tras el bloque de cierre de demo):** WhatsApp, recuperación de tarjeta por código, auto-confirmación y reseña automática (fase 2 / Tajada 7); TV completa con emparejamiento por código, SSE, heartbeat y múltiples pantallas (quedó solo la TV simple real con enlace rotable); Turnstile/captcha en reserva pública; límites de uso compartidos si hay más de un nodo; limpieza/retención de tokens viejos (hoy quedan en la cita/tarjeta/pantalla como historial); endpoint para revocar acceso de barbero; login por correo único (multi-negocio necesitará slug); bloqueos recurrentes/feriados; reprogramación pública no revalida que servicio/barbero sigan activos (igual que el panel); `requiere_aprobacion` por no-shows; no hay endpoint para listar clientes desde el barbero (por diseño); el canje no exige motivo (la nota es opcional); los eventos de `evento_sello` no se borran ni editan (la baja por Ley 29733 es procedimiento aparte); el modal de reseña no se muestra tras “Registrar visita (+1)” en escáner; YouTube y la pantalla completa dependen del navegador/kiosco y de la red del local.

## Avisos de reservas pendientes y link de gesti?n en el .ics (21/12/2026)

- **`GET /api/admin/citas/pendientes`** (`DUENO`) y **`GET /api/barbero/citas/pendientes`** (`BARBERO`, solo sus citas): devuelven un array de reservas p?blicas `PENDIENTE` **vigentes** (inicio futuro y retenci?n no vencida), ordenadas por inicio:
  ```json
  [{
    "id": 24,
    "inicio": "2026-12-22T10:00",
    "fin": "2026-12-22T10:30",
    "retencionHasta": "2026-12-21T21:00",
    "clienteNombre": "Diego M.",
    "servicioNombre": "Corte cl?sico",
    "barberoNombre": "Leo"
  }]
  ```
  Fechas en hora local del negocio; sin tel?fono ni IDs de cliente. Excluye vencidas, pasadas y estados distintos de `PENDIENTE`; 401 sin sesi?n, 403 rol equivocado. Implementado en `ReservaPendienteService` + `ReservaPendienteDto` + `CitaRepository.pendientesVigentes*`; tests en `ReservasPendientesIntegracionTest`.
- **`.ics` con link de gesti?n:** `CalendarioIcs.generar(..., urlGestion)` agrega `URL:?/b/{slug}/cita/{token}` y una l?nea en `DESCRIPTION` con el link de gesti?n. El controller arma la URL base con `ServletUriComponentsBuilder.fromCurrentContextPath()` (en prod detr?s de proxy, configurar `server.forward-headers-strategy=framework` para respetar `X-Forwarded-*`); si no hay base queda el comportamiento anterior. Tests actualizados (`CalendarioIcsTest`, `GestionCitaPublicaIntegracionTest`).
- **Pruebas:** **201 pruebas backend** en verde (`mvnw test`), incluidas las 3 nuevas (2 de pendientes + 1 de ICS con link). El reporte de TV y el resto de endpoints no cambian.

## Arquitectura y estructura

El backend sigue la misma organizaci?n por capas que los dem?s proyectos (como `Contactos`): paquetes por responsabilidad t?cnica en lugar de paquetes por feature. El flujo de una petici?n es:

`Controller` (HTTP, roles/CSRF, valida el body) ? `Service` (reglas de negocio, transacciones, bloqueos) ? `Repository` (Spring Data JPA) ? `Model` (entidades y enums). Los `DTO` (records de request/response) a?slan la API; las excepciones de dominio viven en `exception` y las traduce `GlobalExceptionHandler`; `security`/`config` concentran sesi?n, CSRF y propiedades; `util`/`validation` tienen helpers puros y validadores; `bootstrap` tiene los runners de arranque (seed/backfill).

```text
backend/
?? pom.xml / mvnw / mvnw.cmd / .mvn/wrapper
?? .env.example / .gitignore / README.md
?? src/
   ?? main/java/pe/terandigital/barberia/
   ?  ?? BarberiaBackendApplication.java
   ?  ?? bootstrap/       DemoDataSeeder, FidelidadBackfillRunner
   ?  ?? config/          AppProperties, LimitesPublicos, SecurityConfig
   ?  ?? controller/      19 controllers REST: AuthController, NegocioController, ServicioController,
   ?  ?                   BarberoController, BarberoPerfilController, ClienteController,
   ?  ?                   CitaAdminController, CitaBarberoController, FidelidadController,
   ?  ?                   SelloAdminController, SelloBarberoController, TarjetaPublicaController,
   ?  ?                   CatalogoPublicoController, ReservaPublicaController, PantallaAdminController,
   ?  ?                   PantallaPublicaController, ConfiguracionAgendaController,
   ?  ?                   HorarioAgendaController, BloqueoAgendaController
   ?  ?? dto/             69 records request/response/DTO (auth, citas, clientes, agenda, fidelidad,
   ?  ?                   tarjeta, pantalla, negocio, p?blico, rese?a, etc.) + ApiError + TarjetaCredenciales
   ?  ?? exception/       11 clases: excepciones de dominio + GlobalExceptionHandler
   ?  ?                   (ConflictoException, ConflictoConCodigoException, DemasiadasSolicitudesException,
   ?  ?                   RecursoNoEncontradoException, SolicitudInvalidaException, CruceCitaException,
   ?  ?                   CredencialesInvalidasException, DemasiadosIntentosException, NoAutenticadoException,
   ?  ?                   NegocioNoEncontradoException)
   ?  ?? model/           17 entidades/enums JPA: Negocio, Usuario, RolUsuario, Barbero, Servicio,
   ?  ?                   HorarioNegocio, HorarioBarbero, Bloqueo, Cliente, Cita, EstadoCita, OrigenCita,
   ?  ?                   Auditoria, TarjetaFidelidad, EventoSello, TipoEventoSello, Pantalla
   ?  ?? repository/      13 interfaces Spring Data: NegocioRepository, UsuarioRepository, BarberoRepository,
   ?  ?                   ServicioRepository, HorarioNegocioRepository, HorarioBarberoRepository,
   ?  ?                   BloqueoRepository, ClienteRepository, CitaRepository, AuditoriaRepository,
   ?  ?                   TarjetaFidelidadRepository, EventoSelloRepository, PantallaRepository
   ?  ?? security/        UsuarioPrincipal, RestAuthenticationEntryPoint, RestAccessDeniedHandler
   ?  ?? service/         24 servicios (+ ExpiracionCitasScheduler @Profile("!test")): AuthService,
   ?  ?                   UsuarioActualService, IntentosLoginService, NegocioResenaService, BarberoService,
   ?  ?                   ServicioService, ConfiguracionAgendaService, HorarioAgendaService,
   ?  ?                   BloqueoAgendaService, ClienteService, CitaService, ExpiracionCitasService,
   ?  ?                   AuditoriaService, CatalogoPublicoService, DisponibilidadPublicaService,
   ?  ?                   ReservaPublicaService, LimiteUsoService, FidelidadService, SelloService,
   ?  ?                   TarjetaCredencialService, TarjetaPublicaService, FidelidadBackfillService,
   ?  ?                   PantallaService
   ?  ?? util/            CalculadoraDisponibilidad, CalendarioIcs, NombreCorto, TiempoNegocio,
   ?  ?                   TokenPantalla, YouTubeUrl
   ?  ?? validation/      @GranularidadValida + validator, TelefonoPeru
   ?? main/resources/ application.properties (app.publico: expiraci?n y l?mites), application-dev.properties,
   ?                  application-prod.properties,
   ?                  db/migration/V1__crear_negocio_y_usuario_admin.sql,
   ?                  db/migration/V2__crear_servicios_barberos_y_usuario.sql,
   ?                  db/migration/V3__horarios_bloqueos_y_configuracion_agenda.sql,
   ?                  db/migration/V4__clientes_citas_y_auditoria.sql,
   ?                  db/migration/V5__reserva_publica_gestion_y_retencion.sql,
   ?                  db/migration/V6__fidelidad_tarjeta_web.sql,
   ?                  db/migration/V7__demo_tv_y_resena.sql
   ?? test/           application-test.properties + soporte (ApiPruebaSoporte, BaseIntegracionTest, MutableClock,
                      RelojMutableConfig, PublicoBaseIntegracionTest, FidelidadBaseIntegracionTest) y pruebas
                      agrupadas por dominio funcional (agenda/, auth/, barbero/, cita/, cliente/, datos/,
                      disponibilidad/, fidelidad/, negocio/, pantalla/, publico/, roles/, servicio/)
```

> **Reorganizaci?n 21/12/2026:** se movieron las 171 clases de `main` desde paquetes por feature (`agenda/`, `auth/`, `cita/`, `fidelidad/`, etc.) a esta estructura por capas; APIs, tablas y comportamiento no cambian. Las pruebas siguen agrupadas por dominio funcional para legibilidad. Backup previo en `archivo/backend-src-antes-reorganizacion-2026-12-21/` (+ ZIP).
