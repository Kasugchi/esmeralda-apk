package cc.crove.esmeralda

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Llamadas nativas a la API del Worker con la cookie de Access (la misma que el WebView).
 * Sin seguir redirecciones: si Access manda al login (302), es que la sesión no vale.
 * Bloqueante: llamar fuera del hilo principal (WorkManager, corrutinas en IO).
 */
class ApiJuego(private val cliente: OkHttpClient = compartido) {

    enum class Resultado { OK, SESION, RED, RECHAZO }

    fun enviaPasos(jwt: String, json: String): Resultado = envia("POST", "api/app/pasos", jwt, json)

    fun envia(metodo: String, ruta: String, jwt: String, json: String?): Resultado =
        llama(metodo, ruta, jwt, json).first

    /** GET que devuelve también el cuerpo (si la respuesta es OK). */
    fun obtiene(ruta: String, jwt: String): Pair<Resultado, String?> = llama("GET", ruta, jwt, null)

    private fun llama(metodo: String, ruta: String, jwt: String, json: String?): Pair<Resultado, String?> {
        val cuerpo = json?.toRequestBody(TIPO_JSON)
        val b = Request.Builder()
            .url(Config.URL_JUEGO + ruta)
            .header("Cookie", "CF_Authorization=$jwt")
            .header("Accept", "application/json")
            .method(metodo, cuerpo)
        // La API de admin rechaza escrituras sin un Origin del propio dominio (contra CSRF).
        if (metodo != "GET" && metodo != "HEAD") b.header("Origin", ORIGEN)
        return try {
            cliente.newCall(b.build()).execute().use { r ->
                val res = clasifica(r.code)
                res to (if (res == Resultado.OK) r.body?.string() else null)
            }
        } catch (e: IOException) {
            Resultado.RED to null
        }
    }

    companion object {
        private val TIPO_JSON = "application/json; charset=utf-8".toMediaType()
        private const val ORIGEN = "https://poke.crove.cc"

        val compartido: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        /**
         * 2xx → OK; 3xx (login de Access), 401, 403 → SESION (no reintentar: hace falta abrir la app);
         * 429 y 5xx → RED (se puede reintentar); el resto → RECHAZO (no reintentar).
         */
        fun clasifica(codigo: Int): Resultado = when {
            codigo in 200..299 -> Resultado.OK
            codigo in 300..399 || codigo == 401 || codigo == 403 -> Resultado.SESION
            codigo == 429 || codigo >= 500 -> Resultado.RED
            else -> Resultado.RECHAZO
        }
    }
}
