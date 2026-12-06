package cc.crove.esmeralda

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Sesión de Cloudflare Access que llega del Worker por el deep link. [exp] en segundos (epoch). */
data class Datos(val jwt: String, val exp: Long, val email: String)

/**
 * Lógica pura de la sesión (sin Android, para poder probarla en la JVM).
 * La firma del JWT ya la ha comprobado el Worker (`/apk/login`); aquí se comprueba que el
 * enlace viene del login que abrió esta app (`state`), que el JWT tiene forma de JWT y que
 * es de la aplicación de Access del juego (aud, iss) y cuadra con exp y email del enlace.
 */
object Sesion {
    /** Si quedan menos de estos segundos, se intenta renovar al abrir la app. */
    const val MARGEN_RENOVAR_S = 86_400L

    private const val PREFIJO = "esmeralda://login"
    private val PARTE_JWT = Regex("[A-Za-z0-9_-]+")
    private val aleatorio = SecureRandom()

    /** 32 bytes aleatorios en base64url sin relleno (43 caracteres). */
    fun nuevoState(): String {
        val b = ByteArray(32)
        aleatorio.nextBytes(b)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    fun urlLogin(state: String): String = Config.URL_LOGIN + "?state=" + state

    /**
     * `esmeralda://login#jwt=…&exp=…&email=…&state=…` → [Datos], o null si falta algo, está
     * mal formado, es de otra app de Access o el `state` no es el que esperamos.
     * Sin [stateEsperado] (no hay login en curso) siempre es null.
     */
    fun parseDeepLink(uri: String, stateEsperado: String?): Datos? {
        if (stateEsperado.isNullOrEmpty()) return null
        val almohadilla = uri.indexOf('#')
        if (almohadilla < 0) return null
        val base = uri.substring(0, almohadilla)
        if (!base.equals(PREFIJO, ignoreCase = true) && !base.equals("$PREFIJO/", ignoreCase = true)) return null

        val params = HashMap<String, String>()
        for (trozo in uri.substring(almohadilla + 1).split('&')) {
            if (trozo.isEmpty()) continue
            val igual = trozo.indexOf('=')
            if (igual <= 0) return null
            val clave = trozo.substring(0, igual)
            val valor = try {
                URLDecoder.decode(trozo.substring(igual + 1), StandardCharsets.UTF_8.name())
            } catch (e: IllegalArgumentException) {
                return null
            }
            if (params.put(clave, valor) != null) return null // clave repetida
        }

        val state = params["state"] ?: return null
        if (!iguales(state, stateEsperado)) return null

        val jwt = params["jwt"] ?: return null
        val partes = jwt.split('.')
        if (partes.size != 3 || partes.any { !PARTE_JWT.matches(it) }) return null

        val exp = params["exp"]?.toLongOrNull() ?: return null
        if (exp <= 0) return null
        val email = params["email"] ?: return null
        if (email.isBlank() || !email.contains('@')) return null

        val carga = try {
            String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (!audValido(carga)) return null
        if (textoJson(carga, "iss") != Config.ACCESS_ISS) return null
        if (numeroJson(carga, "exp") != exp) return null
        if (!textoJson(carga, "email").equals(email, ignoreCase = true)) return null

        return Datos(jwt, exp, email)
    }

    /** true si al JWT le queda vida en el instante [ahora] (segundos). */
    fun valida(d: Datos, ahora: Long): Boolean = d.exp > ahora

    /** true si quedan menos de [MARGEN_RENOVAR_S] segundos (o ya ha caducado). */
    fun caducaPronto(d: Datos, ahora: Long): Boolean = d.exp - ahora < MARGEN_RENOVAR_S

    private fun iguales(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(StandardCharsets.UTF_8), b.toByteArray(StandardCharsets.UTF_8))

    // Lectura mínima del JSON de la carga (Access usa campos simples; org.json no existe en
    // las pruebas de JVM).
    private fun audValido(carga: String): Boolean {
        Regex("\"aud\"\\s*:\\s*\\[([^\\]]*)]").find(carga)?.let { m ->
            return Regex("\"([^\"]*)\"").findAll(m.groupValues[1]).any { it.groupValues[1] == Config.ACCESS_AUD }
        }
        return textoJson(carga, "aud") == Config.ACCESS_AUD
    }

    private fun textoJson(carga: String, clave: String): String? =
        Regex("\"$clave\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(carga)?.groupValues?.get(1)?.replace("\\/", "/")

    private fun numeroJson(carga: String, clave: String): Long? =
        Regex("\"$clave\"\\s*:\\s*(\\d+)").find(carga)?.groupValues?.get(1)?.toLongOrNull()
}
