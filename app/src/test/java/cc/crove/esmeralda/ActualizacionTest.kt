package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActualizacionTest {
    private val release = """
        {"url":"https://api.github.com/repos/Kasugchi/esmeralda-apk/releases/1","tag_name":"v1.0.14","name":"Esmeralda 1.0.14",
         "assets":[{"name":"notas.txt","browser_download_url":"https://github.com/x/notas.txt"},
                   {"name":"esmeralda-1.0.14.apk","browser_download_url":"https://github.com/Kasugchi/esmeralda-apk/releases/download/v1.0.14/esmeralda-1.0.14.apk"}]}
    """.trimIndent()

    @Test
    fun leeLaVersionYLaApk() {
        val n = Actualizacion.lee(release)!!
        assertEquals(14, n.codigo)
        assertEquals("1.0.14", n.nombre)
        assertEquals("https://github.com/Kasugchi/esmeralda-apk/releases/download/v1.0.14/esmeralda-1.0.14.apk", n.url)
    }

    @Test
    fun sinApkOSinVersionNoHayNada() {
        assertNull(Actualizacion.lee("""{"tag_name":"v1.0.14","assets":[]}"""))
        assertNull(Actualizacion.lee("""{"browser_download_url":"https://x/a.apk"}"""))
        assertNull(Actualizacion.lee(""))
        assertNull(Actualizacion.lee(null))
        assertNull(Actualizacion.lee("""{"tag_name":"v1.0.14","assets":[{"browser_download_url":"http://inseguro/a.apk"}]}"""))
    }

    @Test
    fun soloEsNuevaSiEsMayor() {
        val n = Actualizacion.Nueva(14, "1.0.14", "https://x/a.apk")
        assertTrue(Actualizacion.esNueva(n, 13))
        assertFalse(Actualizacion.esNueva(n, 14))
        assertFalse(Actualizacion.esNueva(n, 15))
        assertFalse(Actualizacion.esNueva(null, 1))
    }

    @Test
    fun miraSolaCadaSeisHoras() {
        val h = 60L * 60 * 1000
        assertTrue(Actualizacion.tocaMirar(0, 10 * h))
        assertFalse(Actualizacion.tocaMirar(10 * h, 15 * h))
        assertTrue(Actualizacion.tocaMirar(10 * h, 16 * h))
        assertTrue(Actualizacion.tocaMirar(10 * h, 5 * h)) // el reloj ha ido hacia atrás
    }
}
