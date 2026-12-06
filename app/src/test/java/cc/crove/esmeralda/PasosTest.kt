package cc.crove.esmeralda

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PasosTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    @Test
    fun ejercicioPorDiaLocalYSumandoElMismoTipo() {
        // 23:30 hora de Madrid del 5 de diciembre = 22:30 UTC: cuenta para el día 5, no el 6
        val s = listOf(
            SesionEjercicio("correr", Instant.parse("2026-12-05T22:30:00Z"), Instant.parse("2026-12-05T23:10:00Z")),
            SesionEjercicio("correr", Instant.parse("2026-12-05T08:00:00Z"), Instant.parse("2026-12-05T08:20:00Z")),
            SesionEjercicio("gimnasio", Instant.parse("2026-12-06T17:00:00Z"), Instant.parse("2026-12-06T18:30:00Z")),
        )
        val m = Pasos.ejercicioPorDia(s, madrid)
        assertEquals(listOf(Ejercicio("correr", 60)), m[LocalDate.parse("2026-12-05")])
        assertEquals(listOf(Ejercicio("gimnasio", 90)), m[LocalDate.parse("2026-12-06")])
    }

    @Test
    fun minutosEntreCeroY1440() {
        val s = listOf(
            SesionEjercicio("raro", Instant.parse("2026-12-05T10:00:00Z"), Instant.parse("2026-12-05T09:00:00Z")),
            SesionEjercicio("largo", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-04T00:00:00Z")),
            SesionEjercicio("largo", Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-01T12:00:00Z")),
        )
        val m = Pasos.ejercicioPorDia(s, ZoneId.of("UTC"))
        assertEquals(listOf(Ejercicio("raro", 0)), m[LocalDate.parse("2026-12-05")])
        assertEquals(listOf(Ejercicio("largo", 1440)), m[LocalDate.parse("2026-12-01")])
    }

    @Test
    fun sieteDiasEnOrdenConCerosYLimites() {
        val hoy = LocalDate.parse("2026-12-06")
        val pasos = mapOf(
            LocalDate.parse("2026-12-06") to 8432L,
            LocalDate.parse("2026-12-03") to 999_999L,
            LocalDate.parse("2026-12-02") to -4L,
            LocalDate.parse("2026-11-20") to 5000L, // fuera de la ventana
        )
        val ej = mapOf(LocalDate.parse("2026-12-05") to listOf(Ejercicio("correr", 30)))
        val dias = Pasos.construyeDias(pasos, ej, hoy)
        assertEquals(7, dias.size)
        assertEquals("2026-11-30", dias.first().fecha)
        assertEquals("2026-12-06", dias.last().fecha)
        assertEquals(8432L, dias.last().pasos)
        assertEquals(200_000L, dias.first { it.fecha == "2026-12-03" }.pasos)
        assertEquals(0L, dias.first { it.fecha == "2026-12-02" }.pasos)
        assertEquals(0L, dias.first { it.fecha == "2026-12-04" }.pasos)
        assertEquals(listOf(Ejercicio("correr", 30)), dias.first { it.fecha == "2026-12-05" }.ejercicio)
        assertEquals(emptyList<Ejercicio>(), dias.first { it.fecha == "2026-12-06" }.ejercicio)
    }

    @Test
    fun jsonComoPideElServidor() {
        val dias = listOf(
            DiaPasos("2026-12-05", 100, listOf(Ejercicio("correr", 30), Ejercicio("pe\"sas\\", 5))),
            DiaPasos("2026-12-06", 0, emptyList()),
        )
        assertEquals(
            """{"dias":[{"fecha":"2026-12-05","pasos":100,"ejercicio":[{"tipo":"correr","min":30},""" +
                """{"tipo":"pe\"sas\\","min":5}]},{"fecha":"2026-12-06","pasos":0,"ejercicio":[]}]}""",
            Pasos.json(dias),
        )
    }
}
