package cc.crove.esmeralda

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Lee de Health Connect los pasos y el ejercicio de los últimos 7 días (por día, zona del móvil)
 * y los manda a `POST /api/app/pasos`. Al abrir el juego y cada 15 min (mínimo de Android) con red.
 * Si la sesión de Access no vale, no reintenta: espera a la siguiente ventana y a que se abra la app.
 */
class SincroPasos(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        when (sincroniza(applicationContext)) {
            Resultado.REINTENTAR -> Result.retry()
            else -> Result.success()
        }
    }

    enum class Resultado { HECHO, NADA, REINTENTAR }

    companion object {
        private const val TRABAJO_PERIODICO = "pasos"
        private const val TRABAJO_AHORA = "pasos-ahora"
        const val PREFS = "app"
        const val K_CONECTADOS = "pasos_conectados"
        const val K_ULTIMA = "pasos_ultima"

        /** Lo mínimo para sincronizar (el permiso de segundo plano es opcional). */
        val PERMISOS: Set<String> = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        )

        /** Leer con la app cerrada (Android 14+ / Health Connect reciente). Si no se concede, solo con la app abierta. */
        const val PERMISO_SEGUNDO_PLANO = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

        fun conectados(ctx: Context): Boolean =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(K_CONECTADOS, false)

        fun marcaConectados(ctx: Context) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_CONECTADOS, true).apply()
        }

        fun ultima(ctx: Context): String =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_ULTIMA, null) ?: "nunca"

        private fun apunta(ctx: Context, texto: String) {
            val hora = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K_ULTIMA, "$hora · $texto").apply()
        }

        private fun conRed() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Cada 15 min con red. KEEP: no se reinicia el reloj cada vez que se abre la app. */
        fun programa(ctx: Context) {
            val p = PeriodicWorkRequestBuilder<SincroPasos>(15, TimeUnit.MINUTES)
                .setConstraints(conRed())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(TRABAJO_PERIODICO, ExistingPeriodicWorkPolicy.KEEP, p)
        }

        /** Una vez ya (al abrir el juego o al conectar). */
        fun ahora(ctx: Context) {
            val p = OneTimeWorkRequestBuilder<SincroPasos>().setConstraints(conRed()).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(TRABAJO_AHORA, ExistingWorkPolicy.REPLACE, p)
        }

        suspend fun sincroniza(ctx: Context): Resultado {
            if (HealthConnectClient.getSdkStatus(ctx) != HealthConnectClient.SDK_AVAILABLE) {
                apunta(ctx, "sin Health Connect")
                return Resultado.NADA
            }
            val sesion = AlmacenSesion(ctx).lee()
            if (sesion == null || !Sesion.valida(sesion, System.currentTimeMillis() / 1000)) {
                apunta(ctx, "sin sesión: se esperará a abrir la app")
                return Resultado.NADA
            }
            val cliente = HealthConnectClient.getOrCreate(ctx)
            val dias = try {
                if (!cliente.permissionController.getGrantedPermissions().containsAll(PERMISOS)) {
                    apunta(ctx, "sin permiso de Health Connect")
                    return Resultado.NADA
                }
                lee(cliente, ZoneId.systemDefault(), LocalDate.now())
            } catch (e: SecurityException) {
                // p. ej. lectura en segundo plano sin ese permiso: ya se hará con la app abierta
                apunta(ctx, "Health Connect no deja leer ahora (${e.javaClass.simpleName})")
                return Resultado.NADA
            } catch (e: Exception) {
                apunta(ctx, "error al leer Health Connect: ${e.javaClass.simpleName}")
                return Resultado.NADA
            }
            return when (ApiJuego().enviaPasos(sesion.jwt, Pasos.json(dias))) {
                ApiJuego.Resultado.OK -> {
                    apunta(ctx, "enviado (hoy ${dias.last().pasos} pasos)")
                    Resultado.HECHO
                }
                ApiJuego.Resultado.SESION -> {
                    apunta(ctx, "sesión caducada: se esperará a abrir la app")
                    Resultado.NADA
                }
                ApiJuego.Resultado.RED -> {
                    apunta(ctx, "sin red o servidor ocupado: se reintentará")
                    Resultado.REINTENTAR
                }
                ApiJuego.Resultado.RECHAZO -> {
                    apunta(ctx, "el servidor rechazó los datos")
                    Resultado.NADA
                }
            }
        }

        private suspend fun lee(cliente: HealthConnectClient, zona: ZoneId, hoy: LocalDate): List<DiaPasos> {
            val desde = hoy.minusDays(Pasos.DIAS - 1L).atStartOfDay()
            val hasta = hoy.plusDays(1).atStartOfDay()
            val grupos = cliente.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(desde, hasta),
                    timeRangeSlicer = Period.ofDays(1),
                ),
            )
            val pasos = grupos.associate { g ->
                g.startTime.toLocalDate() to (g.result[StepsRecord.COUNT_TOTAL] ?: 0L)
            }
            val sesiones = cliente.readRecords(
                ReadRecordsRequest(
                    recordType = ExerciseSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(
                        desde.atZone(zona).toInstant(),
                        hasta.atZone(zona).toInstant(),
                    ),
                ),
            ).records.map { r -> SesionEjercicio(tipoEjercicio(r.exerciseType), r.startTime, r.endTime) }
            return Pasos.construyeDias(pasos, Pasos.ejercicioPorDia(sesiones, zona), hoy)
        }

        fun tipoEjercicio(tipo: Int): String = when (tipo) {
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "caminar"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "correr"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "bici"
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "senderismo"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "natacion"
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "fuerza"
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "pesas"
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "yoga"
            ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "baile"
            ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "futbol"
            ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT -> "otro"
            else -> "tipo_$tipo"
        }
    }
}
