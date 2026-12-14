package cc.crove.esmeralda

import android.app.Activity
import android.content.res.ColorStateList
import android.util.TypedValue
import android.annotation.SuppressLint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * La barra de abajo (diseño B): Chat · Equipo · [KairOS] · La Senda · Menú, con el botón redondo de KairOS en el
 * centro. Se puede ocultar con la pestaña de la derecha (queda solo el botón redondo, que la vuelve a sacar) y
 * nunca pisa la barra de Android: deja debajo su alto aunque esté escondida (pantalla completa). Con la barra
 * oculta, el botón redondo se puede arrastrar a otro sitio (se guarda; tocarlo sin arrastrar saca la barra).
 *
 * [barra] va al final de [columna] (debajo del juego); [circulo] y [pestana] van encima de todo, en la caja raíz.
 */
class BarraApp(
    private val act: Activity,
    private val ajustes: Ajustes,
    private val columna: LinearLayout,
    private val alTocar: (String) -> Unit,
) {
    val barra = LinearLayout(act)
    val circulo = ImageButton(act)
    val pestana = ImageButton(act)

    private val fila = LinearLayout(act)
    private val huecos = mutableMapOf<String, Triple<FrameLayout, ImageView, TextView>>()
    private var nav = 0
    private var navIzq = 0
    private var navDer = 0
    private var arriba = 0
    private var teclado = false
    private var horizontal = false
    private var etiquetaCentro: TextView? = null

    /** Botón marcado (la sección que se abrió desde la barra), o null. */
    var activo: String? = null
        set(v) {
            field = v
            pinta()
        }

    init {
        barra.orientation = LinearLayout.VERTICAL
        barra.setBackgroundColor(color(R.color.barra))
        val raya = View(act)
        raya.setBackgroundColor(color(R.color.borde))
        barra.addView(raya, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        fila.orientation = LinearLayout.HORIZONTAL
        barra.addView(fila, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ALTO)))
        val fondoToque = TypedValue().also {
            act.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }.resourceId
        for ((i, b) in ReglasBarra.BOTONES.withIndex()) {
            val hueco = LinearLayout(act)
            hueco.orientation = LinearLayout.VERTICAL
            hueco.gravity = Gravity.CENTER
            if (i == ReglasBarra.CENTRO) {
                // Sitio del botón redondo (que va por encima, en la caja); aquí el nombre, debajo del círculo
                val t = etiqueta(R.string.barra_kairos)
                t.setPadding(0, dp(30), 0, 0)
                t.setTextColor(color(R.color.acento))
                hueco.addView(t)
                etiquetaCentro = t
                hueco.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            } else {
                val pastilla = FrameLayout(act)
                val icono = ImageView(act)
                icono.setImageResource(ICONOS.getValue(b))
                pastilla.addView(icono, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
                hueco.addView(pastilla, LinearLayout.LayoutParams(dp(56), dp(30)))
                val t = etiqueta(NOMBRES.getValue(b))
                hueco.addView(t)
                hueco.contentDescription = act.getString(NOMBRES.getValue(b))
                if (fondoToque != 0) hueco.setBackgroundResource(fondoToque)
                hueco.setOnClickListener { alTocar(b) }
                huecos[b] = Triple(pastilla, icono, t)
            }
            fila.addView(hueco, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }

        circulo.setBackgroundResource(R.drawable.circulo_acento)
        circulo.setImageResource(R.drawable.ic_kairos)
        circulo.imageTintList = ColorStateList.valueOf(color(R.color.sobre_acento))
        circulo.scaleType = ImageView.ScaleType.CENTER
        circulo.elevation = dp(8).toFloat()
        circulo.contentDescription = act.getString(R.string.barra_kairos)
        circulo.setOnClickListener {
            if (ajustes.barraOculta) {
                ajustes.barraOculta = false
                aplica()
            } else {
                alTocar("kairos")
            }
        }

        arrastre()

        pestana.setBackgroundResource(R.drawable.pestana)
        pestana.setImageResource(R.drawable.ic_bajar)
        pestana.imageTintList = ColorStateList.valueOf(color(R.color.texto_suave))
        pestana.scaleType = ImageView.ScaleType.CENTER
        pestana.contentDescription = act.getString(R.string.barra_ocultar)
        pestana.setOnClickListener {
            ajustes.barraOculta = true
            aplica()
        }
        pinta()
    }

    /** Lo que ocupan las barras de Android (aunque estén escondidas) y si el teclado está fuera. */
    fun insets(izq: Int, der: Int, abajo: Int, conTeclado: Boolean, arribaSistema: Int = 0) {
        arriba = arribaSistema
        navIzq = izq
        navDer = der
        nav = abajo
        teclado = conTeclado
        aplica()
    }

    fun orientacion(enHorizontal: Boolean) {
        horizontal = enHorizontal
        aplica()
    }

    /** Coloca la barra, el botón redondo y la pestaña según esté visible u oculta. */
    fun aplica() {
        val oculta = ajustes.barraOculta
        val alto = dp(if (horizontal) ALTO_HORIZONTAL else ALTO)
        fila.layoutParams = fila.layoutParams.also { it.height = alto }
        for ((_, h) in huecos) h.third.visibility = if (horizontal) View.GONE else View.VISIBLE
        etiquetaCentro?.visibility = if (horizontal) View.GONE else View.VISIBLE
        barra.setPadding(navIzq, 0, navDer, nav)
        barra.visibility = if (oculta || teclado) View.GONE else View.VISIBLE
        // Oculta: el juego tampoco baja hasta la barra de Android (deslizar desde abajo no toca los controles)
        columna.setPadding(navIzq, 0, navDer, if (oculta && !teclado) nav else 0)

        val tam = dp(if (oculta) 56 else if (horizontal) 52 else 64)
        if (oculta) {
            circulo.layoutParams = FrameLayout.LayoutParams(tam, tam, Gravity.TOP or Gravity.START)
            colocaOculto()
        } else {
            circulo.layoutParams = FrameLayout.LayoutParams(tam, tam, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).also {
                it.bottomMargin = ReglasBarra.margenCirculo(false, nav, alto, tam, dp(12))
            }
        }
        circulo.alpha = if (oculta) 0.9f else 1f
        circulo.visibility = if (teclado) View.GONE else View.VISIBLE

        pestana.layoutParams = FrameLayout.LayoutParams(dp(52), dp(26), Gravity.BOTTOM or Gravity.END).also {
            it.bottomMargin = nav + alto
            it.rightMargin = navDer + dp(10)
        }
        pestana.visibility = if (oculta || teclado) View.GONE else View.VISIBLE
    }

    /**
     * Hueco libre del botón oculto (px, contados desde el relleno de la caja, que ya deja la muesca): [minX, maxX,
     * minY, maxY], fuera de las barras de Android aunque estén escondidas. Null si la pantalla aún no tiene tamaño.
     */
    private fun limites(): IntArray? {
        val caja = circulo.parent as? View ?: return null
        if (caja.width == 0 || caja.height == 0) return null
        val ancho = caja.width - caja.paddingLeft - caja.paddingRight
        val alto = caja.height - caja.paddingTop - caja.paddingBottom
        val tam = circulo.layoutParams.width
        val m = dp(8)
        val izq = (navIzq - caja.paddingLeft).coerceAtLeast(0) + m
        val der = (navDer - caja.paddingRight).coerceAtLeast(0) + m
        val sup = (arriba - caja.paddingTop).coerceAtLeast(0) + m
        val inf = ReglasBarra.margenCirculo(true, nav - caja.paddingBottom, 0, tam, dp(12))
        return intArrayOf(izq, ancho - der - tam, sup, alto - inf - tam)
    }

    /** Pone el botón oculto en su sitio guardado (si la pantalla aún no se ha medido, en cuanto se mida). */
    private fun colocaOculto() {
        val l = limites() ?: run { circulo.post { if (ajustes.barraOculta && limites() != null) colocaOculto() }; return }
        val lp = circulo.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = ReglasBarra.desdeFraccion(ajustes.circuloX, l[0], l[1])
        lp.topMargin = ReglasBarra.desdeFraccion(ajustes.circuloY, l[2], l[3])
        circulo.layoutParams = lp
    }

    /** Con la barra oculta, el botón redondo se arrastra; un toque sin moverlo sigue siendo un clic. */
    @SuppressLint("ClickableViewAccessibility") // el toque sin arrastre llama a performClick()
    private fun arrastre() {
        var x0 = 0f
        var y0 = 0f
        var izq0 = 0
        var arr0 = 0
        var arrastrando = false
        circulo.setOnTouchListener { v, e ->
            if (!ajustes.barraOculta) return@setOnTouchListener false
            val lp = v.layoutParams as FrameLayout.LayoutParams
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = e.rawX
                    y0 = e.rawY
                    izq0 = lp.leftMargin
                    arr0 = lp.topMargin
                    arrastrando = false
                    v.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - x0
                    val dy = e.rawY - y0
                    if (!arrastrando && ReglasBarra.esArrastre(dx, dy, dp(8))) {
                        arrastrando = true
                        v.isPressed = false
                    }
                    if (arrastrando) {
                        val l = limites() ?: return@setOnTouchListener true
                        lp.leftMargin = (izq0 + dx.toInt()).coerceIn(l[0], maxOf(l[0], l[1]))
                        lp.topMargin = (arr0 + dy.toInt()).coerceIn(l[2], maxOf(l[2], l[3]))
                        v.layoutParams = lp
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    if (arrastrando) {
                        limites()?.let { l ->
                            ajustes.circuloX = ReglasBarra.aFraccion(lp.leftMargin.toFloat(), l[0], l[1])
                            ajustes.circuloY = ReglasBarra.aFraccion(lp.topMargin.toFloat(), l[2], l[3])
                        }
                    } else {
                        v.performClick()
                    }
                }
                MotionEvent.ACTION_CANCEL -> v.isPressed = false
            }
            true
        }
    }

    private fun pinta() {
        for ((b, h) in huecos) {
            val on = b == activo
            val c = color(if (on) R.color.acento else R.color.texto_suave)
            h.first.background = if (on) ContextCompat.getDrawable(act, R.drawable.pastilla_activa) else null
            h.second.imageTintList = ColorStateList.valueOf(c)
            h.third.setTextColor(c)
            h.first.parent?.let { (it as View).isSelected = on }
        }
    }

    private fun etiqueta(texto: Int): TextView {
        val t = TextView(act)
        t.text = act.getString(texto)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        t.setTextColor(color(R.color.texto_suave))
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(3), 0, 0)
        return t
    }

    private fun color(id: Int) = ContextCompat.getColor(act, id)

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).toInt()

    private companion object {
        const val ALTO = 64
        const val ALTO_HORIZONTAL = 48
        val ICONOS = mapOf(
            "chat" to R.drawable.ic_chat,
            "equipo" to R.drawable.ic_equipo,
            "pasos" to R.drawable.ic_senda,
            "menu" to R.drawable.ic_menu,
        )
        val NOMBRES = mapOf(
            "chat" to R.string.barra_chat,
            "equipo" to R.string.barra_equipo,
            "pasos" to R.string.barra_senda,
            "menu" to R.string.barra_menu,
        )
    }
}
