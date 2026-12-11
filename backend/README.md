# PedidosVoz - Backend

API REST + Socket.io para el sistema de pedidos por voz.

## Correr en local con Docker

```bash
cp .env.example .env                  # credenciales de Postgres (raiz del repo)
cp backend/.env.example backend/.env  # JWT_SECRET, ADMIN_KEY, etc.

docker compose up --build
```

**Importante**: `DB_NAME`/`DB_USER`/`DB_PASSWORD` de `backend/.env` se ignoran al correr con `docker-compose.yml` — `docker-compose.yml` los inyecta el mismo desde el `.env` de la raiz para que backend y Postgres siempre usen las mismas credenciales. Si cambias la contraseña, hazlo en el `.env` de la raiz.

Esto levanta PostgreSQL (con el esquema de `src/db/init.sql` ya aplicado) y el backend en `http://localhost:3000`.

Para crear una mesera de prueba una vez que los contenedores estén arriba:

```bash
docker compose exec backend npm run seed
```

### Aplicar cambios de esquema a una base de datos ya existente

`src/db/init.sql` solo se aplica en un volumen nuevo. Si ya tienes datos y se agregan columnas nuevas (como `turno`/`numero_turno`), aplica la migracion idempotente:

```bash
docker compose exec -T postgres psql -U "$DB_USER" -d "$DB_NAME" -f - < backend/src/db/migrate.sql
```

## Correr sin Docker (desarrollo)

```bash
cd backend
npm install
cp .env.example .env
npm run dev
```

Requiere una instancia de PostgreSQL accesible con las variables de `.env`, y el esquema de `src/db/init.sql` aplicado manualmente:

```bash
psql "$DATABASE_URL" -f src/db/init.sql
```

## Endpoints

### Auth

- `POST /api/auth/registro` — **usado por la app Android**. Autoregistro con nombre y la **clave de meseras**, sin password personal.
  Body: `{ "nombre": "Juana Perez", "clave": "..." }` → `{ token, mesera }`. El `usuario` se genera automaticamente (slug del nombre + sufijo si ya existe) y el token dura 180 dias. Clave incorrecta: 403; sin clave: 403 si se exigen las claves (ver [Claves del personal](#claves-del-personal)); 429 tras 10 claves incorrectas desde la misma IP en 15 minutos.
- `POST /api/auth/cocina` — body `{ "clave": "..." }` (clave de cocina) → `{ token }` de 180 dias. Lo usan el tablero web, el historial y el Modo cocina de la app.
- `GET /api/auth/estado` — publico: `{ exigir_claves: true|false }`.
- `POST /api/auth/register` — crea una mesera con usuario/password (pensado para un futuro panel de administracion, la app no lo usa). Requiere header `x-admin-key: <ADMIN_KEY>`.
  Body: `{ "nombre": "Juana Perez", "usuario": "juana", "password": "..." }`
- `POST /api/auth/login` — usuario/password (idem, no usado por la app). Body: `{ "usuario": "juana", "password": "..." }` → `{ token, mesera }`

### Pedidos

- `POST /api/pedidos` — crea un pedido (usado por la app Android). Requiere `Authorization: Bearer <token de mesera>`. El numero se calcula dentro de una transaccion con `pg_advisory_xact_lock`, para que pedidos simultaneos no repitan numero.
  Body: `{ "texto_pedido": "una arepa con queso y un cafe con leche" }`. La respuesta incluye `turno` (`"desayuno"` o `"almuerzo"`, segun la hora local y el corte configurado en `TURNO_ALMUERZO_DESDE`) y `numero_turno` (correlativo que reinicia en 1 en cada turno y cada dia).
- `GET /api/pedidos?estado=pendiente&fecha=2026-09-19` — **clave de cocina**. Lista pedidos (usado por la pantalla web: tablero con `estado=pendiente`, historial con `estado=listo`). Filtros opcionales.
- `PATCH /api/pedidos/:id/listo` — **clave de cocina**. Marca un pedido como listo (usado por la pantalla de cocina). Guarda `listo_en` con la fecha/hora local de despacho.

### Apartados

Un pedido es **apartado** si la mesera empieza el dictado con "apartado ..." / "apartar ..." (el backend quita esa palabra y el "de"), o si llega con `apartado: true`. Los apartados no consumen `numero_turno` (queda en 0): tienen su propio `numero_apartado`, que reinicia cada dia. `GET /api/pedidos` acepta `apartado=true|false` para separarlos. Se marcan listos con el mismo `PATCH /api/pedidos/:id/listo`.

### Menu del dia y pedidos online

- `GET /api/menu` — publico. Items del menu de hoy con `agotado` (calculado contra la tabla `agotados` del dia, por coincidencia de palabras) e `imagen_url`.
- `POST /api/menu/pedido-online` — publico. Body: `{ nombre, celular, hora_para: "HH:MM", almuerzos: [{ items: [id, ...] }, ...] }`. Cada almuerzo se guarda como un apartado (`origen: online`, mesera `Mesera_Online`) con su propio `numero_apartado`. Rechaza items agotados/inactivos. Limite: `MAX_ONLINE_POR_IP` (3) almuerzos por IP por dia (429). `req.ip` depende de `TRUST_PROXY` (2 = Caddy + nginx).
- Administrador (header `x-admin-key: <ADMIN_KEY>`): `GET /api/menu?todos=1`, `POST /api/menu/items`, `PUT /api/menu/items/:id`, `DELETE /api/menu/items/:id`, `POST /api/menu/items/:id/agotado` (`{ agotado: true|false }`). Las imagenes se envian en base64 (`imagen_base64`, `imagen_mime`; max 2 MB) y se guardan en la base de datos.

### Platos agotados

- `POST /api/agotados` — usado por el Modo cocina de la app Android (voz: "se acabo X" / "se termino X" / "ya no hay X"). Requiere la clave de cocina (`Authorization: Bearer <token de cocina>`).
  Body: `{ "nombre_plato": "sopa de arroz" }`.
- `GET /api/agotados?fecha=2026-10-15` — lista los platos marcados agotados en esa fecha (por defecto hoy). Usado por la app de la mesera antes de enviar un pedido. Los registros son por dia: al dia siguiente ya no aparecen (no hace falta "reponerlos" manualmente).
- `GET /api/agotados/estado` — `{ almuerzo_agotado, agotados: [...] }` del dia. La app de la mesera lo consulta cada 4 s. `almuerzo_agotado` es true si cocina dijo "se acabo el almuerzo" (se guarda como `almuerzo`, sin duplicar) **y** el turno actual es almuerzo. Mientras sea true, `POST /api/pedidos` (incluidos apartados) y `POST /api/menu/pedido-online` responden `409 { codigo: "almuerzo_agotado" }`.
- `POST /api/agotados/reabrir` — body `{ nombre_plato }` ("ya hay almuerzo", "volvio el cerdo"). Requiere la clave de cocina. Borra los agotados de hoy que coincidan (404 si no habia) y emite `agotado:reabierto`. `GET /api/agotados` y `GET /api/agotados/estado` siguen publicos.

### Tiempo real (Socket.io)

Los eventos con datos de pedidos (`pedido:nuevo`, `pedido:listo`) van solo a la sala `personal`: se entra con el token de cocina (`io({ auth: { token } })`). `agotado:*` y `menu:actualizado` son publicos.

- Evento `pedido:nuevo` — se emite al crear un pedido, con el pedido completo.
- Evento `pedido:listo` — se emite al marcar un pedido listo, con `{ id }`.
- Evento `agotado:nuevo` — se emite al marcar un plato agotado, con el registro completo.
- Evento `menu:actualizado` — el administrador cambio el menu (las paginas abiertas lo recargan).
- `pedido:nuevo` tambien se emite para apartados (el pedido trae `apartado: true`).

## Claves del personal

Dos claves distintas, en `backend/.env` (mira y cambialas ahi; el contenedor se recrea para tomar el cambio):

- `CLAVE_MESERAS` — la escribe cada mesera al registrarse en la app.
- `CLAVE_COCINA` — la escriben el tablero web, el historial y el Modo cocina. Protege `GET /api/pedidos`, marcar listo, `POST /api/agotados` (y `/reabrir`) y los eventos de Socket.io con pedidos.
- `EXIGIR_CLAVES` — `true` las exige. `false` es el **modo transicion**: acepta las claves pero no las exige (las rutas de cocina siguen abiertas y las apps viejas funcionan). Con `true` el backend no arranca si falta alguna clave.

Los tokens llevan una huella de la clave con la que se emitieron: **cambiar una clave invalida los tokens anteriores** (esa gente tendra que volver a escribirla). Con `EXIGIR_CLAVES=true` tambien dejan de valer los tokens de meseras emitidos sin clave. Los pedidos online (`/api/menu/pedido-online`) y `admin-menu` (`x-admin-key`) no usan estas claves.

## Variables de entorno

Ver `.env.example`.
