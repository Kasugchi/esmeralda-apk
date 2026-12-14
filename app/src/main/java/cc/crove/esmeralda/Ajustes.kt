package cc.crove.esmeralda

import android.content.Context

/** Ajustes de la app en este dispositivo («Opciones» de la barra inferior). */
class Ajustes(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var pantalla: String
        get() = p.getString("pantalla", "simple").takeIf { it in ReglasWeb.PANTALLAS } ?: "simple"
        set(v) = p.edit().putString("pantalla", v).apply()

    var vibracion: Boolean
        get() = p.getBoolean("vibracion", true)
        set(v) = p.edit().putBoolean("vibracion", v).apply()

    var accionesAdmin: Boolean
        get() = p.getBoolean("acciones_admin", false)
        set(v) = p.edit().putBoolean("acciones_admin", v).apply()

    /** La barra de abajo escondida (queda solo el botón redondo de KairOS). */
    var barraOculta: Boolean
        get() = p.getBoolean("barra_oculta", false)
        set(v) = p.edit().putBoolean("barra_oculta", v).apply()

    /** Sitio del botón redondo con la barra oculta (fracción 0..1 del hueco libre; por defecto, abajo al centro). */
    var circuloX: Float
        get() = p.getFloat("circulo_x", 0.5f)
        set(v) = p.edit().putFloat("circulo_x", v).apply()

    var circuloY: Float
        get() = p.getFloat("circulo_y", 1f)
        set(v) = p.edit().putFloat("circulo_y", v).apply()

    /** Último `admin` que dijo `/api/me` (para pintar la barra al instante; se vuelve a preguntar). */
    var esAdmin: Boolean
        get() = p.getBoolean("es_admin", false)
        set(v) = p.edit().putBoolean("es_admin", v).apply()
}
