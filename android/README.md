# PedidosVoz - Android

App Kotlin (Jetpack Compose) para que las meseras dicten el pedido por voz.

## Flujo

1. **Registro por nombre**: al abrir la app por primera vez, la mesera solo escribe su nombre y la app llama a `POST /api/auth/registro` con la **clave de meseras guardada en el telefono** (ver [Configurar telefono](#configurar-telefono-claves)). Si el servidor rechaza la sesion guardada (401: sesion anterior a las claves o clave cambiada), la app se vuelve a registrar en silencio con el mismo nombre y la clave guardada y reintenta el envio; solo vuelve a la pantalla de registro (conservando el texto dictado) si falta la clave o el servidor la rechaza. El backend crea la cuenta y devuelve un token JWT de larga duracion (180 dias) que se guarda cifrado en el dispositivo (`EncryptedSharedPreferences`) — no vuelve a pedir el nombre hasta que alguien presione "Salir" (util si varias meseras comparten un mismo telefono/tablet).
2. **Pantalla de pedido**: boton de microfono grande que usa `SpeechRecognizer` de Android para dictar el pedido.
3. El texto reconocido se muestra editable para corregirlo antes de enviarlo.
4. Al presionar "Enviar pedido" se llama a `POST /api/pedidos` con el token de la mesera. El backend lo emite por Socket.io y aparece en el tablero web al instante, junto con el nombre de quien lo hizo.

## Modo cocina

Desde la pantalla de registro, el enlace "Modo cocina" entra a una pantalla separada pensada para un celular/tablet en la cocina, sin necesidad de registrarse:

- **Clave de cocina**: la app usa la clave guardada en el telefono (Configurar telefono) para obtener un token en `/api/auth/cocina` y lo guarda cifrado; las llamadas de cocina (listar, marcar listo, agotar, reabrir) lo envian. Si el servidor rechaza el token se vuelve a pedir en silencio; solo aparece el cuadro "Clave de cocina" si no hay clave guardada o ya no sirve.
- **Microfono en escucha continua** (`VoiceRecognizer` con `continuo = true`): tras cada resultado o error se reinicia solo (con una pausa de 400ms) en vez de detenerse, para que cocina tenga las manos completamente libres.
- Al reconocer una frase, `CocinaViewModel.extraerNumeroPedido` busca un numero (digito o palabra en espanol: "uno".."treinta") en el texto reconocido, y si hay un pedido pendiente con ese `numero_turno`, lo marca como listo automaticamente (`PATCH /api/pedidos/:id/listo`) — decir "pedido tres listo" o simplemente "tres" funciona igual.
- La lista de pedidos pendientes se muestra en pantalla (sondeada cada 4 segundos vía `GET /api/pedidos?estado=pendiente`, sin Socket.io en el cliente Android) con un boton "Pedido #N listo" por si el reconocimiento de voz falla o hay mucho ruido — sirve como respaldo tactil y como pantalla de cocina por si misma.
- "Salir" detiene el microfono y el sondeo, y vuelve a la pantalla de registro.

## Apartados

- **Mesera**: si dicta "apartado de arroz, carne de cerdo, arveja, platano y ensalada", el backend lo reconoce por la palabra inicial y lo guarda como apartado (la app muestra "Apartado #N enviado").
- **Cocina**: la lista muestra los apartados aparte (`GET /api/pedidos?estado=pendiente&apartado=true`) y la lista normal solo trae `apartado=false`. Decir **"apartado 3 listo"** marca ese apartado como listo. Cada 10 minutos, si hay apartados sin atender, `CocinaViewModel` lo recuerda por voz (`Anunciador`).

## Aviso de plato agotado

Cuando cocina dice **"se acabó X"**, **"se terminó X"** o **"ya no hay X"** en Modo cocina, `CocinaViewModel` detecta la frase disparadora, toma lo que sigue como nombre del plato y llama a `POST /api/agotados` (en vez de interpretarlo como "pedido # listo").

Antes de enviar un pedido, la app de la mesera (`PedidoViewModel.enviarPedido`) consulta `GET /api/agotados` y compara el texto dictado contra cada plato agotado del dia (`voice/TextoUtil.kt`: coincide si el 60% o más de las palabras significativas del nombre del plato aparecen en el pedido). Si hay coincidencia:

- Se **anuncia por voz** ("Ya no hay [plato]") usando `voice/Anunciador.kt` (ElevenLabs, ver abajo).
- Se muestra un dialogo con las opciones **"Editar"** (vuelve al texto para corregirlo) o **"Enviar igual"** (lo manda de todas formas, por si la mesera confirma con el cliente que esta bien).

Los platos agotados son por dia — al dia siguiente dejan de aplicar solos, sin que nadie tenga que "reponerlos".

## Voz (texto a voz nativo de Android)

El aviso de agotado se dice con `android.speech.tts.TextToSpeech`, el motor nativo de Android, en `Locale("es", "CO")` (con fallback a `Locale("es")` si el telefono no tiene esa variante instalada).

Se probo primero ElevenLabs (mismo servicio que el proyecto `AsistentePersonal`), pero resulto que **ninguna voz en espanol es realmente gratis por API**: las voces "premade" garantizadas en el plan gratis son todas en ingles (acento americano/britanico/australiano — sonaban "gringas" leyendo espanol), y las voces en espanol de su biblioteca compartida (incluida una colombiana, "Anie") devuelven `402 Payment Required` al usarlas via API sin plan pago o sin comprar creditos. Por eso se cambio al motor nativo: gratis, funciona offline, y usa la voz en espanol que ya tenga instalada el telefono (la mayoria de equipos Android la traen o la descargan solos la primera vez que hace falta).

## Manos libres (headset Bluetooth)

`SpeechRecognizer` no enruta el audio a un headset Bluetooth conectado automaticamente. `voice/BluetoothScoHelper.kt` activa el modo SCO del `AudioManager` y espera la confirmacion de conexion (con un timeout de 3s como respaldo) antes de empezar a escuchar, para que la mesera pueda dictar el pedido con el manos libres puesto. Si no hay headset conectado, usa el microfono del telefono normalmente.

## Configurar el servidor

La URL del backend es configurable desde la pantalla de registro ("Configurar servidor"), se guarda en el dispositivo. Por defecto apunta a `http://10.0.2.2:3000/` (alias del emulador de Android hacia el backend corriendo en la maquina host vía Docker).

Para un dispositivo fisico en la misma red que el backend en desarrollo, usar la IP de la maquina (ej. `http://192.168.1.50:3000/`).

**En producción, usar `https://pedidoavoz.duckdns.org/`** (nota la barra final) — el backend esta desplegado en Oracle Cloud detras de HTTPS (ver [../deploy/shared-caddy.md](../deploy/shared-caddy.md)), no en el puerto 3000 directo. Las peticiones `api/...` de la app llegan a `nginx`, que las reenvia al backend internamente, igual que en local.

**Nota de seguridad**: el manifest tiene `usesCleartextTraffic="true"` para permitir HTTP plano solo hacia el backend de desarrollo (`10.0.2.2` o una IP local). El endpoint de producción ya usa HTTPS real.

## Compilar

Requiere Android Studio (o el SDK + JDK 17 por linea de comandos) con `compileSdk`/`platform android-35` instalado.

```bash
cd android
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

Para instalar en un emulador o dispositivo conectado:

```bash
./gradlew installDebug
```

Las meseras no necesitan que nadie les cree una cuenta de antemano: se registran ellas mismas la primera vez que abren la app, solo con su nombre.

`POST /api/auth/register` (protegido con `ADMIN_KEY`) y `POST /api/auth/login` (usuario+contrasena) siguen existiendo en el backend para un eventual panel de administracion, pero la app de Android ya no los usa.

## Estado de las pruebas

Compilado y verificado en el emulador `Pixel_6_API_35` (arranca, la pantalla de registro renderiza correctamente con el campo de nombre y el boton). El entorno de desarrollo usado para este commit no tenia aceleracion grafica disponible para el emulador, asi que el flujo interactivo completo (registro, dictado por voz, manos libres) no se pudo probar de punta a punta ahi — falta validarlo en un emulador con GPU o, mejor, en un dispositivo Android fisico real (recomendado especialmente para el dictado por voz y el headset Bluetooth).

## Actualizacion desde el servidor (sin Google Play)

Todas las pantallas muestran abajo "Versión X" (`versionName`), para comprobar que cada celular se actualizo.

Al abrir (o volver a) la app, `ActualizacionViewModel` lee `https://pedidoavoz.duckdns.org/descargas/version.json`. Si su `versionCode` es mayor que el instalado, muestra un dialogo; al tocar "Instalar", `data/Actualizador.kt` descarga el APK, comprueba su SHA-256 y abre el instalador de Android. La primera vez cada celular debe permitir instalar apps desde PedidosVoz. La direccion es fija (HTTPS de produccion) y no usa el servidor configurable.

### Firma

Todas las versiones deben firmarse con la **misma llave**; si se pierde, hay que desinstalar la app en cada celular. `android/keystore.properties` (ignorado por git) indica donde esta:

```properties
storeFile=C:/ruta/fuera/del/repo/pedidosavoz.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Sin ese archivo, `assembleRelease` produce un APK sin firmar y `publicarApk` falla a proposito.

### Publicar una version

1. Subir `versionCode` (y `versionName`) en `app/build.gradle.kts`.
2. `./gradlew publicarApk` — deja `pedidosavoz-N.apk` y `version.json` en `deploy/apk/`.
3. Copiarlos al servidor (primero el APK, despues `version.json`):

```bash
scp deploy/apk/pedidosavoz-N.apk ubuntu@<servidor>:pedidosavoz/deploy/apk/
scp deploy/apk/version.json ubuntu@<servidor>:pedidosavoz/deploy/apk/
```

Android no permite volver a una version anterior: un error se corrige publicando un `versionCode` mayor.

## Configurar telefono (claves)

Las claves **no van dentro del APK** (se descarga publico). Al preparar cada telefono: en la pantalla de registro, **Configurar telefono** → escribir la clave de meseras y, si ese telefono usa Modo cocina, la de cocina → Guardar. Quedan cifradas en el telefono (`EncryptedSharedPreferences`) y sobreviven a "Salir" y al cambio de mesera. Un campo vacio conserva la clave anterior; "Borrar las claves guardadas" las quita. Sin la clave de meseras guardada, la app no deja registrarse y lo avisa. Si la clave cambia en el servidor, la app lo dice y se escribe la nueva en la misma pantalla.

## Versiones

- **1.2.0**: claves de meseras y de cocina (ver [backend/README.md](../backend/README.md#claves-del-personal)). El backend las acepta antes de exigirlas (`EXIGIR_CLAVES=false`).
- **1.2.1**: las claves se guardan una vez por telefono (pantalla Configurar telefono) en vez de pedirse al registrarse.
