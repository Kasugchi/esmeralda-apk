package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasWebTest {

    @Test
    fun modoAppConPantalla() {
        val js = ReglasWeb.jsModoApp("doble")
        assertTrue(js.contains("window.esmModoApp()"))
        assertTrue(js.contains("window.esmPantalla('doble')"))
        // modo desconocido → simple
        assertTrue(ReglasWeb.jsModoApp("x');alert(1);('").contains("window.esmPantalla('simple')"))
    }

    @Test
    fun pantallaSoloSimpleODoble() {
        assertTrue(ReglasWeb.jsPantalla("simple")!!.contains("esmPantalla('simple')"))
        assertTrue(ReglasWeb.jsPantalla("doble")!!.contains("esmPantalla('doble')"))
        assertNull(ReglasWeb.jsPantalla("triple"))
        assertEquals("doble", ReglasWeb.otraPantalla("simple"))
        assertEquals("simple", ReglasWeb.otraPantalla("doble"))
    }

    @Test
    fun urlsDelPanelDeAdmin() {
        assertTrue(Config.esUrlAdmin("https://poke.crove.cc/admin/"))
        assertTrue(Config.esUrlAdmin("https://poke.crove.cc/admin"))
        assertTrue(Config.esUrlAdmin("https://poke.crove.cc/admin/index.html?x=1"))
        assertFalse(Config.esUrlAdmin("https://poke.crove.cc/administrador"))
        assertFalse(Config.esUrlAdmin("https://poke.crove.cc/"))
        assertFalse(Config.esUrlAdmin("https://otro.com/admin/"))
        assertFalse(Config.esUrlAdmin(null))
    }

    @Test
    fun cuerpoDeForzarIncursion() {
        assertEquals("""{"forzar":{"estrellas":5}}""", ReglasWeb.jsonForzarIncursion(5))
        assertNull(ReglasWeb.jsonForzarIncursion(2))
        assertNull(ReglasWeb.jsonForzarIncursion(7))
    }

    @Test
    fun adminDeApiMe() {
        assertTrue(ReglasWeb.esAdmin("""{"email":"k@x.com","admin":true,"prueba":true}"""))
        assertFalse(ReglasWeb.esAdmin("""{"email":"k@x.com","admin":false}"""))
        assertFalse(ReglasWeb.esAdmin("""{"email":"admin@x.com"}"""))
        assertFalse(ReglasWeb.esAdmin("no es json"))
        assertFalse(ReglasWeb.esAdmin(null))
    }
}
