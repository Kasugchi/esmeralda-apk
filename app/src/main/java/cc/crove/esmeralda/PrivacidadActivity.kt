package cc.crove.esmeralda

import android.os.Bundle
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Explicación de qué datos de salud se leen y para qué. Health Connect exige que exista y la
 * abre desde su pantalla de permisos (también «Ver uso de permisos» en Android 14+).
 */
class PrivacidadActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 24f, resources.displayMetrics).toInt()
        val columna = LinearLayout(this)
        columna.orientation = LinearLayout.VERTICAL
        columna.setPadding(pad, pad, pad, pad)

        val titulo = TextView(this)
        titulo.text = getString(R.string.privacidad_titulo)
        titulo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        titulo.setTextColor(ContextCompat.getColor(this, R.color.texto))
        titulo.setPadding(0, 0, 0, pad / 2)
        columna.addView(titulo)

        val texto = TextView(this)
        texto.text = getString(R.string.privacidad_texto)
        texto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        texto.setTextColor(ContextCompat.getColor(this, R.color.texto))
        columna.addView(texto)

        val desliza = ScrollView(this)
        desliza.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        desliza.addView(columna)
        ViewCompat.setOnApplyWindowInsetsListener(desliza) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(desliza)
    }
}
