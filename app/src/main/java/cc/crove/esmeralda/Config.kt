package cc.crove.esmeralda

import java.net.URI

/** Direcciones fijas de la app. Todo el juego vive en [DOMINIO]. */
object Config {
    const val URL_JUEGO = "https://poke.crove.cc/"
    const val URL_LOGIN = "https://poke.crove.cc/apk/login"
    const val DOMINIO = "poke.crove.cc"

    /**
     * true si la URL es del juego (https y host exactamente [DOMINIO]) y por tanto
     * se abre dentro del WebView; cualquier otra cosa se manda a Chrome.
     * Función pura (java.net.URI) para poder probarla sin Android.
     */
    fun esUrlDelJuego(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(DOMINIO, ignoreCase = true)
    }
}
