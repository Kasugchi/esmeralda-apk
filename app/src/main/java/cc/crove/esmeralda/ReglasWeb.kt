package cc.crove.esmeralda

/** JS y cuerpos para hablar con la web y la API (puro, probado en la JVM; nada de texto libre en el JS). */
object ReglasWeb {
    val PANTALLAS = setOf("simple", "doble")
    val ESTRELLAS_INCURSION = 3..6

    fun otraPantalla(modo: String): String = if (modo == "doble") "simple" else "doble"

    /** Espera (hasta 10 s) a que la web tenga `esmModoApp`, lo llama y pone la pantalla guardada. */
    fun jsModoApp(pantalla: String, vibracion: Boolean): String {
        val p = if (pantalla in PANTALLAS) pantalla else "simple"
        return "(function f(n){if(window.esmModoApp){window.esmModoApp();" +
            "if(window.esmPantalla)window.esmPantalla('$p');" +
            "if(window.esmVibracion)window.esmVibracion($vibracion)}" +
            "else if(n<40){setTimeout(function(){f(n+1)},250)}})(0)"
    }

    /** El interruptor de vibración de la app manda: se lo dice a la web. */
    fun jsVibracion(si: Boolean): String = "window.esmVibracion&&window.esmVibracion($si)"

    /** Atrás: la web cierra lo que tenga abierto (sección, chat, menú) y devuelve true si cerró algo. */
    const val JS_ATRAS = "(function(){try{return !!(window.esmAtras&&window.esmAtras())}catch(e){return false}})()"

    fun jsPantalla(modo: String): String? {
        if (modo !in PANTALLAS) return null
        return "window.esmPantalla&&window.esmPantalla('$modo')"
    }

    /** `POST /api/admin/incursion` → fuerza la incursión de hoy para todos (estrellas 3–6). */
    fun jsonForzarIncursion(estrellas: Int): String? =
        if (estrellas in ESTRELLAS_INCURSION) "{\"forzar\":{\"estrellas\":$estrellas}}" else null

    /** `GET /api/me` → `{email, admin, prueba}`: true solo si `"admin": true`. */
    fun esAdmin(json: String?): Boolean =
        json != null && Regex("\"admin\"\\s*:\\s*true\\b").containsMatchIn(json)
}
