package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PuenteTest {

    @Test
    fun vibraEntreCeroYQuinientos() {
        assertEquals(0, PuenteJs.normalizaVibra(-5))
        assertEquals(0, PuenteJs.normalizaVibra(0))
        assertEquals(10, PuenteJs.normalizaVibra(10))
        assertEquals(500, PuenteJs.normalizaVibra(500))
        assertEquals(500, PuenteJs.normalizaVibra(5000))
    }

    @Test
    fun pantallaSoloSimpleODoble() {
        assertTrue(PuenteJs.pantallaValida("simple"))
        assertTrue(PuenteJs.pantallaValida("doble"))
        assertFalse(PuenteJs.pantallaValida("triple"))
        assertFalse(PuenteJs.pantallaValida(""))
        assertFalse(PuenteJs.pantallaValida(null))
    }

    @Test
    fun resultadosDelGuardado() {
        assertTrue(PuenteJs.resultadoValido("ok"))
        assertTrue(PuenteJs.resultadoValido("nada"))
        assertTrue(PuenteJs.resultadoValido("error"))
        assertFalse(PuenteJs.resultadoValido("OK"))
        assertFalse(PuenteJs.resultadoValido(""))
        assertFalse(PuenteJs.resultadoValido("undefined"))
        assertFalse(PuenteJs.resultadoValido(null))
    }
}
