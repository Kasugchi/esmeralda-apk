package cc.crove.esmeralda

/**
 * Lo puro de las actualizaciones (se prueba sin Android): leer la última Release de GitHub y decidir si es nueva.
 * La versión de la app es 1.0.<n>, con n = versionCode (número de ejecución de GitHub Actions).
 */
object Actualizacion {
    const val API_ULTIMA = "https://api.github.com/repos/Kasugchi/esmeralda-apk/releases/latest"

    /** Cada cuánto se mira sola al volver a la app (6 h). */
    const val CADA_MS = 6L * 60 * 60 * 1000

    data class Nueva(val codigo: Int, val nombre: String, val url: String)

    private val TAG = Regex("\"tag_name\"\\s*:\\s*\"v?(\\d+)\\.(\\d+)\\.(\\d+)\"")
    private val APK = Regex("\"browser_download_url\"\\s*:\\s*\"(https://[^\"]+\\.apk)\"")

    /** La Release (JSON de la API de GitHub) → versión y enlace de la APK, o null si no se entiende. */
    fun lee(json: String?): Nueva? {
        if (json.isNullOrBlank()) return null
        val t = TAG.find(json) ?: return null
        val url = APK.find(json)?.groupValues?.get(1) ?: return null
        val (a, b, c) = t.destructured
        val codigo = c.toIntOrNull() ?: return null
        return Nueva(codigo, "$a.$b.$c", url)
    }

    /** true si [n] es más nueva que la versión instalada. */
    fun esNueva(n: Nueva?, codigoActual: Int): Boolean = n != null && n.codigo > codigoActual

    /** true si toca mirar sola (la última vez fue hace más de [CADA_MS], o nunca). */
    fun tocaMirar(ultima: Long, ahora: Long): Boolean = ultima <= 0 || ahora - ultima >= CADA_MS || ahora < ultima
}
