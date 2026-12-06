package cc.crove.esmeralda

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Panel de admin (`https://poke.crove.cc/admin/`) en su propia pantalla, con la misma cookie de
 * Access que el juego (el CookieManager es compartido). Quién es admin lo decide el servidor.
 */
class AdminActivity : ComponentActivity() {

    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val w = WebView(this)
        webView = w
        w.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        w.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            javaScriptEnabled = true
            domStorageEnabled = true
            textZoom = 100
        }
        w.webChromeClient = WebChromeClient() // confirm() de las acciones del panel
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val url = request.url.toString()
                if (Config.esUrlAdmin(url)) return false
                if (Config.esLoginDeAccess(url)) {
                    Toast.makeText(this@AdminActivity, R.string.admin_sesion_caducada, Toast.LENGTH_LONG).show()
                    finish()
                    return true
                }
                if (Config.esPortadaJuego(url)) {
                    finish() // enlace «volver al juego» del panel
                    return true
                }
                if (Config.esUrlDelJuego(url)) return false // /letsgo/, /api/… del panel: aquí mismo
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url).addCategory(Intent.CATEGORY_BROWSABLE))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this@AdminActivity, R.string.sin_app_para_enlace, Toast.LENGTH_SHORT).show()
                }
                return true
            }

            // El proceso de la web ha muerto: se cierra el panel en vez de tumbar la app.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === webView) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                    webView = null
                    finish()
                }
                return true
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(w) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(w)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val v = webView
                    if (v != null && v.canGoBack()) v.goBack() else finish()
                }
            },
        )
        if (savedInstanceState == null || w.restoreState(savedInstanceState) == null) {
            w.loadUrl(Config.URL_ADMIN)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView?.saveState(outState)
    }

    override fun onDestroy() {
        webView?.let { w ->
            (w.parent as? ViewGroup)?.removeView(w)
            w.destroy()
        }
        webView = null
        super.onDestroy()
    }
}
