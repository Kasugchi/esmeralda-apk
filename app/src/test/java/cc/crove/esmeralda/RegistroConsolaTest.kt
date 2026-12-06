package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Test

class RegistroConsolaTest {

    @Test
    fun guardaSoloLosUltimos() {
        val r = RegistroConsola(3)
        for (i in 1..5) r.apunta("LOG", "m$i", null, 0)
        assertEquals(listOf("[LOG] m3", "[LOG] m4", "[LOG] m5"), r.todas())
    }

    @Test
    fun formatoConOrigen() {
        val r = RegistroConsola()
        r.apunta("ERROR", "fallo", "https://poke.crove.cc/js/main.js", 246)
        assertEquals(listOf("[ERROR] fallo (main.js:246)"), r.todas())
    }

    @Test
    fun cincuentaPorDefecto() {
        val r = RegistroConsola()
        for (i in 1..80) r.apunta("LOG", "m$i", "", 1)
        assertEquals(50, r.todas().size)
        assertEquals("[LOG] m31", r.todas().first())
    }
}
