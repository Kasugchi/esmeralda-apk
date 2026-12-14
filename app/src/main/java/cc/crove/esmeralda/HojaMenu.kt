package cc.crove.esmeralda

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * El menú de la app (el mismo para ☰ y para Atrás): una hoja que sube desde abajo, por secciones, con interruptores
 * para los ajustes. Se monta con [titulo], [seccion], [fila], [interruptor] y [botones], y se enseña con [muestra].
 */
class HojaMenu(private val act: Activity, private val navAbajo: Int) {
    private val dialogo = Dialog(act, R.style.Hoja_Esmeralda)
    private val lista = LinearLayout(act)

    init {
        lista.orientation = LinearLayout.VERTICAL
        lista.setPadding(dp(20), dp(10), dp(20), dp(20) + navAbajo)
        val asa = View(act)
        asa.setBackgroundResource(R.drawable.asa)
        lista.addView(asa, LinearLayout.LayoutParams(dp(40), dp(4)).also { it.gravity = Gravity.CENTER_HORIZONTAL; it.bottomMargin = dp(10) })
    }

    fun titulo(texto: String, version: String) {
        val l = LinearLayout(act)
        l.gravity = Gravity.BOTTOM
        val t = texto(texto, 22f, R.color.texto)
        t.typeface = Typeface.DEFAULT_BOLD
        l.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        l.addView(texto(version, 12f, R.color.texto_suave))
        lista.addView(l)
    }

    fun seccion(texto: Int) {
        val t = texto(act.getString(texto).uppercase(), 12f, R.color.texto_suave)
        t.typeface = Typeface.DEFAULT_BOLD
        t.letterSpacing = 0.08f
        t.setPadding(0, dp(14), 0, dp(2))
        lista.addView(t)
    }

    /** Fila que hace algo al tocarla (cierra el menú); a la derecha, [valor] en verde o una flecha. */
    fun fila(texto: Int, sub: String? = null, valor: String? = null, accion: () -> Unit) {
        val l = filaBase(texto, sub)
        if (valor != null) {
            val v = texto(valor, 13f, R.color.acento)
            v.typeface = Typeface.DEFAULT_BOLD
            l.addView(v)
        } else {
            val f = ImageView(act)
            f.setImageResource(R.drawable.ic_seguir)
            f.imageTintList = ColorStateList.valueOf(color(R.color.texto_suave))
            l.addView(f, LinearLayout.LayoutParams(dp(18), dp(18)))
        }
        l.setOnClickListener {
            dialogo.dismiss()
            accion()
        }
        lista.addView(l)
    }

    /** Ajuste de sí o no: tocar la fila o el interruptor lo cambia al momento (el menú sigue abierto). */
    fun interruptor(texto: Int, sub: String? = null, valor: Boolean, cambia: (Boolean) -> Unit) {
        val l = filaBase(texto, sub)
        val s = Switch(act)
        s.isChecked = valor
        s.contentDescription = act.getString(texto)
        s.setOnCheckedChangeListener { _, si -> cambia(si) }
        l.addView(s)
        l.setOnClickListener { s.toggle() }
        lista.addView(l)
    }

    /** Los dos botones de abajo: uno normal y otro de salir (borde rojizo). */
    fun botones(normal: Int, alNormal: () -> Unit, salir: Int, alSalir: () -> Unit) {
        val l = LinearLayout(act)
        l.setPadding(0, dp(16), 0, 0)
        fun boton(texto: Int, fondo: Int, colorTexto: Int, accion: () -> Unit): Button {
            val b = Button(act)
            b.text = act.getString(texto)
            b.isAllCaps = false
            b.stateListAnimator = null
            b.setBackgroundResource(fondo)
            b.setTextColor(color(colorTexto))
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            b.typeface = Typeface.DEFAULT_BOLD
            b.setOnClickListener {
                dialogo.dismiss()
                accion()
            }
            return b
        }
        l.addView(boton(normal, R.drawable.boton_suave, R.color.texto, alNormal),
            LinearLayout.LayoutParams(0, dp(48), 1f).also { it.rightMargin = dp(6) })
        l.addView(boton(salir, R.drawable.boton_peligro, R.color.peligro, alSalir),
            LinearLayout.LayoutParams(0, dp(48), 1f).also { it.leftMargin = dp(6) })
        lista.addView(l)
    }

    fun muestra() {
        if (act.isFinishing || act.isDestroyed) return
        val desliza = ScrollView(act)
        desliza.setBackgroundResource(R.drawable.hoja_fondo)
        desliza.addView(lista)
        dialogo.setContentView(desliza)
        dialogo.setCanceledOnTouchOutside(true)
        dialogo.window?.let { w ->
            w.setGravity(Gravity.BOTTOM)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            w.decorView.setPadding(0, 0, 0, 0)
        }
        dialogo.show()
    }

    private fun filaBase(texto: Int, sub: String?): LinearLayout {
        val l = LinearLayout(act)
        l.gravity = Gravity.CENTER_VERTICAL
        l.minimumHeight = dp(48)
        val fondoToque = TypedValue().also {
            act.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        }.resourceId
        if (fondoToque != 0) l.setBackgroundResource(fondoToque)
        val textos = LinearLayout(act)
        textos.orientation = LinearLayout.VERTICAL
        textos.addView(texto(act.getString(texto), 15f, R.color.texto))
        if (sub != null) textos.addView(texto(sub, 12f, R.color.texto_suave))
        l.addView(textos, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return l
    }

    private fun texto(s: String, sp: Float, c: Int): TextView {
        val t = TextView(act)
        t.text = s
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        t.setTextColor(color(c))
        return t
    }

    private fun color(id: Int) = ContextCompat.getColor(act, id)

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).toInt()
}
