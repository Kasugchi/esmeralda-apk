package cc.crove.esmeralda

/** Lo puro de la barra de abajo (se prueba en la JVM): qué botones hay, qué abren y dónde va el botón de KairOS. */
object ReglasBarra {
    /** De izquierda a derecha; el del centro es el botón redondo de KairOS. Admin va dentro del menú. */
    val BOTONES = listOf("chat", "equipo", "kairos", "pasos", "menu")
    const val CENTRO = 2

    /**
     * Sección de `window.esmAbre` de cada botón, o null si no abre ninguna (el menú es nativo). «kairos» la
     * resuelve la web: el reloj de KairOS con el permiso de pruebas y, si no, el mapa (nada de pruebas a la vista).
     */
    fun seccion(boton: String): String? = when (boton) {
        "chat", "equipo", "kairos", "pasos" -> boton
        else -> null
    }

    /** Botón marcado tras tocar [tocado]: tocar el mismo lo cierra (la web también); el menú no cambia nada. */
    fun activoTrasTocar(actual: String?, tocado: String): String? = when {
        seccion(tocado) == null -> actual
        tocado == actual -> null
        else -> tocado
    }

    /**
     * Margen inferior (px) del botón redondo: con la barra visible, su centro cae en el borde de arriba de la barra;
     * oculta, flota [hueco] por encima. Siempre por encima de la barra de Android ([nav], su alto aunque esté oculta).
     */
    fun margenCirculo(oculta: Boolean, nav: Int, barra: Int, circulo: Int, hueco: Int): Int {
        val n = nav.coerceAtLeast(0)
        return if (oculta) n + hueco else n + barra - circulo / 2
    }

    /**
     * El botón redondo con la barra oculta se puede arrastrar. Su sitio se guarda como fracción (0..1) del hueco
     * libre entre [min] y [max] (px), para que valga igual al girar la pantalla. Sin hueco, al centro.
     */
    fun aFraccion(posicion: Float, min: Int, max: Int): Float =
        if (max <= min) 0.5f else ((posicion - min) / (max - min)).coerceIn(0f, 1f)

    /** De fracción a px, siempre dentro del hueco libre (y nunca por debajo de [min], aunque no quepa). */
    fun desdeFraccion(f: Float, min: Int, max: Int): Int =
        if (max <= min) min else min + Math.round(f.coerceIn(0f, 1f) * (max - min))

    /** El dedo se ha movido más que [umbral] px: es un arrastre, no un toque. */
    fun esArrastre(dx: Float, dy: Float, umbral: Int): Boolean = dx * dx + dy * dy > umbral.toFloat() * umbral

    /** «62 %» (vacío si aún no se sabe el tamaño de la descarga). */
    fun textoProgreso(p: Int): String = if (p < 0) "" else "${p.coerceAtMost(100)} %"
}
