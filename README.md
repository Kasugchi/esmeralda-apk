# Esmeralda para Android

App Android de [Esmeralda](https://poke.crove.cc/): el juego en un WebView propio, con la misma web y la misma cuenta que la PWA.

- Paquete `cc.crove.esmeralda`, Android 9 o superior (minSdk 28, targetSdk 35).
- Kotlin + Gradle (Kotlin DSL), JDK 17. Diseño en `docs/diseno.md`; plan de la fase 1 en `docs/superpowers/plans/`.

## Compilar

GitHub Actions (`.github/workflows/apk.yml`) compila y pasa las pruebas en cada push a `main` o `fase1` y en cada PR:

- Con los secretos `KEYSTORE_B64`, `KEYSTORE_PASS`, `KEY_ALIAS` y `KEY_PASS` sale la APK release firmada; sin ellos, una debug.
- En `main` se publica una Release `v1.0.<n>` con `esmeralda-1.0.<n>.apk` (se descarga desde el móvil e instala encima de la anterior).
- En las demás ramas la APK queda como artifact de la ejecución.

En local, con el SDK de Android instalado: `./gradlew testDebugUnitTest assembleDebug`.

## Nunca en el repo

ROMs, partidas, la clave de firma, contraseñas ni `google-services.json`.
