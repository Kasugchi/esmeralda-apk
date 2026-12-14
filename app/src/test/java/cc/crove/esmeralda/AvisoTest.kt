package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvisoTest {

    @Test
    fun avisoCompleto() {
        val a = ReglasAvisos.desdeDatos(
            mapOf("canal" to "regalos", "titulo" to "🎁 Regalo", "texto" to "Te han mandado un Pokémon", "abrir" to "opciones"),
        )
        assertEquals(Aviso("regalos", "🎁 Regalo", "Te han mandado un Pokémon", "opciones"), a)
    }

    @Test
    fun sinAbrirOAbrirDesconocido() {
        assertEquals(
            Aviso("retos", "Reto", "El Campeón te reta", null),
            ReglasAvisos.desdeDatos(mapOf("canal" to "retos", "titulo" to "Reto", "texto" to "El Campeón te reta")),
        )
        assertEquals(
            null,
            ReglasAvisos.desdeDatos(mapOf("canal" to "chat", "titulo" to "Hola", "texto" to "x", "abrir" to "javascript:alert(1)"))?.abrir,
        )
    }

    @Test
    fun canalDesconocidoOSinTitulo() {
        assertNull(ReglasAvisos.desdeDatos(mapOf("canal" to "spam", "titulo" to "a", "texto" to "b")))
        assertNull(ReglasAvisos.desdeDatos(mapOf("titulo" to "a", "texto" to "b")))
        assertNull(ReglasAvisos.desdeDatos(mapOf("canal" to "admin", "titulo" to "  ", "texto" to "b")))
        // sin texto vale (solo título)
        assertEquals(Aviso("admin", "Aviso", "", null), ReglasAvisos.desdeDatos(mapOf("canal" to "admin", "titulo" to " Aviso ")))
    }

    @Test
    fun textosRecortados() {
        val a = ReglasAvisos.desdeDatos(mapOf("canal" to "admin", "titulo" to "t".repeat(500), "texto" to "x".repeat(5000)))!!
        assertEquals(ReglasAvisos.MAX_TITULO, a.titulo.length)
        assertEquals(ReglasAvisos.MAX_TEXTO, a.texto.length)
    }

    @Test
    fun jsAbreSoloSeccionesConocidas() {
        assertNull(ReglasAvisos.jsAbre("x');alert(1);('"))
        val js = ReglasAvisos.jsAbre("mapa")!!
        assertTrue(js.contains("esmAbre('mapa')"))
        for (s in listOf("chat", "mapa", "equipo", "opciones", "admin", "pasos", "kairos")) assertTrue(ReglasAvisos.jsAbre(s) != null)
    }
}
