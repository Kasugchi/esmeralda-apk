# Esmeralda para Android

App Android de [Esmeralda](https://poke.crove.cc/): el juego en un WebView propio, con la misma web y la misma cuenta que la PWA.

- Paquete `cc.crove.esmeralda`, Android 9 o superior (minSdk 28, targetSdk 35).
- Kotlin + Gradle (Kotlin DSL), JDK 17. Diseño en `docs/diseno.md`; plan de la fase 1 en `docs/superpowers/plans/`.

## Cómo funciona

- **Login:** la app abre en Chrome (Custom Tab) `https://poke.crove.cc/apk/login?state=<aleatorio>`; el Worker vuelve con `esmeralda://login#jwt=…&exp=…&email=…&state=…`. La app solo lo acepta si el `state` es el suyo y el JWT es de la app de Access del juego; lo guarda cifrado y lo pone como cookie `CF_Authorization`. Si caduca, un intento automático por Chrome y luego botón «Iniciar sesión».
- **Segundo plano:** notificación fija «Esmeralda en marcha» (servicio en primer plano) con botón «Cerrar», que sube la partida antes de cerrar (máx. 10 s).
- **Puente con la web:** `window.EsmApp` con `version()`, `vibra(ms)`, `guardadoListo(resultado)` y `buscaActualizacion()`.
- **Botón Atrás** sin historial en la web: menú con la versión, «Buscar actualización» y «Cerrar Esmeralda».
- **Actualizarse sola:** al volver a la app (cada 6 h como mucho) mira la última Release pública de GitHub; si hay una nueva lo ofrece, descarga la APK dentro de la app y se la pasa al instalador de Android, que pregunta «¿Actualizar?» (sin Google Play no se puede sin preguntar). La primera vez Android pide dejar a Esmeralda instalar apps. Hace falta que el repo sea público.

## Compilar

GitHub Actions (`.github/workflows/apk.yml`) compila y pasa las pruebas en cada push a `main` o `fase1` y en cada PR:

- Con los secretos `KEYSTORE_B64`, `KEYSTORE_PASS`, `KEY_ALIAS` y `KEY_PASS` sale la APK release firmada; sin ellos, una debug.
- En `main` se publica una Release `v1.0.<n>` con `esmeralda-1.0.<n>.apk` (se descarga desde el móvil e instala encima de la anterior).
- En las demás ramas la APK queda como artifact de la ejecución.

En local, con el SDK de Android instalado: `./gradlew testDebugUnitTest assembleDebug`.

## Nunca en el repo

ROMs, partidas, la clave de firma, contraseñas ni `google-services.json`.
