# Revisión — Tareas 3, 4 y 5 de la Fase 1 (2026-12-06)

Revisado: `fase1` (022cd62, 51aec4b) contra el plan `docs/superpowers/plans/2026-12-06-fase1.md`, el diseño y las decisiones posteriores del controlador (`state` aleatorio devuelto por el Worker; actualizaciones = abrir la última Release en Chrome). CI verde (compila, 19 pruebas). Sin SDK aquí: revisión de lectura.

## Spec

- **Tarea 3 ✅** — `Config` con las tres constantes, versión `1.0.<run_number>`, WebView a pantalla completa con JS, DOM storage, database, autoplay y aceleración por hardware; solo `poke.crove.cc` dentro, el resto a Chrome; workflow con JDK 17, pruebas + release firmada, debug sin secretos, Release solo en `main`, artifact fuera de `main`; icono a partir de la PWA; README. Atrás → menú (en vez de minimizar directamente): cambio aceptable, lo permite la Tarea 5 («menú del sistema»).
- **Tarea 4 ✅** — `Sesion` (`parseDeepLink`, `valida`, `caducaPronto`), EncryptedSharedPreferences, cookie `CF_Authorization; Domain=poke.crove.cc; Path=/; Secure` antes de cargar, como mucho 1 intento automático, `cloudflareaccess.com` = sesión caducada. Desviaciones justificadas: `parseDeepLink(uri, stateEsperado)` por la decisión del `state`, y el caso `jwt=a.b.c` del plan ahora da null por la comprobación de `aud`/`iss` (más estricto que el plan).
- **Tarea 5 ✅** — `EsmApp` con `version`, `vibra` (0–500), `guardadoListo` (solo ok/nada/error), `buscaActualizacion`; servicio `specialUse` con su propiedad; `onStop` → `esmSubeYa()`; «Cerrar» espera hasta 10 s y avisa si no hay confirmación; «Buscar actualización» abre `releases/latest`. La espera usa un canal propio (`subidaParaCerrar`) en vez de `guardadoListo`: mejor que el plan (evita cerrar por una subida anterior).

## Lo que está bien (comprobado)

- JWT: no se registra en ningún log; depuración del WebView solo en debug (`MainActivity.kt:378`); `allowBackup=false`; secretos de CI por `env`, nunca con `echo`.
- Deep link: no se puede inyectar una sesión desde otra app — `state` de 32 bytes, de un solo uso, comparación en tiempo constante, más `aud`/`iss`/`exp`/`email` contra la carga (`Sesion.kt:40-84`).
- WebView: `targetSdk 35` ⇒ `allowFileAccess` falso por defecto; contenido mixto bloqueado por defecto; errores TLS cancelados (no se sobreescribe `onReceivedSslError`); marco principal fuera de `https://poke.crove.cc` → Chrome (`MainActivity.kt:399-410`).
- Sin bucles: el intento automático se guarda en el estado de la Activity; si se cancela la Custom Tab, `onPause`/`onResume` lo detectan (`:532-543`) y sale la pantalla con botón; `sesionCaducada` no relanza si ya hay un login en curso; respaldo en `onPageStarted` para la redirección que devuelve el service worker.
- Proceso del WebView caído → `recreate()` y vuelve a cargar (`:424-434`); sin red al abrir lo cubre el service worker de la web (navegación → `index.html` de la caché).
- Servicio: `FOREGROUND_SERVICE_SPECIAL_USE` + `foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`; `startForeground` con tipo en 34+; `START_NOT_STICKY`; se para con «Cerrar», al acabar la Activity y en `onTaskRemoved`; arranque en segundo plano no permitido capturado y reintentado en `onResume`.
- `onStop`: solo `webView.onPause()`, nunca `pauseTimers()`, así que `esmSubeYa()` corre (Chromium la frena algo en oculto, pero `fetch` y las promesas siguen).
- Hilos: `@JavascriptInterface` → `Handler` del hilo principal (`PuenteJs.kt:31-51`); `evaluateJavascript` siempre desde el hilo principal (`onStop`, menú y `onStartCommand` del servicio). `alCerrar` estático se limpia en `onDestroy` (`:569`); `cierreAgotado` se quita; el WebView se destruye.
- Workflow: Release solo con `push` a `main` y firma (`apk.yml:95`), `apksigner verify`; artifact en el resto.

## Critical

Ninguno.

## Important

1. **Quitar la app de recientes puede cortar la subida en curso** — `MainActivity.kt:567-575` + `ServicioJuego.kt:71-74`. Al deslizarla, `onDestroy` (con `isFinishing`) para el servicio y hace `webView.destroy()` al momento, y `onTaskRemoved` hace `stopSelf()`: la subida que lanzó `onStop` uno o dos segundos antes se aborta. La copia local sigue y la web la reintentará al volver, pero es el gesto de «cerrar» más habitual y el objetivo 2 del diseño es que cerrar no deje la nube atrás. Propuesta: en `onDestroy` con `isFinishing` y sin cierre ya hecho por «Cerrar», sacar el WebView de la vista pero no destruirlo; lanzar `JS_SUBE_PARA_CERRAR` y destruirlo y parar el servicio al recibir `subidaParaCerrar` o a los 10 s (el servicio en primer plano mantiene vivo el proceso mientras tanto), y en `onTaskRemoved` no hacer `stopSelf()` si hay una espera en curso.
2. **Al volver a la app con el proceso vivo no se comprueba si la sesión ha caducado** — `MainActivity.kt:528-538`. El servicio puede mantener el proceso días o semanas; al volver no pasa por `onCreate`/`arranca()`, así que con el JWT caducado el juego sigue en pantalla, pero las llamadas a `/api` fallan (Access no redirige un `fetch`) y la partida se queda «sin subir». No es un bucle ni se pierde nada, pero choca con el punto 1 del Review Focus («caducado … al abrir la app»). Propuesta: en `onResume`, si el juego está en pantalla y `!Sesion.valida(d, ahora)` (o `caducaPronto`, una vez), lanzar la misma renovación que `arranca()` (Chrome; la cookie se cambia sin recargar, como ya se hace).

## Minor

1. `MainActivity.kt:180-190` — un `esmeralda://login` suelto (de cualquier app o web) sin login en curso borra el `state` y tapa el juego con «El inicio de sesión no es válido…». No inyecta nada, pero molesta y puede estropear un login real en curso. Si `almacen.state()` es null, ignorar el enlace sin tocar la pantalla.
2. Esquema propio: otra app instalada que registre `esmeralda://login` podría recibir el JWT (Android mostraría el selector). El `state` impide inyectar, no robar. Aceptable para uso personal; a futuro, App Links `https://poke.crove.cc/apk/vuelta` con `assetlinks.json`.
3. `AndroidManifest.xml:11` — desde Android 12, `allowBackup=false` no impide la transferencia entre dispositivos; la base de cookies del WebView (con el JWT en claro) iría al móvil nuevo. Añadir `dataExtractionRules` que lo excluya (o asumirlo). Nota: el JWT vive en claro en la base de cookies del WebView, así que EncryptedSharedPreferences protege poco más.
4. `MainActivity.kt:381-390` — fijar explícitamente `allowFileAccess = false` y `allowContentAccess = false` (hoy solo el primero es falso por defecto).
5. `PuenteJs` se expone también a iframes de otros orígenes; `subidaParaCerrar('ok')` desde un iframe adelantaría el cierre. Riesgo bajo (la web no carga iframes ajenos); se podría comprobar en `subidaParaCerrar` con un token de un solo uso metido en `JS_SUBE_PARA_CERRAR`.
6. `MainActivity.kt:424-434` — si el proceso del WebView muere durante la espera de «Cerrar», el `recreate()` pierde el cierre (la app vuelve a abrir el juego).
7. Con la pantalla de login visible (sesión caducada a mitad) el servicio sigue en primer plano indefinidamente; podría pararse al mostrar el login si no hay juego cargado.
8. Sin `onReceivedError`: si no hay red en el primer arranque (service worker aún sin instalar) sale la página de error de Chromium sin botón de reintentar (solo Atrás → menú → Cerrar).
9. `pidePermisoAvisosUnaVez`: si se deniega no hay forma en la app de volver a pedirlo; «Cerrar» sigue en el menú, así que vale.
10. Workflow: `permissions: contents: write` a nivel de workflow (también PR); bastaría a nivel del paso o job de Release. Volver a ejecutar un run de `main` falla en `gh release create` (la etiqueta ya existe). En `main` sin secretos no se sube ni artifact.
11. Aviso para Carlos: una APK debug (clave de depuración aleatoria del runner) no se instala encima de la firmada ni al revés; desinstalar borra el IndexedDB local (partidas no subidas). Instalar solo las firmadas una vez existan los secretos.

## Veredicto

**Aprobado con cambios.** La spec de las tres tareas se cumple y la seguridad básica está bien (sin inyección de sesión, sin fugas en logs/CI, WebView cerrado al dominio). Antes de unir a `main` conviene resolver los dos Important (subida cortada al quitar de recientes; sesión caducada al volver con el proceso vivo); los Minor pueden ir después.

---

## Re-revisión (diff `/tmp/rev-apk2.diff`, CI verde)

Alcance: I1, I2, Minor 1, 3 y 4, y permisos del workflow por job. Busco además fugas, servicios zombis y bucles.

### I1 — quitar de recientes espera la subida: ✅ resuelto

- `MainActivity.onDestroy`: con `isFinishing`, sin cierre hecho y con el juego cargado (o a medio «Cerrar»), saca el WebView de la vista sin destruirlo. Después pone la notificación «Guardando la partida…», lanza `JS_SUBE_PARA_CERRAR` (sin repetirla si ya había un «Cerrar» en marcha) y deja el temporizador de 10 s. `terminaDeVerdad()` sabe cuándo la Activity ya está destruida (`isDestroyed`): entonces destruye el WebView y para el servicio solo si no hay otra Activity (`alCerrar == null`).
- Si la web ya estaba subiendo, `esmSubeYa()` devuelve la promesa de esa subida (`web-camp/public/js/main.js:639-640`, rama `apk-fase1`). Así, la llamada de cierre espera a la subida que lanzó `onStop` en vez de devolver «nada» antes de tiempo. Bien.
- `ServicioJuego.onTaskRemoved` llega antes o después del `onDestroy` de la Activity; en los dos casos aplaza la parada (red de seguridad de 15 s > 10 s) si hay Activity o guardado en curso. Si no, para al momento (pantalla de login). `onDestroy` del servicio quita el `Runnable`. **Sin zombis:** el servicio se para siempre como mucho a los 15 s, salvo que se haya vuelto a abrir la app (`alCerrar` de la nueva Activity y `guardandoAlCerrar=false`), que es lo correcto.
- Volver a abrir la app durante la espera: la nueva Activity pone `alCerrar` y vuelve a arrancar el servicio con su notificación normal. La vieja, al terminar, solo destruye su WebView y no para el servicio. Bien.
- Fuga: la Activity destruida y su WebView siguen vivos como mucho 10 s (por el `cierreAgotado`, por `PuenteJs` y por el WebView). Es a propósito y tiene fin; después se sueltan todas las referencias. Los avisos usan `applicationContext`. Aceptable.
- `notify(ID_EN_MARCHA, …)` sobre la notificación del servicio en primer plano es la forma documentada de cambiarla. Sin permiso de notificaciones no se cambia, y no pasa nada.

### I2 — sesión al volver con el proceso vivo: ✅ resuelto, sin bucles

- `revisaSesionAlVolver()` en `onResume` (solo si no se viene de un login cancelado). Solo actúa con el juego mostrado, sin login ni cierre en curso, y si la sesión no vale o le queda < 1 h. Usa el mismo `intentoAutoHecho`: un intento automático; después, la pantalla de login solo si ya no vale.
- El rearme (`intentoAutoHecho = false` en `procesaEnlaceLogin`) solo ocurre si el JWT nuevo dura > 1 h. Si Access devuelve el mismo JWT a punto de caducar (la sesión de Chrome también se acaba), no se rearma: como mucho, un intento más cuando baje de 1 h. No hay bucle.
- Primer `onResume` tras `onCreate` y vuelta por el deep link: `juegoMostrado` falso o pantalla de login visible hasta el callback de la cookie ⇒ no salta. Bien.

### Minor 1, 3, 4 y workflow: ✅

- Un `esmeralda://login` sin `state` guardado se ignora en silencio, tanto en `onCreate` como en `onNewIntent`.
- `reglas_datos.xml` excluye todo de la copia en la nube y del paso a otro móvil; se mantiene `allowBackup=false` para Android < 12.
- `allowFileAccess`/`allowContentAccess = false`.
- Workflow: `contents: read` por defecto y `write` solo en el job `release`, que no ve los secretos de firma. La Release baja la APK del artifact (ahora se sube también en `main`) y una nueva ejecución hace `upload --clobber` en vez de fallar. El job `release` no hace checkout: `gh release create --target` con `GH_REPO` debería ir sin repo local. Comprobarlo en la primera ejecución en `main`.

### Nuevos Minor (no bloquean)

- M-a: si se vuelve a abrir la app durante los ≤ 10 s de «Guardando…», hay dos páginas del juego a la vez en el mismo origen (la vieja, oculta, terminando la subida). Lo peor que puede pasar es un aviso de conflicto (409) que ya se gestiona; no se pierde la partida local.
- M-b: lo que llegue por `PuenteJs` durante la espera se ejecuta sobre la Activity destruida (p. ej. `buscaActualizacion` → `startActivity`). La web no lo llama al cerrar; se podría ignorar si `isDestroyed`.
- M-c: hay fabricantes (Xiaomi, algunos Samsung) que matan el proceso al quitar de recientes aunque haya un servicio en primer plano. Ahí la espera no sirve, y queda la copia local y el reintento de la web. Fuera del control de la app.

### Veredicto de la re-revisión

**Aprobado.** I1 e I2 bien resueltos, sin fugas que no tengan fin, sin servicios zombis y sin bucles. Ningún Critical ni Important nuevo.
