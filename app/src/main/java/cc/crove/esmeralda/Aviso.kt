package cc.crove.esmeralda

/** Aviso del juego que llega por FCM (mensaje `data`), ya comprobado. */
data class Aviso(val canal: String, val titulo: String, val texto: String, val abrir: String?)

/** Reglas puras de los avisos y de las secciones de la web (sin Android, probadas en la JVM). */
object ReglasAvisos {
    const val MAX_TITULO = 100
    const val MAX_TEXTO = 500

    /** Canales de las Interfaces (`data.canal`). */
    val CANALES = listOf("regalos", "retos", "incursiones", "chat", "admin")

    /** Secciones de `window.esmAbre(seccion)`. */
    val SECCIONES = setOf("chat", "mapa", "equipo", "opciones", "admin", "pasos", "kairos")

    /** `{canal, titulo, texto, abrir?}` → [Aviso], o null si el canal no es conocido o no hay título. */
    fun desdeDatos(datos: Map<String, String>): Aviso? {
        val canal = datos["canal"]?.trim() ?: return null
        if (canal !in CANALES) return null
        val titulo = datos["titulo"]?.trim().orEmpty().take(MAX_TITULO)
        if (titulo.isEmpty()) return null
        val texto = datos["texto"]?.trim().orEmpty().take(MAX_TEXTO)
        val abrir = datos["abrir"]?.trim()?.takeIf { it in SECCIONES }
        return Aviso(canal, titulo, texto, abrir)
    }

    /**
     * JS que abre una sección de la web; espera hasta 10 s a que exista `esmAbre` (la web puede
     * estar arrancando). Null si la sección no es de la lista (nada de texto libre en el JS).
     */
    fun jsAbre(seccion: String): String? {
        if (seccion !in SECCIONES) return null
        return "(function f(n){if(window.esmAbre){window.esmAbre('$seccion')}" +
            "else if(n<40){setTimeout(function(){f(n+1)},250)}})(0)"
    }
}
