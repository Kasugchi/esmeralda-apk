package cc.crove.esmeralda

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Guarda la sesión (JWT de Access) y el `state` del login en curso, cifrados con una clave
 * del Keystore de Android. Si el cifrado falla (Keystore dañado), se borra y se reintenta;
 * si aun así falla, se guarda solo en memoria (habrá que iniciar sesión en cada arranque).
 */
class AlmacenSesion(context: Context) {

    private val prefs: SharedPreferences? = abre(context.applicationContext)
    private var memoria: Datos? = null
    private var stateMemoria: String? = null

    fun lee(): Datos? {
        val p = prefs ?: return memoria
        val jwt = p.getString(JWT, null) ?: return null
        val email = p.getString(EMAIL, null) ?: return null
        val exp = p.getLong(EXP, 0L)
        if (jwt.isEmpty() || exp <= 0L) return null
        return Datos(jwt, exp, email)
    }

    fun guarda(d: Datos) {
        memoria = d
        prefs?.edit()?.putString(JWT, d.jwt)?.putLong(EXP, d.exp)?.putString(EMAIL, d.email)?.commit()
    }

    fun borra() {
        memoria = null
        prefs?.edit()?.remove(JWT)?.remove(EXP)?.remove(EMAIL)?.commit()
    }

    fun state(): String? = prefs?.getString(STATE, null) ?: stateMemoria

    /** Se escribe con commit(): Android puede matar la app mientras se está en Chrome. */
    fun guardaState(s: String) {
        stateMemoria = s
        prefs?.edit()?.putString(STATE, s)?.commit()
    }

    fun borraState() {
        stateMemoria = null
        prefs?.edit()?.remove(STATE)?.commit()
    }

    private companion object {
        const val FICHERO = "sesion_cifrada"
        const val JWT = "jwt"
        const val EXP = "exp"
        const val EMAIL = "email"
        const val STATE = "state"

        fun abre(ctx: Context): SharedPreferences? =
            try {
                crea(ctx)
            } catch (e: Exception) {
                try {
                    ctx.deleteSharedPreferences(FICHERO)
                    crea(ctx)
                } catch (e2: Exception) {
                    null
                }
            }

        fun crea(ctx: Context): SharedPreferences {
            val clave = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                ctx,
                FICHERO,
                clave,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}
