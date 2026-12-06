package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiJuegoTest {

    @Test
    fun clasificaRespuestas() {
        assertEquals(ApiJuego.Resultado.OK, ApiJuego.clasifica(200))
        assertEquals(ApiJuego.Resultado.OK, ApiJuego.clasifica(204))
        assertEquals(ApiJuego.Resultado.SESION, ApiJuego.clasifica(302)) // redirección al login de Access
        assertEquals(ApiJuego.Resultado.SESION, ApiJuego.clasifica(401))
        assertEquals(ApiJuego.Resultado.SESION, ApiJuego.clasifica(403))
        assertEquals(ApiJuego.Resultado.RED, ApiJuego.clasifica(503))
        assertEquals(ApiJuego.Resultado.RED, ApiJuego.clasifica(429))
        assertEquals(ApiJuego.Resultado.RECHAZO, ApiJuego.clasifica(400))
        assertEquals(ApiJuego.Resultado.RECHAZO, ApiJuego.clasifica(404))
    }
}
