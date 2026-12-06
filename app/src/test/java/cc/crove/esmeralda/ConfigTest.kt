package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {

    @Test
    fun urlDelJuego() {
        assertEquals("https://poke.crove.cc/", Config.URL_JUEGO)
    }

    @Test
    fun urlDeLoginAcabaEnApkLogin() {
        assertTrue(Config.URL_LOGIN.endsWith("/apk/login"))
        assertTrue(Config.URL_LOGIN.startsWith(Config.URL_JUEGO))
    }

    @Test
    fun dominio() {
        assertEquals("poke.crove.cc", Config.DOMINIO)
    }

    @Test
    fun soloElDominioDelJuegoSeQuedaDentro() {
        assertTrue(Config.esUrlDelJuego("https://poke.crove.cc/"))
        assertTrue(Config.esUrlDelJuego("https://poke.crove.cc/admin/?x=1#y"))
        assertTrue(Config.esUrlDelJuego("HTTPS://POKE.CROVE.CC/"))
        assertFalse(Config.esUrlDelJuego("http://poke.crove.cc/"))
        assertFalse(Config.esUrlDelJuego("https://mmo.crove.cc/"))
        assertFalse(Config.esUrlDelJuego("https://poke.crove.cc.malo.com/"))
        assertFalse(Config.esUrlDelJuego("https://x.cloudflareaccess.com/cdn-cgi/access/login"))
        assertFalse(Config.esUrlDelJuego("esmeralda://login#jwt=a.b.c"))
        assertFalse(Config.esUrlDelJuego("no es una url"))
        assertFalse(Config.esUrlDelJuego(""))
        assertFalse(Config.esUrlDelJuego(null))
    }

    @Test
    fun loginDeAccess() {
        assertTrue(Config.esLoginDeAccess("https://redmil7.cloudflareaccess.com/cdn-cgi/access/login/poke.crove.cc?x=1"))
        assertTrue(Config.esLoginDeAccess("https://REDMIL7.CloudflareAccess.com/"))
        assertFalse(Config.esLoginDeAccess("https://poke.crove.cc/"))
        assertFalse(Config.esLoginDeAccess("https://cloudflareaccess.com.malo.net/"))
        assertFalse(Config.esLoginDeAccess("https://malocloudflareaccess.com/"))
        assertFalse(Config.esLoginDeAccess(null))
        assertFalse(Config.esLoginDeAccess("::"))
    }
}
