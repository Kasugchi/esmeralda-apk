package cc.crove.esmeralda

import java.net.URI

/** Direcciones fijas de la app. Todo el juego vive en [DOMINIO]. */
object Config {
    const val URL_JUEGO = "https://poke.crove.cc/"
    const val URL_LOGIN = "https://poke.crove.cc/apk/login"
    const val DOMINIO = "poke.crove.cc"
    const val URL_ADMIN = "https://poke.crove.cc/admin/"
    const val URL_RELEASES = "https://github.com/Kasugchi/esmeralda-apk/releases/latest"

    /** Aplicación de Access «Esmeralda» (públicos: están en wrangler.jsonc de esmeralda-web). */
    const val ACCESS_AUD = "622b758096c8f7978fd7588d8c6efad4a3bd3f693ae860a1db24563bd8c5b71c"
    const val ACCESS_ISS = "https://redmil7.cloudflareaccess.com"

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

    /**
     * true si la URL es la pantalla de login de Cloudflare Access (`*.cloudflareaccess.com`):
     * si el juego acaba ahí es que la sesión ha caducado.
     */
    fun esLoginDeAccess(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = try {
            URI(url).host
        } catch (e: Exception) {
            null
        } ?: return false
        val h = host.lowercase()
        return h == "cloudflareaccess.com" || h.endsWith(".cloudflareaccess.com")
    }

    /** true si es la portada del juego (`/` o `/index.html`): desde el panel, «volver al juego». */
    fun esPortadaJuego(url: String?): Boolean {
        if (!esUrlDelJuego(url)) return false
        val ruta = try {
            URI(url).path
        } catch (e: Exception) {
            null
        }
        return ruta.isNullOrEmpty() || ruta == "/" || ruta == "/index.html"
    }

    /** true si es el panel de admin (`/admin` o `/admin/…` del juego): se abre en su propia pantalla. */
    fun esUrlAdmin(url: String?): Boolean {
        if (!esUrlDelJuego(url)) return false
        val ruta = try {
            URI(url).path
        } catch (e: Exception) {
            null
        } ?: return false
        return ruta == "/admin" || ruta.startsWith("/admin/")
    }
}
