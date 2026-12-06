package cc.crove.esmeralda

/** Últimos [maximo] mensajes de la consola de la web, para la pantalla «Diagnóstico». */
class RegistroConsola(private val maximo: Int = 50) {
    private val lineas = ArrayDeque<String>()

    @Synchronized
    fun apunta(nivel: String, mensaje: String, origen: String?, linea: Int) {
        val sitio = if (origen.isNullOrEmpty()) "" else " (${origen.substringAfterLast('/')}:$linea)"
        lineas.addLast("[$nivel] $mensaje$sitio")
        while (lineas.size > maximo) lineas.removeFirst()
    }

    @Synchronized
    fun todas(): List<String> = lineas.toList()
}
