package cc.crove.esmeralda

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * La app: una sola pantalla con el juego en un WebView a pantalla completa.
 * (El login por Chrome llega en la Tarea 4; el puente y el servicio, en la 5.)
 */
class MainActivity : ComponentActivity() {

    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val caja = FrameLayout(this)
        caja.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        val vista = creaWebView()
        caja.addView(
            vista,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        webView = vista
        setContentView(caja)

        pantallaCompleta()
        respetaTecladoYMuesca(caja)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val w = webView
                    if (w != null && w.canGoBack()) {
                        w.goBack()
                    } else {
                        // Como el botón de inicio: la app sigue viva y el juego, donde estaba.
                        moveTaskToBack(true)
                    }
                }
            },
        )

        if (savedInstanceState == null || vista.restoreState(savedInstanceState) == null) {
            vista.loadUrl(Config.URL_JUEGO)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun creaWebView(): WebView {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        val w = WebView(this)
        w.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true // localStorage / sessionStorage (IndexedDB va con JS)
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false // el audio del juego arranca solo, como en Chrome
            useWideViewPort = true // respeta la etiqueta viewport de la web, como Chrome
            loadWithOverviewMode = true
            textZoom = 100 // que el tamaño de letra del sistema no descoloque la interfaz
        }
        w.webChromeClient = WebChromeClient() // sin esto no salen alert/confirm (avisos de conflicto)
        w.webViewClient = ClienteJuego()
        return w
    }

    /** Dentro del WebView solo el dominio del juego; el resto se abre en Chrome (u otra app). */
    private inner class ClienteJuego : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            if (Config.esUrlDelJuego(request.url.toString())) return false
            abreFuera(request.url)
            return true
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // El proceso de la web ha muerto (memoria o fallo): en vez de cerrar la app, se rehace.
            if (view === webView) {
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
                webView = null
                recreate()
            }
            return true
        }
    }

    private fun abreFuera(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.sin_app_para_enlace, Toast.LENGTH_SHORT).show()
        }
    }

    /** Juego a pantalla completa: barras del sistema ocultas (salen deslizando desde el borde). */
    private fun pantallaCompleta() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val control = WindowInsetsControllerCompat(window, window.decorView)
        control.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        control.hide(WindowInsetsCompat.Type.systemBars())
    }

    /**
     * Con pantalla completa Android ya no encoge la ventana al sacar el teclado (chat):
     * se deja hueco a mano para el teclado y para la muesca de la cámara.
     */
    private fun respetaTecladoYMuesca(caja: FrameLayout) {
        ViewCompat.setOnApplyWindowInsetsListener(caja) { v, insets ->
            val hueco = insets.getInsets(
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(hueco.left, hueco.top, hueco.right, hueco.bottom)
            insets
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) pantallaCompleta() // tras un diálogo o volver de otra app
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    override fun onPause() {
        webView?.onPause()
        super.onPause()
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
