# App Android de Esmeralda — diseño

Fecha: 2026-12-06 · Autor del encargo: Carlos (Kai) · Estado: aprobado por Carlos (decisiones de Carlos incluidas: congelar en segundo plano; avisos al instante con Firebase; sesión de Access a 1 mes ya aplicada)

## Para qué

Carlos juega a Pokémon Esmeralda online (web `https://poke.crove.cc`, ROM en un emulador en el navegador) desde su Android como PWA. Problemas de hoy: si la pestaña pasa a segundo plano Android la puede matar y se pierde lo no subido (esta mañana perdió una partida por cerrar antes de que se subiera a la nube); el panel de admin solo se puede usar abriendo Chrome; no hay notificaciones; y quiere que moverse en la vida real (pasos, gimnasio) dé recompensas en el juego, al estilo Pokéwalker (la recompensa estrella será un Zygarde que empieza en 1 célula y crece, fuera de la ley de «un legendario, un dueño»; las recompensas se diseñan aparte, después de comprobar que los pasos llegan).

La app es para quien la instale; de momento solo Carlos. Su hermano sigue con la PWA y nada de lo que existe debe romperse para él.

## Objetivos

1. Jugar dentro de una app propia, con la misma web y la misma sesión, sin que Android la mate en segundo plano.
2. Que la partida guardada nunca se pierda por cerrar la app.
3. Pasos y sesiones de ejercicio de Health Connect llegan al servidor del juego, por día.
4. Notificaciones del juego (reto, incursión nueva, regalo recibido…).
5. Panel de admin dentro de la app y acciones rápidas desde una notificación.
6. Pantalla doble estilo NDS (juego arriba, abajo a elegir: mapa con tu posición, equipo o chat) y vibración.
7. Actualizarse fácil: GitHub compila la APK y la app avisa cuando hay versión nueva.

## Fuera de alcance

- Las recompensas por pasos (células de Zygarde, etc.): diseño aparte cuando los pasos ya lleguen.
- Publicar en Google Play.
- iOS.

## Anti-objetivos (fracaso aunque «funcione»)

- Romper la PWA o el juego para quien no tenga la app.
- Que el juego dentro de la app vaya peor que en Chrome (lag, audio, controles).
- Pedir login cada dos por tres.
- Meter ROMs, partidas o secretos en el repo.

## Enfoques considerados

1. **App nativa Kotlin con WebView propio + servicio en primer plano** (elegido). Control total: inyectar la sesión, segundo plano, puente JS↔nativo, Health Connect, notificaciones, pantalla doble.
2. Trusted Web Activity (la web en Chrome a pantalla completa + parte nativa): login y rendimiento idénticos a la PWA, pero el juego vive en Chrome y la app no controla su segundo plano ni la pantalla doble. Descartado por eso.
3. Capacitor u otro framework híbrido: otra capa sin ganar nada (el juego ya es web); el segundo plano y Health Connect siguen siendo nativos. Descartado.

## Cómo funciona

### Login (Cloudflare Access)

La web está detrás de Cloudflare Access (login con Google). Google bloquea el login dentro de WebViews, así que:

1. Sin sesión guardada, la app abre una Custom Tab de Chrome en `https://poke.crove.cc/apk/login`.
2. Esa ruta del Worker (protegida por Access como todo el dominio) recibe la cabecera `Cf-Access-Jwt-Assertion`, la verifica (ya existe `verifyAccessJwt` en `src/worker.js` de esmeralda-web) y redirige a `esmeralda://login#jwt=<token>&exp=<epoch>`.
3. La app captura el deep link, guarda el JWT cifrado (EncryptedSharedPreferences) y lo pone como cookie `CF_Authorization` del dominio en el `CookieManager` del WebView. Las peticiones nativas (OkHttp) usan la misma cookie.
4. Cuando falte poco para `exp` (o una petición devuelva la página de login de Access), se repite el paso 1. Si Chrome ya tiene sesión de Access, es un ir y volver de un segundo.

Confirmado con la IA de Cloudflare (2026-12-06), leyendo la configuración real de la app de Access «Esmeralda» (destino: el Worker `esmeralda-web`, cubre poke.crove.cc y mmo.crove.cc): el JWT no está atado al navegador; con «Binding cookie» desactivada, SameSite None y sin «Cookie Path attribute», el `CF_Authorization` puesto a mano vale en WebView y OkHttp (cookie `Domain=poke.crove.cc; Path=/; Secure`). Esas tres opciones NO deben cambiarse. El JWT no se puede renovar desde el Worker: al caducar, otra vez por Chrome. Carlos sube la duración de sesión de la app y la global a 1 mes. Service Tokens descartados (la organización tiene `strict_service_token_auth`: perderían la identidad del usuario). Plan B solo si algo falla: app de Access con Bypass en `/api/app/*` y token propio del Worker.

### Juego en la app

- Una Activity con un WebView a pantalla completa que carga `https://poke.crove.cc/`. Ajustes del WebView equivalentes a Chrome: JS, DOM storage, IndexedDB, autoplay de audio sin gesto, aceleración por hardware, orientación libre.
- La web detecta la app solo por `window.EsmApp` (interfaz JS inyectada); no hay parámetros en la URL. Sin `EsmApp`, la web funciona exactamente igual que en Chrome.
- Servicio en primer plano («Esmeralda en marcha», notificación fija con botón «Cerrar») mientras la app esté abierta, para que Android no mate el proceso. Decidido por Carlos: con la app no visible el juego se congela y se desconecta del mundo online (como hoy en Chrome); no se pierde nada y al volver sigue donde estaba y se reconecta.

### Guardado a prueba de cierres (también para la PWA)

En esmeralda-web (`public/js/main.js`):
- Subir la partida en cuanto el juego termina de guardar (no esperar a varios segundos de estabilidad) y escribirla también en el almacenamiento local al momento.
- Indicador «☁️ Subiendo partida…» hasta «Partida guardada en la nube».
- `beforeunload` pide confirmación si queda algo sin subir (PWA y Chrome).
- En la app: al ir a segundo plano o al pulsar «Cerrar» en la notificación, la app pide a la web (`EsmApp` → JS) que suba lo pendiente y espera su confirmación (máx. 10 s) antes de cerrar.

### Puente JS ↔ app (`window.EsmApp`)

Métodos expuestos por la app (todos opcionales para la web: si no existe `EsmApp`, la web hace lo de siempre):
`version()`, `vibra(ms)`, `notifica(titulo, texto, canal)`, `pasos()` (JSON de días pendientes), `pasosConfirmados(json)`, `guardadoListo()`, `pantalla()` (simple | doble), `abreAdmin()`.

### Pasos y ejercicio (Health Connect)

- Permisos de lectura: `Steps`, `ExerciseSession` (y `ActiveCaloriesBurned` si es gratis pedirlo).
- WorkManager cada 15 min (mínimo de Android) y al abrir la app: lee por día (zona horaria del móvil) los pasos agregados y las sesiones de ejercicio (tipo, duración) de los últimos 7 días; los manda con OkHttp a `POST /api/app/pasos` `{dias:[{fecha:'YYYY-MM-DD', pasos, ejercicio:[{tipo, min}]}]}`. El servidor guarda el máximo por día (idempotente) en el DO (`pasos:<id>:<fecha>`).
- La web muestra al entrar «🚶 +8.432 pasos desde la última vez» y el panel de admin tiene el historial por jugador.
- Si Health Connect no está instalado, la app lo explica y abre su página en Play.

### Notificaciones (Firebase Cloud Messaging)

- Carlos ya tiene un proyecto de Firebase (lo usaba para su app del MMO). En él se registra la app Android (paquete `cc.crove.esmeralda`) y se descarga `google-services.json`, que va como secreto del repo (no en el código) y el workflow lo coloca al compilar.
- La app obtiene su token de FCM y lo registra en `POST /api/app/fcm` (guardado por jugador en el DO).
- El Worker envía con la API HTTP v1 de FCM usando una cuenta de servicio de ese proyecto (su JSON va como secreto del Worker `FCM_SA`); el Worker firma el JWT de la cuenta de servicio para pedir el token de OAuth.
- Avisos al instante para: regalo recibido en el buzón, reto del Campeón, incursión nueva del día, mensaje de chat directo, y avisos de admin. Canales: Retos, Incursiones, Regalos, Chat, Admin.
- Si FCM falla o no está configurado, no pasa nada: el resto de la app funciona igual.

### Admin

- Pestaña/segunda Activity con WebView en `https://poke.crove.cc/admin/` (misma cookie).
- Solo admins (lo decide el servidor como ahora). Acciones rápidas en una notificación persistente opcional: «Forzar incursión», «Abrir panel», usando la API de admin existente.

### Pantalla doble estilo NDS

- Opción en la app (y en la web, guardada por dispositivo): «Pantalla: simple / doble».
- Doble: el canvas del juego arriba ocupando el ancho; abajo un panel con pestañas: Mapa de Hoenn con tu posición (se lee la posición/mapa del puente de la ROM que ya usa la web), Equipo, Chat. Los controles táctiles pasan a una franja compacta o se ocultan si hay mando.
- Es sobre todo trabajo de la web (CSS/JS) para que también funcione en una tablet en Chrome.

### Vibración

Botones táctiles (10 ms), golpe recibido en combate y bumpers del pinball (vía `EsmApp.vibra`). Desactivable.

### Compilación y actualizaciones

- Repo privado `Kasugchi/esmeralda-apk`. Gradle (Kotlin DSL), minSdk 28, targetSdk 35.
- GitHub Actions: en cada push a `main` compila la APK release firmada y crea una Release `vX.Y.Z` con el `.apk` adjunto (se descarga desde el móvil).
- Clave de firma: se genera una vez, se guarda como secretos del repo (`KEYSTORE_B64`, contraseñas) y nunca en el código; así cada versión se instala encima de la anterior.
- La app mira la última Release al abrirse y ofrece «Hay versión nueva» con enlace de descarga. Como el repo es privado, la consulta y descarga de Releases necesitan un token: en su lugar el Worker de esmeralda-web sirve `GET /apk/ultima` (versión + URL firmada en R2 donde el workflow sube el APK). Decisión: el workflow sube el APK al bucket R2 del juego y el Worker lo sirve protegido por Access.

### Barra de menú inferior (pedido por Carlos, 2026-12-06)

- En la app, una barra fija abajo con iconos: Chat, Mapa, Equipo, Opciones (el menú ☰ de la web) y, para admins, Admin. Sustituye al botón ☰ flotante y al botón de chat de la web dentro de la app.
- Cada icono abre el panel correspondiente de la web (la web expone `window.esmAbre(seccion)`); en pantalla doble, la sección elegida se muestra en la mitad de abajo en vez de como ventana.
- Fuera de la app (Chrome/PWA) la web se queda como está.

## Fases (cada una se instala y se prueba)

1. Base: login por Chrome, juego en la app, servicio en primer plano, guardado a prueba de cierres (web + app), compilación y actualización.
2. Health Connect (pasos y ejercicio) + notificaciones con Firebase.
3. Admin en la app + acciones rápidas.
4. Pantalla doble estilo NDS + vibración.

## Restricciones

- Todo en español. Nada de ROMs, partidas ni secretos en el repo.
- Nada de lo que hay en esmeralda-web debe romperse para la PWA; los cambios de la web son opcionales según exista `window.EsmApp`.
- Probar antes de publicar: la APK se prueba al menos compilando y con pruebas unitarias en CI; Carlos la prueba en su móvil (aquí no hay emulador de Android).

## Lo que decide quien lo construya

Estructura de paquetes, librerías concretas (OkHttp, WorkManager, AndroidX Health Connect, EncryptedSharedPreferences), iconos (generar uno a partir del icono de la web), textos exactos de la app.
