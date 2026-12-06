package cc.crove.esmeralda

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Una sesión de ejercicio leída de Health Connect, ya con el tipo traducido. */
data class SesionEjercicio(val tipo: String, val inicio: Instant, val fin: Instant)

data class Ejercicio(val tipo: String, val min: Int)

/** Lo que se manda por día a `POST /api/app/pasos`. [fecha] en `YYYY-MM-DD` (zona del móvil). */
data class DiaPasos(val fecha: String, val pasos: Long, val ejercicio: List<Ejercicio>)

/** Lógica pura de los pasos (sin Android ni Health Connect, para probarla en la JVM). */
object Pasos {
    const val DIAS = 7
    const val MAX_PASOS = 200_000L
    const val MAX_MIN = 1440

    /**
     * Agrupa las sesiones por el día local en que empiezan y suma los minutos del mismo tipo.
     * Minutos entre 0 y [MAX_MIN] (sesiones con el fin antes del inicio cuentan 0).
     */
    fun ejercicioPorDia(sesiones: List<SesionEjercicio>, zona: ZoneId): Map<LocalDate, List<Ejercicio>> {
        val porDia = LinkedHashMap<LocalDate, LinkedHashMap<String, Long>>()
        for (s in sesiones.sortedBy { it.inicio }) {
            val dia = s.inicio.atZone(zona).toLocalDate()
            val min = Duration.between(s.inicio, s.fin).toMinutes().coerceAtLeast(0)
            val tipos = porDia.getOrPut(dia) { LinkedHashMap() }
            tipos[s.tipo] = (tipos[s.tipo] ?: 0L) + min
        }
        return porDia.mapValues { (_, tipos) ->
            tipos.map { (tipo, min) -> Ejercicio(tipo, min.coerceIn(0, MAX_MIN.toLong()).toInt()) }
        }
    }

    /** Los [DIAS] días que acaban en [hoy], en orden, con 0 pasos donde no haya datos. */
    fun construyeDias(
        pasos: Map<LocalDate, Long>,
        ejercicio: Map<LocalDate, List<Ejercicio>>,
        hoy: LocalDate,
    ): List<DiaPasos> = (DIAS - 1 downTo 0).map { atras ->
        val dia = hoy.minusDays(atras.toLong())
        DiaPasos(
            fecha = dia.toString(),
            pasos = (pasos[dia] ?: 0L).coerceIn(0L, MAX_PASOS),
            ejercicio = ejercicio[dia] ?: emptyList(),
        )
    }

    /** `{"dias":[{"fecha":…,"pasos":…,"ejercicio":[{"tipo":…,"min":…}]}]}` */
    fun json(dias: List<DiaPasos>): String = buildString {
        append("{\"dias\":[")
        dias.forEachIndexed { i, d ->
            if (i > 0) append(',')
            append("{\"fecha\":").append(texto(d.fecha))
            append(",\"pasos\":").append(d.pasos)
            append(",\"ejercicio\":[")
            d.ejercicio.forEachIndexed { j, e ->
                if (j > 0) append(',')
                append("{\"tipo\":").append(texto(e.tipo)).append(",\"min\":").append(e.min).append('}')
            }
            append("]}")
        }
        append("]}")
    }

    private fun texto(s: String): String = buildString {
        append('"')
        for (c in s) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append(String.format("\\u%04x", c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}
