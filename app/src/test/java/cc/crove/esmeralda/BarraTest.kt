package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarraTest {

    @Test
    fun ordenDeLaBarra() {
        assertEquals(listOf("chat", "equipo", "kairos", "pasos", "menu"), ReglasBarra.BOTONES)
        assertEquals("kairos", ReglasBarra.BOTONES[ReglasBarra.CENTRO])
    }

    @Test
    fun cadaBotonAbreUnaSeccionDeLaWebSalvoElMenu() {
        for (b in ReglasBarra.BOTONES) {
            val s = ReglasBarra.seccion(b)
            if (b == "menu") assertNull(s) else assertTrue("$b → $s", s != null && s in ReglasAvisos.SECCIONES)
        }
        assertNull(ReglasBarra.seccion("nada"))
    }

    @Test
    fun kairosSeAbreDesdeLaWeb() {
        assertTrue(ReglasAvisos.jsAbre("kairos")!!.contains("esmAbre('kairos')"))
    }

    @Test
    fun activoTrasTocar() {
        assertEquals("chat", ReglasBarra.activoTrasTocar(null, "chat"))
        assertEquals("equipo", ReglasBarra.activoTrasTocar("chat", "equipo"))
        assertNull(ReglasBarra.activoTrasTocar("chat", "chat")) // la web cierra la sección al tocarla otra vez
        assertEquals("chat", ReglasBarra.activoTrasTocar("chat", "menu")) // el menú no cambia la sección marcada
    }

    @Test
    fun elBotonDeKairosNoPisaLaBarraDeGestos() {
        // Barra visible: el centro del círculo cae en el borde de arriba de la barra, por encima de la barra de Android
        assertEquals(48 + 64 - 32, ReglasBarra.margenCirculo(oculta = false, nav = 48, barra = 64, circulo = 64, hueco = 12))
        // Barra oculta: flota un poco por encima de la barra de gestos
        assertEquals(48 + 12, ReglasBarra.margenCirculo(oculta = true, nav = 48, barra = 64, circulo = 56, hueco = 12))
        // Sin barra de Android (o sin dato): nunca negativo
        assertEquals(12, ReglasBarra.margenCirculo(oculta = true, nav = -5, barra = 64, circulo = 56, hueco = 12))
    }

    @Test
    fun textoDelProgreso() {
        assertEquals("", ReglasBarra.textoProgreso(-1))
        assertEquals("0 %", ReglasBarra.textoProgreso(0))
        assertEquals("62 %", ReglasBarra.textoProgreso(62))
        assertEquals("100 %", ReglasBarra.textoProgreso(140))
    }
}
