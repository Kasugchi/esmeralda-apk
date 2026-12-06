# Revisión — Tareas 1 y 2 de la Fase 1 (2026-12-06)

Repo `/home/claude/web-camp`, rama `apk-fase1` (commits `17cd8dd`, `fc74507`). Sin cambios de código por parte del revisor.

Comprobado por el revisor:
- `node --test test/apk-login.test.mjs`: 5/5.
- `node --test test/*.test.mjs`: 194 bien, 1 mal (`sanitizePos`, ya fallaba).
- `ROM_DIR=/home/claude/pke-sete PUERTO=8891 node test/guardado-inmediato.mjs`: TODO BIEN (a–e). PUT 200 a 532 ms del fin del guardado.

## Spec

- Tarea 1 `/apk/login`: ✅ 302 a `esmeralda://login#jwt=…&exp=…&email=…` con `exp` del payload ya verificado; 401 HTML en español; identidad de desarrollo solo con `ALLOW_DEV` y sin Access; `urlLoginApp` exportada; `no-store`.
- Tarea 2 guardado inmediato: ✅ `window.esmSubeYa()` con `'ok'|'nada'|'error'`, `EsmApp.guardadoListo`, subida sin la ventana de estabilidad, reutiliza `putCloudSave` y el mismo diálogo de 409, `beforeunload`, el autoguardado de 30 s al salir pasa por `esmSubeYa`. Desviación justificada: el indicador va en `#nube`, no en `#status` (la barra de estado), para no tapar avisos; me parece correcto.

## Puntos pedidos

1. **Partida vieja o a medio escribir encima de una más nueva.**
   - Entre subidas seguidas de la misma página: bien. Las subidas van de una en una (`enCurso`/`repetir`). Cada subida vuelve a leer `getSave()` y usa el `cloudVersion` más reciente, así que nunca se sube una copia anterior después de otra posterior. Si la partida cambia durante un PUT, `dirty` sigue activo (main.js:584) y el vigilante o `repetir` la vuelven a subir.
   - Entre pestañas o dispositivos: lo protege el `If-Match` del servidor (409) igual que antes. No hay regresión.
   - Con un 409 pendiente: el diálogo se queda dentro de `enCurso` y el reintento está bloqueado por `!enCurso`, así que no hay subidas en paralelo. La local no se toca hasta que el usuario elige. Bien.
   - En la carga inicial: el vigilante se crea después de comparar con la nube y no hay ningún `await` de nivel superior entre medias (líneas 286–539). Bien.
   - En los viajes (letsgo/Sete): `viajaA` espera a `esmSubeYa()` antes de navegar. Si falla, lo pendiente queda en local y se sube al volver. letsgo usa claves propias de `localStorage` y no toca la partida de Hoenn. Ver I2 sobre el «a medio escribir».
2. **Versión nube/local:** coherente con el flujo anterior (`LS.version` se actualiza en ok y en las dos ramas del 409). `subidoFp` es solo de memoria y se reconstruye bien al cargar (`LS.dirty ? null : lastFp`). Ver I3: un PUT que llega al servidor pero cuya respuesta no llega a la página.
3. **beforeunload:** pregunta solo con sesión y `LS.dirty` (durante la subida de ~0,5–1 s, sin red, en pleno 409 o con algo pendiente al arrancar). Las salidas que hace la propia web no preguntan. Ni siempre ni nunca. Bien.
4. **Bucle de 500 ms y reintentos de 10 s:** la huella FNV de 128 KB cada 500 ms cuesta muy poco. Con el juego normal hay 1–2 PUT por guardado. El problema está en los fallos que se repiten (ver I1).
5. **/apk/login:** el `Location` es una constante `esmeralda://` y solo lleva datos del JWT verificado: no hay redirección abierta ni el JWT sale hacia otro destino. `verifyAccessJwt` comprueba firma, `aud`, `iss` y `exp`. En producción, `wrangler.jsonc` define `ACCESS_TEAM_DOMAIN` y `ACCESS_AUD`, así que la rama de desarrollo no se alcanza aunque alguien ponga `ALLOW_DEV`. El SW no guarda en caché `/apk/`. Bien.
6. **Pruebas:** comprueban de verdad. La (a) fallaría con el código anterior (3 s de estabilidad más el tic de 1 s). La (c) cierra la página y mira el servidor. La (d) usa `setOfflineMode` y el `beforeunload` real. La (e) provoca un 409 de verdad. Las de `apk-login` firman JWT reales con `aud` o `exp` malos. Lo que no cubren está en los Minor.

## Critical

Ninguno.

## Important

- **I1. Reintentos sin espera creciente** (`public/js/main.js:646`). Si el servidor falla siempre (sesión de Access caducada, cosa probable en la app; 401 o 5xx), se repite un PUT de 128 KB cada 10 s mientras dure el fallo: unos 46 MB por hora de datos móviles. También sigue con la pestaña oculta o la app en segundo plano, y el indicador solo dice «se reintentará» sin explicar el motivo. Sin red no cuesta nada, porque `fetch` falla sin enviar. Arreglo: espera creciente (10 s → 20 → 40 … hasta unos 5 min, que vuelve a 10 s cuando se sube bien, con `online` o al volver a la página). Opcional: no reintentar con la página oculta salvo dentro de la app (`window.EsmApp`). Con un 401 o una redirección de Access, avisar de «sesión caducada».
- **I2. Se quita la ventana de estabilidad y la justificación no es exacta** (`public/js/main.js:539-547`, comentario y lógica de subida inmediata). El informe dice que «una ranura a medio escribir no cuenta como válida». En pokeemerald, `GetSaveValidStatus` solo comprueba la firma y el checksum de cada sector, y toma el contador del último sector válido. No exige que los 14 sectores tengan el mismo contador. Por eso, una ranura que se ha reescrito solo en parte, con sectores enteros nuevos y viejos mezclados, puede darse por válida y cargarse mezclada. La probabilidad real es baja: mGBA solo vuelca el `.sav` tras unos 15 fotogramas sin escrituras, y `getSave()` lee ese archivo. Pero si se sube un estado intermedio y se cierra antes de la siguiente subida, la nube se queda con esa copia. Arreglo barato y robusto: antes de subir, o al menos antes de dar `dirty=false`, comprobar que la ranura más reciente tiene sus 14 sectores con firma, checksum y el mismo contador. Si no, esperar al siguiente tic. La otra opción es dejar el riesgo escrito y aceptado.
- **I3. Un PUT confirmado en el servidor sin que llegue la respuesta acaba en un diálogo engañoso** (`public/js/main.js:266-271`). Es código anterior, pero ahora es el caso principal: cerrar la app o la pestaña justo tras guardar. Si el servidor guarda el PUT pero la página muere antes de recibir la respuesta, `LS.version` se queda en la versión anterior y `LS.dirty=1`. Al volver sale «Hay una partida **más reciente** en la nube…» aunque las dos sean iguales. Y si la nube tiene un estado intermedio (I2) y la local es la buena, el texto empuja a elegir la de la nube, con lo que se pierde la buena. Arreglo: al arrancar, si `fingerprint(cloud.data) === huella local`, adoptar `cloud.version`, poner `dirty=false` y no preguntar. Revisar también el texto (no se sabe cuál es más reciente).

## Minor

- M1 `public/js/main.js:712`: «Sincronizar partida ahora» ya no fuerza la subida. Sin cambios locales muestra «Partida guardada en la nube» aunque otro dispositivo haya subido algo más nuevo. Antes, la subida forzada provocaba el 409 y ofrecía descargar. No se pierde nada (el 409 salta al siguiente guardado), pero tranquiliza sin motivo. Se podría hacer un `getCloudSave()` o un HEAD y comparar la versión.
- M2 `public/js/main.js:633`: si alguien llama a `esmSubeYa()` entre el final del bucle `do…while` y el `finally` (microtareas), recibe la promesa ya terminada y no sube nada. El vigilante o el reintento lo recogen después (≤ 0,5–10 s). Se arregla poniendo `enCurso = null` dentro del propio async, antes de `return`.
- M3 `LS.dirty` se comparte entre pestañas del mismo navegador: una pestaña que sube bien quita el aviso de `beforeunload` y el reintento de otra que tenga cambios sin subir. Es así desde antes. Se podría combinar `LS.dirty` con una marca en memoria (`subidoFp !== lastFp`).
- M4 `public/js/main.js` (rama «Descargar la de la nube» del 409): se ha reescrito (ahora con `throw` si la nube viene vacía y con `subidoFp`) y ninguna prueba pasa por ella. La (e) solo elige «Sobrescribir». Falta un caso que la cubra.
- M5 Las pruebas no cubren el cambio durante una subida (`repetir`), el ritmo de los reintentos (I1) ni `/apk/login` con Access y `ALLOW_DEV` a la vez (que debe dar 401 aunque venga `?devuser=`). El código está bien, pero faltan esos casos.
- M6 `src/worker.js:425`: en desarrollo, `jwt = dev.${email}` va sin codificar dentro de `urlLoginApp` (`src/worker.js:401`), y `devuser` viene de la URL: `?devuser=a%26email%3Dotro` mete parámetros. Solo en local, pero conviene usar `encodeURIComponent(jwt)` (el JWT real no cambia) o validar el correo.
- M7 Para la Tarea 4: `esmeralda://` es un esquema propio, así que cualquier app puede registrarlo, y cualquier web puede abrir `/apk/login` o dar un `esmeralda://login#jwt=<otro>`. La app debería aceptar el deep link solo si ella ha empezado el login. Se puede añadir un `state` aleatorio que el Worker devuelva en el fragmento después de validarlo (`^[A-Za-z0-9_-]{16,64}$`). Además, `LS.version` y `dirty` no dependen de la cuenta: cambiar de cuenta en la app mezcla las marcas.
- M8 `window.esmSubeYa` no existe hasta que el juego ha cargado (main.js:616). La app (Tarea 5) debe tolerar que sea `undefined`.
- M9 `/apk/login` responde igual a cualquier método. No importa, pero podría limitarse a GET y HEAD.

## Veredicto

**Aprobado con cambios.** Cumple el spec, no hay regresiones en el control de versiones ni en el 409, y las pruebas son reales. Antes de que la app dependa de esto, conviene resolver I1 (espera creciente) e I3 (no preguntar si nube y local son iguales; cambio de pocas líneas). Sobre I2: añadir la comprobación de consistencia de la ranura o dejar el riesgo aceptado por escrito.

---

# Re-revisión (commit `1c79d14`)

Lo he comprobado yo: `node --test test/*.test.mjs` da 203 bien y 1 mal (`sanitizePos`, que ya fallaba). `guardado-inmediato.mjs` da TODO BIEN en los casos a–i (puerto 8892).

## Correcciones

- **I1 ✅** Espera creciente de 10 s a 5 min, que vuelve al mínimo con `online`, al volver a la página o tras una subida buena. Con la página oculta no hay reintentos automáticos (`public/js/main.js`, vigilante y `reintentaYa`). `putCloudSave` usa `redirect: 'manual'` y `esSesionCaducada` (`public/js/cloud.js`), así que la sesión caducada se detecta y se cortan las subidas automáticas. Las pruebas h (500 → intentos a unos 10 s y 20 s) e i (302 de Access → 1 intento en 25 s, aviso «Sesión caducada» y recuperación con una subida pedida a mano) lo comprueban de verdad.
- **I2 ✅** `partidaCoherente` es correcta para pokeemerald: pie del sector en 0xFF4/0xFF6/0xFF8/0xFFC, firma 0x08012025 y checksum de u32 plegado a 16 bits. Sumar sobre 0xF80 da lo mismo que sumar sobre el tamaño real, porque el juego pone a cero el sector antes de copiar. Además pide la ranura activa por contador, ids 0–13 sin repetir y el mismo contador. Con esto se detecta justo la ranura «a medio volcar» que yo señalaba. La desviación (subirla igualmente si lleva 3 s quieta y sigue sin cuadrar) la acepto. Un volcado parcial de mGBA solo ocurre en medio de un guardado que el juego termina enseguida, y con el emulador en pausa no hay volcado. Por eso una partida incoherente y quieta 3 s será una partida vacía o retocada a mano, no una a medias. Hay pruebas unitarias y también con la partida real.
- **I3 ✅** Al cargar, si las huellas son iguales, se adopta la versión de la nube y no se pregunta. El texto del diálogo ya no dice que la nube sea más reciente. La prueba g lo comprueba.
- **M7 ✅** El `state` es obligatorio, se valida con `^[A-Za-z0-9_-]{16,128}$` antes de mirar la sesión (400) y se devuelve en el fragmento, donde no hace falta codificarlo. También están hechos el JWT codificado (M6), GET/HEAD con 405 para el resto (M9) y `enCurso = null` antes de resolver (M2).

## Regresiones en el flujo de guardado

No he encontrado ninguna. El orden de las subidas, el `If-Match`/409, «Sobrescribir» (e) y «Descargar» (f, ahora con prueba), `LS.version`/`dirty`, `beforeunload` y la subida al irse a segundo plano o al cerrar (`pagehide`) funcionan como antes o mejor.

## Nuevos (solo Minor)

- N1 `public/js/main.js` (`esmSubeYa`): `enCurso = null` ya no está en un `finally`. Si algo dentro del bucle lanzara una excepción (hoy `upload()` las captura todas, así que es poco probable), `enCurso` se quedaría puesto y no se volvería a subir nada hasta recargar. Arreglo: un `try { … } finally { enCurso = null; }` dentro del async.
- N2 `public/js/main.js` (`esmSubeYa`): en el caso `'incompleta'`, el `break` no hace caso de `repetir`, y la app recibe `'error'`. Si la página está oculta, el reintento espera a que vuelva a verse. Es raro (más de 3 s sin parar de escribir), pero sería mejor devolver un valor propio o reintentar en 1 s también con la página oculta.
- N3 `public/js/cloud.js` (`esSesionCaducada`): un 403 legítimo del Worker («Juego no válido» con `?juego=` sin permiso) se mostraría como «Sesión caducada». No tiene consecuencias.
- N4 Para la Tarea 4: `sesionCaducada` solo se quita con una subida buena. Cuando la app renueve la cookie sin recargar, debería llamar a `esmSubeYa()`. Además, `/apk/login` ahora **exige** `?state=`, así que hay que actualizar la interfaz de la Tarea 4 en el plan.

## Veredicto

**Aprobado.** Sin Critical ni Important nuevos.
