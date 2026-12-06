package cc.crove.esmeralda

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * `window.EsmApp` para la web. Los métodos con @JavascriptInterface se llaman desde un hilo
 * del WebView: todo lo que toca la interfaz se pasa al hilo principal.
 * Solo se carga el dominio del juego en el WebView (Config.esUrlDelJuego), y lo que expone
 * es inofensivo (versión, vibrar, avisar de una subida, abrir la página de versiones).
 */
class PuenteJs(private val app: Anfitrion) {

    /** Lo que la app hace por el puente (MainActivity). Siempre en el hilo principal. */
    interface Anfitrion {
        fun vibra(ms: Long)
        fun guardadoListo(resultado: String)
        fun subidaParaCerrar(resultado: String)
        fun buscaActualizacion()
        fun abreAdmin()

        /** Modo de pantalla guardado ('simple'|'doble'). Se llama desde el hilo del WebView. */
        fun pantalla(): String

        /** Guarda el modo elegido desde el menú de la web (sin volver a llamar a esmPantalla). */
        fun ponPantalla(modo: String)
    }

    private val principal = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun version(): String = BuildConfig.VERSION_NAME

    @JavascriptInterface
    fun vibra(ms: Int) {
        val n = normalizaVibra(ms)
        if (n > 0) principal.post { app.vibra(n.toLong()) }
    }

    /** La web la llama tras cada subida con 'ok' | 'nada' | 'error'. */
    @JavascriptInterface
    fun guardadoListo(resultado: String?) {
        if (!resultadoValido(resultado)) return
        val r = resultado!!
        principal.post { app.guardadoListo(r) }
    }

    /** Uso interno de la app: respuesta a la subida que pide al cerrar (ver MainActivity). */
    @JavascriptInterface
    fun subidaParaCerrar(resultado: String?) {
        val r = if (resultadoValido(resultado)) resultado!! else "error"
        principal.post { app.subidaParaCerrar(r) }
    }

    @JavascriptInterface
    fun buscaActualizacion() {
        principal.post { app.buscaActualizacion() }
    }

    /** Abre el panel de admin en su propia pantalla (el servidor decide si eres admin). */
    @JavascriptInterface
    fun abreAdmin() {
        principal.post { app.abreAdmin() }
    }

    @JavascriptInterface
    fun pantalla(): String = app.pantalla()

    @JavascriptInterface
    fun ponPantalla(modo: String?) {
        if (!pantallaValida(modo)) return
        val m = modo!!
        principal.post { app.ponPantalla(m) }
    }

    companion object {
        const val NOMBRE = "EsmApp"
        const val VIBRA_MAX_MS = 500

        /** Duración de vibración segura: entre 0 y [VIBRA_MAX_MS] ms. */
        fun normalizaVibra(ms: Int): Int = ms.coerceIn(0, VIBRA_MAX_MS)

        fun pantallaValida(modo: String?): Boolean = modo == "simple" || modo == "doble"

        fun resultadoValido(resultado: String?): Boolean =
            resultado == "ok" || resultado == "nada" || resultado == "error"

        /** Al ir a segundo plano: sube lo pendiente (la web avisa sola con guardadoListo). */
        const val JS_SUBE_YA = "window.esmSubeYa && esmSubeYa()"

        /** Al cerrar: sube lo pendiente y responde por subidaParaCerrar, pase lo que pase. */
        const val JS_SUBE_PARA_CERRAR =
            "(function(){var A=window.$NOMBRE;try{" +
                "Promise.resolve(window.esmSubeYa?window.esmSubeYa():'nada')" +
                ".then(function(r){A.subidaParaCerrar(String(r))},function(){A.subidaParaCerrar('error')})" +
                "}catch(e){A.subidaParaCerrar('error')}})()"
    }
}
