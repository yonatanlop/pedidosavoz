# PedidosVoz - Web

Pantalla de pedidos / cocina: HTML + CSS + JS plano (sin build step), servido por nginx.

nginx cumple dos roles:

1. Sirve los archivos estáticos (`public/`).
2. Actúa como reverse proxy hacia el backend para `/api/*` y `/socket.io/*` (ver `nginx.conf`), así el navegador solo habla con un origen y no hay que lidiar con CORS ni configurar URLs por entorno.

El tablero y el historial piden la **clave de cocina** (`public/auth.js`) cuando el servidor la exige: la cambian por un token en `/api/auth/cocina` y lo guardan en el navegador; si la clave cambia, vuelven a pedirla. `pedir.html` y `admin-menu.html` no la usan.

Dos paginas, en lista vertical (no en grilla), mostrando "Desayuno #N" o "Almuerzo #N" segun el turno del pedido:

- **`index.html`** (tablero, `public/app.js`) — carga los pedidos pendientes al iniciar (`GET /api/pedidos?estado=pendiente`), se conecta por Socket.io y agrega/quita tarjetas en tiempo real (`pedido:nuevo`, `pedido:listo`), y al presionar "Pedido #N listo" en una tarjeta llama `PATCH /api/pedidos/:id/listo`.
  El tablero tiene dos zonas: pendientes a la izquierda y **Apartados** en la columna lateral derecha (con hora, cuanto falta, y color amarillo/rojo cuando se acerca o pasa la hora). Cada 10 minutos, si hay apartados sin atender, muestra un banner y suena un pitido + aviso por voz (hay que pulsar "Activar avisos" una vez por sesion porque el navegador bloquea el audio hasta que haya un clic).
- **`pedir.html`** (`pedir.js`) — publica, **sin enlace desde el tablero**. El cliente arma su almuerzo tocando fotos (lo agotado sale deshabilitado), puede agregar varios almuerzos, y deja nombre, celular y hora. Cada almuerzo queda como un apartado. La hora se elige con un reloj (hora, luego minutos de 5 en 5, AM/PM) y al backend viaja en 24 h. Todas las horas que se muestran usan `hora.js` (`formatHora12`, formato AM/PM).
- **`admin-menu.html`** (`admin-menu.js`) — tampoco enlazada. Pide la `ADMIN_KEY`; permite agregar platos con foto (se reduce a 800 px en el navegador antes de subirla), ponerlos/quitarlos del menu de hoy y marcarlos agotados. Tiene boton "Cerrar sesion" y cierra sola tras 5 minutos sin actividad.
- **`historial.html`** (`public/historial.js`) — pedidos ya atendidos (`GET /api/pedidos?estado=listo&fecha=YYYY-MM-DD`) de un dia elegido con un selector de fecha (por defecto hoy), mostrando la hora en que se creo y la hora en que quedo despachado cada pedido. Se actualiza solo si estas viendo el dia de hoy y llega un `pedido:listo` nuevo. **Aca es donde se consultan los registros de pedidos ya atendidos.**

Ambas paginas se enlazan entre si desde la barra superior.

El numero de pedido (`numero_turno`) y el turno (`turno`: `desayuno`/`almuerzo`) los calcula el backend segun la hora local y el corte configurado en `TURNO_ALMUERZO_DESDE` (ver `backend/.env.example`) — reinician en 1 en cada turno y cada dia.

## Correr en local

```bash
docker compose up --build web backend postgres
```

Abrir `http://localhost:8090` (tablero) y `http://localhost:8090/historial.html` (historial) — puerto configurado en el `docker-compose.yml` raíz.

## Desarrollo sin Docker

```bash
cd web
npm install   # solo para obtener el bundle de socket.io-client
```

Como es HTML/JS plano, para desarrollo rápido también se puede abrir `public/index.html` con un servidor estático que apunte el proxy de `/api` y `/socket.io` al backend (por ejemplo `vite` o `live-server` con proxy), o simplemente usar Docker como arriba.
