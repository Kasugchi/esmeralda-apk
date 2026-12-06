package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SesionTest {

    private val state = "estadoDePrueba_0123456789-abcdefghijklmnopq"

    private fun b64(s: String) =
        Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))

    /** JWT con la forma de los de Access (la firma no se comprueba en la app: lo hace el Worker). */
    private fun jwt(
        exp: Long = 2000000000,
        email: String = "k@x.com",
        aud: String = "[\"${Config.ACCESS_AUD}\"]",
        iss: String = Config.ACCESS_ISS,
    ): String {
        val cabecera = b64("""{"alg":"RS256","kid":"abc"}""")
        val carga = b64("""{"aud":$aud,"email":"$email","exp":$exp,"iat":1700000000,"iss":"$iss","sub":"s"}""")
        return "$cabecera.$carga.ZmlybWE"
    }

    private fun enlace(
        token: String = jwt(),
        exp: String = "2000000000",
        email: String = "k%40x.com",
        st: String? = state,
    ): String {
        val s = if (st == null) "" else "&state=$st"
        return "esmeralda://login#jwt=$token&exp=$exp&email=$email$s"
    }

    @Test
    fun enlaceBuenoDaLosDatos() {
        val t = jwt()
        assertEquals(Datos(t, 2000000000, "k@x.com"), Sesion.parseDeepLink(enlace(token = t), state))
    }

    @Test
    fun audEnTextoSueltoTambienVale() {
        val t = jwt(aud = "\"${Config.ACCESS_AUD}\"")
        assertEquals(Datos(t, 2000000000, "k@x.com"), Sesion.parseDeepLink(enlace(token = t), state))
    }

    @Test
    fun issConBarrasEscapadasVale() {
        val t = jwt(iss = Config.ACCESS_ISS.replace("/", "\\/"))
        assertEquals(Datos(t, 2000000000, "k@x.com"), Sesion.parseDeepLink(enlace(token = t), state))
    }

    @Test
    fun jwtVacioOMalFormado() {
        assertNull(Sesion.parseDeepLink(enlace(token = ""), state))
        assertNull(Sesion.parseDeepLink(enlace(token = "a.b"), state))
        assertNull(Sesion.parseDeepLink(enlace(token = "a.b.c.d"), state))
        assertNull(Sesion.parseDeepLink(enlace(token = "a..c"), state))
        // tres partes pero la carga no es JSON de Access
        assertNull(Sesion.parseDeepLink(enlace(token = "a.b.c"), state))
        assertNull(Sesion.parseDeepLink(enlace(token = "a.b%20b.c"), state))
    }

    @Test
    fun expQueFaltaONoEsNumero() {
        assertNull(Sesion.parseDeepLink("esmeralda://login#jwt=${jwt()}&email=k%40x.com&state=$state", state))
        assertNull(Sesion.parseDeepLink(enlace(exp = "mañana"), state))
        assertNull(Sesion.parseDeepLink(enlace(exp = ""), state))
        assertNull(Sesion.parseDeepLink(enlace(exp = "-5"), state))
    }

    @Test
    fun expOEmailQueNoCuadranConElJwt() {
        assertNull(Sesion.parseDeepLink(enlace(exp = "2000000001"), state))
        assertNull(Sesion.parseDeepLink(enlace(email = "otro%40x.com"), state))
        assertNull(Sesion.parseDeepLink(enlace(email = ""), state))
    }

    @Test
    fun otroEsquemaOOtroDestino() {
        val bueno = enlace()
        assertNull(Sesion.parseDeepLink(bueno.replace("esmeralda://", "https://"), state))
        assertNull(Sesion.parseDeepLink(bueno.replace("esmeralda://login", "esmeralda://otro"), state))
        assertNull(Sesion.parseDeepLink(bueno.replace("esmeralda://login", "otra://login"), state))
        assertNull(Sesion.parseDeepLink("esmeralda://login", state))
        assertNull(Sesion.parseDeepLink("", state))
    }

    @Test
    fun otroAudUOtroEmisor() {
        assertNull(Sesion.parseDeepLink(enlace(token = jwt(aud = "[\"otra-app\"]")), state))
        assertNull(Sesion.parseDeepLink(enlace(token = jwt(aud = "\"otra-app\"")), state))
        assertNull(Sesion.parseDeepLink(enlace(token = jwt(iss = "https://otro.cloudflareaccess.com")), state))
    }

    @Test
    fun stateQueFaltaONoCoincide() {
        assertNull(Sesion.parseDeepLink(enlace(st = null), state))
        assertNull(Sesion.parseDeepLink(enlace(st = "otro"), state))
        assertNull(Sesion.parseDeepLink(enlace(st = ""), ""))
        // sin login en curso (no hay state guardado) no se acepta nada
        assertNull(Sesion.parseDeepLink(enlace(), null))
        // state repetido en el enlace: se rechaza
        assertNull(Sesion.parseDeepLink(enlace() + "&state=$state", state))
    }

    @Test
    fun validaYCaducaPronto() {
        val d = Datos("a.b.c", 1000, "k@x.com")
        assertTrue(Sesion.valida(d, 999))
        assertFalse(Sesion.valida(d, 1000))
        assertFalse(Sesion.valida(d, 2000))
        assertTrue(Sesion.caducaPronto(d, 1000 - 86399))
        assertFalse(Sesion.caducaPronto(d, 1000 - 86400))
        assertTrue(Sesion.caducaPronto(d, 5000))
    }

    @Test
    fun stateAleatorio() {
        val a = Sesion.nuevoState()
        val b = Sesion.nuevoState()
        assertEquals(43, a.length) // 32 bytes en base64url sin relleno
        assertTrue(a.matches(Regex("[A-Za-z0-9_-]+")))
        assertNotEquals(a, b)
    }

    @Test
    fun urlDeLoginLlevaElState() {
        assertEquals("https://poke.crove.cc/apk/login?state=abc_-1", Sesion.urlLogin("abc_-1"))
    }
}
