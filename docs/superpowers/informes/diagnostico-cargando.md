# «Cargando…» para siempre en la app (v1.0.5) — diagnóstico (2026-12-06)

## Síntoma

En el móvil de Carlos, la app inicia sesión y muestra la web (menú ☰), pero se queda en «Cargando…» con el lienzo negro: justo en `await mGBA({ canvas })` de `public/js/main.js`.

## Causa más probable (respaldada por la documentación, falta confirmarla en el móvil)

1. Los dos emuladores que puede cargar la web (`vendor-nuevo/mgba.js` y `vendor/mgba.js`) están compilados con hilos de Emscripten (pthreads). Al arrancar, `vendor-nuevo/mgba.js` crea `new WebAssembly.Memory({…, shared: true})` (línea ~1105), abre 5 workers de módulo (`new Worker(new URL('mgba.js', import.meta.url), {type:'module'})`, ~1779) y les manda esa memoria compartida. El arranque espera a que los 5 estén listos (`addRunDependency('loading-workers')` → `loadWasmModuleToAllWorkers`, ~1632-1763). Si no se puede compartir la memoria con los workers, esa promesa nunca se cumple: no hay error, `mGBA()` no termina nunca. Es exactamente el síntoma: «Cargando…» sin mensaje de error (`main().catch` no salta).
2. Compartir memoria exige `crossOriginIsolated === true`. En Chrome se consigue con COOP `same-origin` y COEP `require-corp` (los manda `public/_headers`). **En Android WebView no**: según AndroidX WebKit, «WebView does not enable this feature by default because WebView does not support renderer process isolation» (doc de `Profile#setCrossOriginIsolatedAllowlist`). En WebView, COOP/COEP no dejan la página aislada, así que no hay SharedArrayBuffer ni memoria compartida.
3. La salida oficial (AndroidX WebKit **1.18.0**, 21-10-2026): `Profile#setCrossOriginIsolatedAllowlist(Set<String>)` (feature `CROSS_ORIGIN_ISOLATED_ALLOWLIST`) habilita esas APIs para los orígenes de la lista, «provided the loaded page has the correct **Document-Isolation-Policy** response header». Hacen falta las dos cosas: la app pone la lista y **la web manda la cabecera**.

No es algo de `WebSettings` ni del manifest. `WebViewAssetLoader` no sirve: el problema es el aislamiento del proceso, no el origen. Un mGBA sin hilos sería el plan B (ver abajo).

## Qué incluye este commit (app)

- `androidx.webkit:webkit:1.18.0`. compileSdk sube a 36 por si la librería lo exige; targetSdk sigue en 35.
- Al crear el WebView, si el WebView del móvil admite `MULTI_PROFILE` y `CROSS_ORIGIN_ISOLATED_ALLOWLIST`: `WebViewCompat.getProfile(webView).setCrossOriginIsolatedAllowlist(setOf("https://poke.crove.cc"))`. Si no lo admite (WebView viejo), queda anotado para el diagnóstico. Por sí sola no cambia nada mientras la web no mande `Document-Isolation-Policy`.
- **Diagnóstico** en el menú de Atrás. Muestra un diálogo con texto seleccionable y botón «Copiar», con:
  - versión de la app;
  - Android y modelo;
  - paquete y versión del WebView (`WebView.getCurrentWebViewPackage()`);
  - estado del aislamiento;
  - user agent y URL;
  - el resultado de `JSON.stringify({coi, sab, wasm, threads, clonar, url})`. `clonar` es un añadido: `structuredClone` de una memoria compartida, que es lo mismo que mandarla a un worker;
  - los últimos 50 mensajes de consola (`onConsoleMessage`, `RegistroConsola` con prueba).

## Qué falta en la web (esmeralda-web, no lo he tocado)

Añadir a `public/_headers`, en `/*` (documento y también `mgba.js`, que se carga como worker):

```
  Document-Isolation-Policy: isolate-and-require-corp
```

Se mantienen COOP/COEP para Chrome. `isolate-and-require-corp` pide lo mismo que `COEP: require-corp` (recursos con CORP/CORS, que ya se cumple porque hoy funciona en Chrome), así que en Chrome y en la PWA no debería cambiar nada; en Chrome de escritorio con DIP es redundante. El valor `isolate-and-credentialless` también existe (más permisivo con recursos de otros orígenes).

## Cómo confirmarlo en el móvil

1. Instalar la APK nueva; con «Cargando…», Atrás → «Diagnóstico» → «Copiar» y pegarlo.
2. Antes de la cabecera DIP se espera: `coi:false`, `sab:"undefined"`, `clonar:"DataCloneError…"`, aislamiento «lista permitida puesta». Si el WebView no admite la función: actualizar «Android System WebView» desde Play (parece que hace falta un WebView reciente; un proyecto de referencia usa ≥ 145 como umbral).
3. Con la cabecera publicada: `coi:true`, `sab:"function"`, `clonar:true`, y el juego debería arrancar.
4. Si `coi` sigue en false con la cabecera y la lista puestas, mirar la consola del diagnóstico y si la cabecera llega (DevTools remoto: `chrome://inspect`; la APK debug tiene la depuración del WebView activada).

## Plan B si no se puede aislar

Compilar mGBA sin hilos (Emscripten sin `-pthread`/`USE_PTHREADS`, sin `PTHREAD_POOL_SIZE`) como tercer emulador, elegido cuando `!crossOriginIsolated`. Va más lento (el audio y el núcleo en el mismo hilo) y es trabajo de compilación en esmeralda-web.

## Fuentes

- AndroidX WebKit, notas de versión 1.18.0 (Cross-Origin Isolation Management) y referencia de `Profile#setCrossOriginIsolatedAllowlist`, `WebViewCompat#getProfile`, `androidx.webkit.SharedArrayBuffer`.
- Chrome for Developers: «Document Isolation Policy» (valores `isolate-and-require-corp` / `isolate-and-credentialless`).
