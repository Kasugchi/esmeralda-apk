package cc.crove.esmeralda

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.widget.ProgressBar
import android.provider.Settings
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONTokener

/**
 * La app: el juego en un WebView a pantalla completa, con la sesión de Access que trae Chrome.
 *
 * Login: Custom Tab a /apk/login?state=… → el Worker vuelve por esmeralda://login#jwt=…&state=…
 * → se comprueba (Sesion), se guarda cifrado (AlmacenSesion) y se pone como cookie CF_Authorization.
 * Como mucho un intento automático de renovar por arranque; después, botón «Iniciar sesión».
 */
class MainActivity : ComponentActivity(), PuenteJs.Anfitrion {

    private lateinit var almacen: AlmacenSesion
    private lateinit var ajustes: Ajustes
    private lateinit var barra: LinearLayout
    private lateinit var botonAdmin: TextView
    private lateinit var caja: FrameLayout
    private var webView: WebView? = null
    private lateinit var pantallaLogin: LinearLayout
    private lateinit var textoLogin: TextView
    private lateinit var botonJugar: Button

    private val principal = Handler(Looper.getMainLooper())

    /** Últimos mensajes de consola de la web y estado del aislamiento (para «Diagnóstico»). */
    private val consola = RegistroConsola()
    private var estadoAislamiento = "sin comprobar"

    /** Sección de la web que hay que abrir cuando el juego esté cargado (aviso tocado). */
    private var seccionPendiente: String? = null

    /** Ya se ha intentado renovar solo por Chrome en este arranque (evita el bucle). */
    private var intentoAutoHecho = false

    /** Hay un login abierto en Chrome; [salioAlLogin]: la app llegó a quedar tapada por él. */
    private var esperandoLogin = false
    private var salioAlLogin = false

    /** El juego (una página de poke.crove.cc) está cargado y visible en el WebView. */
    private var paginaVisible = false
    private var estadoWeb: Bundle? = null

    /** El juego se ha mostrado (no la pantalla de login) en esta Activity. */
    private var juegoMostrado = false

    private var esperandoCierre = false
    private var cerradoDeVerdad = false
    private val alCerrar: () -> Unit = { cierraConGuardado() }
    private val cierreAgotado = Runnable {
        if (esperandoCierre) {
            esperandoCierre = false
            ServicioJuego.avisaSubidaDudosa(applicationContext)
            terminaDeVerdad()
        }
    }

    private val pidePermisoAvisos =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* nada: es opcional */ }

    private val pidePermisosSalud =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { concedidos ->
            if (concedidos.containsAll(SincroPasos.PERMISOS)) {
                SincroPasos.marcaConectados(this)
                SincroPasos.programa(this)
                SincroPasos.ahora(this)
                Toast.makeText(this, R.string.pasos_conectados, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, R.string.pasos_sin_permiso, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        almacen = AlmacenSesion(this)
        ajustes = Ajustes(this)

        caja = FrameLayout(this)
        caja.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        val vista = creaWebView()
        webView = vista
        // Juego arriba y barra de menú nativa abajo; la pantalla de login, por encima de todo.
        val columna = LinearLayout(this)
        columna.orientation = LinearLayout.VERTICAL
        columna.addView(vista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        barra = creaBarra()
        columna.addView(barra, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
        ajustaBarra()
        caja.addView(columna, llenar())
        pantallaLogin = creaPantallaLogin()
        caja.addView(pantallaLogin, llenar())
        setContentView(caja)

        pantallaCompleta()
        respetaTecladoYMuesca(caja)
        ServicioJuego.alCerrar = alCerrar
        Avisos.creaCanales(this)
        apuntaSeccion(intent)
        apuntaAccionAdmin(intent)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = atras()
            },
        )

        if (savedInstanceState != null) {
            intentoAutoHecho = savedInstanceState.getBoolean(K_INTENTO_AUTO)
            esperandoLogin = savedInstanceState.getBoolean(K_ESPERANDO_LOGIN)
            salioAlLogin = savedInstanceState.getBoolean(K_SALIO_AL_LOGIN)
            estadoWeb = savedInstanceState.getBundle(K_WEB)
        }

        // Enlace de login al arrancar: solo si hay un login en curso (state guardado; es de un
        // solo uso, así que un enlace ya usado o uno suelto de otra app se ignora en silencio).
        val enlace = intent?.data
        if (esEnlaceLogin(enlace) && almacen.state() != null) {
            procesaEnlaceLogin(enlace!!)
        } else if (!esperandoLogin) {
            arranca()
        } else {
            muestraLogin(getString(R.string.login_abriendo), puedeJugar = false)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        apuntaSeccion(intent)
        abreSeccionPendiente()
        apuntaAccionAdmin(intent)
        val enlace = intent.data
        // Sin login en curso, un esmeralda://login suelto no toca nada.
        if (esEnlaceLogin(enlace) && almacen.state() != null) procesaEnlaceLogin(enlace!!)
    }

    // ───────────────────────── Sesión ─────────────────────────

    private fun ahora(): Long = System.currentTimeMillis() / 1000

    /** Decide al abrir: jugar, renovar una vez por Chrome o pantalla de login. */
    private fun arranca() {
        val d = almacen.lee()
        val t = ahora()
        when {
            d != null && Sesion.valida(d, t) && !Sesion.caducaPronto(d, t) -> cargaJuego(d)
            d != null && !intentoAutoHecho -> {
                intentoAutoHecho = true
                abreLogin()
            }
            d != null && Sesion.valida(d, t) ->
                muestraLogin(getString(R.string.login_caduca_pronto), puedeJugar = true)
            d != null -> muestraLogin(getString(R.string.login_caducada), puedeJugar = false)
            else -> muestraLogin(getString(R.string.login_bienvenida), puedeJugar = false)
        }
    }

    /** Abre /apk/login en una Custom Tab con un `state` nuevo (el único que se aceptará de vuelta). */
    private fun abreLogin() {
        val state = Sesion.nuevoState()
        almacen.guardaState(state)
        esperandoLogin = true
        salioAlLogin = false
        muestraLogin(getString(R.string.login_abriendo), puedeJugar = false)
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(this, Uri.parse(Sesion.urlLogin(state)))
        } catch (e: ActivityNotFoundException) {
            esperandoLogin = false
            almacen.borraState()
            muestraLogin(getString(R.string.login_sin_navegador), puedeJugar = sesionValida())
        }
    }

    private fun esEnlaceLogin(uri: Uri?): Boolean =
        uri != null && uri.scheme == "esmeralda" && uri.host == "login"

    private fun procesaEnlaceLogin(uri: Uri) {
        val esperado = almacen.state()
        almacen.borraState() // un solo uso, valga o no
        esperandoLogin = false
        salioAlLogin = false
        // Que una recreación de la Activity no vuelva a procesar el mismo enlace.
        setIntent(Intent(intent).setData(null))

        val d = Sesion.parseDeepLink(uri.toString(), esperado)
        if (d == null) {
            muestraLogin(getString(R.string.login_enlace_malo), puedeJugar = sesionValida())
            return
        }
        if (!Sesion.valida(d, ahora())) {
            muestraLogin(getString(R.string.login_llega_caducada), puedeJugar = false)
            return
        }
        almacen.guarda(d)
        Avisos.registraToken(this, forzar = true) // sesión nueva: el servidor asocia el token a esta cuenta
        // Sesión nueva y larga: si dentro de semanas vuelve a caducar, habrá otro intento
        // automático. Si Access la diera ya casi caducada, no se rearma (sin bucles).
        if (d.exp - ahora() > UMBRAL_RENOVAR_VOLVER_S) intentoAutoHecho = false
        cargaJuego(d)
    }

    private fun sesionValida(): Boolean = almacen.lee()?.let { Sesion.valida(it, ahora()) } == true

    /** El juego ha acabado en la pantalla de login de Access: la sesión ya no vale. */
    private fun sesionCaducada() {
        if (esperandoLogin) return
        almacen.borra()
        borraCookie()
        if (!intentoAutoHecho) {
            intentoAutoHecho = true
            abreLogin()
        } else {
            muestraLogin(getString(R.string.login_caducada), puedeJugar = false)
        }
    }

    private fun borraCookie() {
        val cm = CookieManager.getInstance()
        cm.setCookie(Config.URL_JUEGO, "$COOKIE=; Path=/; Max-Age=0; Secure")
        cm.setCookie(Config.URL_JUEGO, "$COOKIE=; Domain=${Config.DOMINIO}; Path=/; Max-Age=0; Secure")
        cm.flush()
    }

    /** Pone la cookie de Access y, cuando está puesta, carga el juego (si no estaba ya). */
    private fun cargaJuego(d: Datos) {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        // Una cookie vieja sin Domain (la que pone Access) podría tapar a la nueva.
        cm.setCookie(Config.URL_JUEGO, "$COOKIE=; Path=/; Max-Age=0; Secure")
        cm.setCookie(
            Config.URL_JUEGO,
            "$COOKIE=${d.jwt}; Domain=${Config.DOMINIO}; Path=/; Secure",
        ) {
            cm.flush()
            muestraJuego()
        }
    }

    private fun muestraJuego() {
        val w = webView ?: return
        pantallaLogin.visibility = View.GONE
        juegoMostrado = true
        if (!paginaVisible) {
            val guardado = estadoWeb
            estadoWeb = null
            if (guardado == null || w.restoreState(guardado) == null) w.loadUrl(Config.URL_JUEGO)
        }
        arrancaServicio()
        pidePermisoAvisosUnaVez()
        Avisos.registraToken(this, forzar = false)
        compruebaAdmin()
        if (SincroPasos.conectados(this)) {
            SincroPasos.programa(this)
            SincroPasos.ahora(this) // con la app delante Health Connect siempre deja leer
        }
    }

    // ───────────────────────── Barra de menú inferior ─────────────────────────

    private val botonesBarra = mutableListOf<Pair<TextView, Pair<String, String>>>()

    private fun creaBarra(): LinearLayout {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.HORIZONTAL
        b.setBackgroundColor(ContextCompat.getColor(this, R.color.barra))
        val fondoToque = TypedValue().also {
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }.resourceId
        fun boton(emoji: String, etiqueta: Int, accion: () -> Unit): TextView {
            val t = TextView(this)
            val nombre = getString(etiqueta)
            t.gravity = Gravity.CENTER
            t.setTextColor(ContextCompat.getColor(this, R.color.texto))
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            t.contentDescription = nombre
            if (fondoToque != 0) t.setBackgroundResource(fondoToque)
            t.setOnClickListener { accion() }
            botonesBarra.add(t to (emoji to nombre))
            b.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            return t
        }
        boton("💬", R.string.barra_chat) { abreSeccion("chat") }
        boton("🗺️", R.string.barra_mapa) { abreSeccion("mapa") }
        boton("🎒", R.string.barra_equipo) { abreSeccion("equipo") }
        boton("☰", R.string.barra_opciones) { menuOpciones() }
        botonAdmin = boton("🛡️", R.string.barra_admin) { abreAdmin() }
        botonAdmin.visibility = if (ajustes.esAdmin) View.VISIBLE else View.GONE
        return b
    }

    /** En horizontal la barra es más baja y solo con iconos (la altura es oro para el juego). */
    private fun ajustaBarra() {
        val horizontal = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        for ((t, datos) in botonesBarra) {
            t.text = if (horizontal) datos.first else "${datos.first}\n${datos.second}"
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (horizontal) 18f else 12f)
        }
        barra.layoutParams?.let { lp ->
            lp.height = dp(if (horizontal) 40 else 56)
            barra.layoutParams = lp
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        ajustaBarra()
    }

    /** Opciones: las del juego (web) y las de la app. */
    private fun menuOpciones() {
        val opciones = mutableListOf<Pair<String, () -> Unit>>()
        fun op(texto: String, accion: () -> Unit) {
            opciones.add(texto to accion)
        }
        op(getString(R.string.op_juego)) { abreSeccion("opciones") }
        op(getString(if (ajustes.pantalla == "doble") R.string.op_pantalla_doble else R.string.op_pantalla_simple)) {
            val nueva = ReglasWeb.otraPantalla(ajustes.pantalla)
            ajustes.pantalla = nueva
            val js = ReglasWeb.jsPantalla(nueva)
            if (js != null) webView?.evaluateJavascript(js, null)
        }
        op(getString(if (ajustes.vibracion) R.string.op_vibracion_si else R.string.op_vibracion_no)) {
            ajustes.vibracion = !ajustes.vibracion
            webView?.evaluateJavascript(ReglasWeb.jsVibracion(ajustes.vibracion), null)
        }
        op(getString(R.string.op_ver_pasos)) { abreSeccion("pasos") }
        op(getString(R.string.menu_pasos)) { conectaPasos() }
        if (ajustes.esAdmin) {
            op(getString(if (ajustes.accionesAdmin) R.string.op_acciones_si else R.string.op_acciones_no)) {
                ajustes.accionesAdmin = !ajustes.accionesAdmin
                if (ajustes.accionesAdmin) AccionesAdmin.muestra(this) else AccionesAdmin.quita(this)
            }
        }
        op(getString(R.string.menu_actualizar)) { buscaActualizacion() }
        op(getString(R.string.menu_diagnostico)) { muestraDiagnostico() }
        op(getString(R.string.menu_cerrar)) { cierraConGuardado() }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(getString(R.string.menu_titulo, BuildConfig.VERSION_NAME))
            .setItems(opciones.map { it.first }.toTypedArray()) { _, i -> opciones[i].second() }
            .setNegativeButton(R.string.menu_seguir, null)
            .show()
    }

    // ───────────────────────── Admin ─────────────────────────

    override fun abreAdmin() {
        if (isFinishing || isDestroyed) return
        startActivity(Intent(this, AdminActivity::class.java))
    }

    override fun pantalla(): String = ajustes.pantalla

    override fun ponPantalla(modo: String) {
        if (modo in ReglasWeb.PANTALLAS) ajustes.pantalla = modo
    }

    /** Pregunta a `/api/me` si es admin: enseña u oculta el botón y la notificación de acciones. */
    private fun compruebaAdmin() {
        val d = almacen.lee() ?: return
        lifecycleScope.launch {
            val (res, cuerpo) = withContext(Dispatchers.IO) { ApiJuego().obtiene("api/me", d.jwt) }
            if (res != ApiJuego.Resultado.OK) return@launch
            val admin = ReglasWeb.esAdmin(cuerpo)
            ajustes.esAdmin = admin
            botonAdmin.visibility = if (admin) View.VISIBLE else View.GONE
            if (admin && ajustes.accionesAdmin) AccionesAdmin.muestra(this@MainActivity) else AccionesAdmin.quita(this@MainActivity)
        }
    }

    private fun apuntaAccionAdmin(i: Intent?) {
        if (i?.action != AccionesAdmin.ACCION_FORZAR_INCURSION) return
        i.action = null
        principal.post { preguntaForzarIncursion() }
    }

    /** «Forzar incursión»: elegir estrellas y confirmar; solo admins (el servidor lo vuelve a comprobar). */
    private fun preguntaForzarIncursion() {
        if (isFinishing || isDestroyed) return
        if (!ajustes.esAdmin) {
            Toast.makeText(this, R.string.admin_solo, Toast.LENGTH_SHORT).show()
            return
        }
        val estrellas = ReglasWeb.ESTRELLAS_INCURSION.toList()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.acciones_forzar_incursion)
            .setItems(estrellas.map { "★$it" }.toTypedArray()) { _, i ->
                val n = estrellas[i]
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(R.string.acciones_forzar_incursion)
                    .setMessage(getString(R.string.forzar_confirma, n))
                    .setPositiveButton(R.string.forzar_si) { _, _ -> forzarIncursion(n) }
                    .setNegativeButton(R.string.forzar_no, null)
                    .show()
            }
            .setNegativeButton(R.string.forzar_no, null)
            .show()
    }

    private fun forzarIncursion(estrellas: Int) {
        val d = almacen.lee() ?: return
        val json = ReglasWeb.jsonForzarIncursion(estrellas) ?: return
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { ApiJuego().envia("POST", "api/admin/incursion", d.jwt, json) }
            val msg = when (res) {
                ApiJuego.Resultado.OK -> R.string.forzar_hecho
                ApiJuego.Resultado.SESION -> R.string.admin_sesion_caducada
                else -> R.string.forzar_error
            }
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
        }
    }

    // ───────────────────────── Secciones de la web (esmAbre) ─────────────────────────

    private fun apuntaSeccion(i: Intent?) {
        val s = i?.getStringExtra(Avisos.EXTRA_ABRIR) ?: return
        if (s in ReglasAvisos.SECCIONES) seccionPendiente = s
        i.removeExtra(Avisos.EXTRA_ABRIR)
    }

    /** Abre la sección pendiente en la web en cuanto el juego está cargado. */
    private fun abreSeccionPendiente() {
        val s = seccionPendiente ?: return
        if (!paginaVisible) return
        seccionPendiente = null
        abreSeccion(s)
    }

    /** `window.esmAbre(seccion)` (espera a que la web lo tenga listo). */
    fun abreSeccion(seccion: String) {
        val js = ReglasAvisos.jsAbre(seccion) ?: return
        webView?.evaluateJavascript(js, null)
    }

    // ───────────────────────── Pasos (Health Connect) ─────────────────────────

    /** «Conectar pasos»: comprueba Health Connect y pide los permisos (solo cuando lo pide el usuario). */
    private fun conectaPasos() {
        when (HealthConnectClient.getSdkStatus(this)) {
            HealthConnectClient.SDK_AVAILABLE -> lifecycleScope.launch {
                val concedidos = try {
                    HealthConnectClient.getOrCreate(this@MainActivity).permissionController.getGrantedPermissions()
                } catch (e: Exception) {
                    emptySet()
                }
                if (concedidos.containsAll(SincroPasos.PERMISOS)) {
                    SincroPasos.marcaConectados(this@MainActivity)
                    SincroPasos.programa(this@MainActivity)
                    SincroPasos.ahora(this@MainActivity)
                    Toast.makeText(this@MainActivity, R.string.pasos_ya_conectados, Toast.LENGTH_SHORT).show()
                } else {
                    pidePermisosSalud.launch(SincroPasos.PERMISOS + SincroPasos.PERMISO_SEGUNDO_PLANO)
                }
            }
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> ofreceHealthConnect()
            else ->
                if (Build.VERSION.SDK_INT < 34) {
                    ofreceHealthConnect()
                } else {
                    AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(R.string.pasos_sin_hc_titulo)
                        .setMessage(R.string.pasos_sin_hc_imposible)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
        }
    }

    private fun ofreceHealthConnect() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.pasos_sin_hc_titulo)
            .setMessage(R.string.pasos_sin_hc)
            .setPositiveButton(R.string.pasos_abrir_play) { _, _ ->
                val app = "com.google.android.apps.healthdata"
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$app&url=healthconnect%3A%2F%2Fonboarding"))
                            .setPackage("com.android.vending"),
                    )
                } catch (e: ActivityNotFoundException) {
                    abreFuera(Uri.parse("https://play.google.com/store/apps/details?id=$app"))
                }
            }
            .setNegativeButton(R.string.pasos_ahora_no, null)
            .show()
    }

    private fun juegoEnPantalla(): Boolean =
        juegoMostrado && webView != null && pantallaLogin.visibility != View.VISIBLE

    /**
     * Al volver a la app con el proceso vivo (el servicio puede tenerlo días): si la sesión ya no
     * vale o caduca en menos de 1 h, se renueva por Chrome con la misma regla que al abrir
     * (un intento automático; luego la pantalla con botón). El juego no se recarga.
     */
    private fun revisaSesionAlVolver() {
        if (!juegoEnPantalla() || esperandoLogin || esperandoCierre) return
        val d = almacen.lee()
        val t = ahora()
        val vale = d != null && Sesion.valida(d, t)
        if (vale && d!!.exp - t >= UMBRAL_RENOVAR_VOLVER_S) return
        if (!intentoAutoHecho) {
            intentoAutoHecho = true
            abreLogin()
        } else if (!vale) {
            muestraLogin(getString(R.string.login_caducada), puedeJugar = false)
        }
    }

    /** Android solo deja arrancarlo con la app delante: si aún no lo está, se reintenta en onResume. */
    private fun arrancaServicio() {
        try {
            ServicioJuego.arranca(this)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: se intentará al volver a primer plano.
        }
    }

    private fun pidePermisoAvisosUnaVez() {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val prefs = getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
        if (prefs.getBoolean(K_PERMISO_PEDIDO, false)) return
        prefs.edit().putBoolean(K_PERMISO_PEDIDO, true).apply()
        pidePermisoAvisos.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // ───────────────────────── Pantallas ─────────────────────────

    private fun llenar() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun creaPantallaLogin(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.gravity = Gravity.CENTER
        l.setPadding(dp(32), dp(32), dp(32), dp(32))
        l.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        l.isClickable = true // que los toques no lleguen al WebView de detrás

        val icono = ImageView(this)
        icono.setImageResource(R.mipmap.ic_launcher)
        l.addView(icono, LinearLayout.LayoutParams(dp(96), dp(96)))

        val titulo = TextView(this)
        titulo.text = getString(R.string.app_name)
        titulo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
        titulo.setTextColor(ContextCompat.getColor(this, R.color.texto))
        titulo.gravity = Gravity.CENTER
        titulo.setPadding(0, dp(12), 0, dp(12))
        l.addView(titulo)

        textoLogin = TextView(this)
        textoLogin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        textoLogin.setTextColor(ContextCompat.getColor(this, R.color.texto))
        textoLogin.gravity = Gravity.CENTER
        textoLogin.setPadding(0, 0, 0, dp(24))
        l.addView(textoLogin)

        val iniciar = Button(this)
        iniciar.text = getString(R.string.login_boton)
        iniciar.setOnClickListener { abreLogin() }
        l.addView(iniciar)

        botonJugar = Button(this)
        botonJugar.text = getString(R.string.login_jugar_ya)
        botonJugar.setOnClickListener {
            val d = almacen.lee()
            if (d != null && Sesion.valida(d, ahora())) cargaJuego(d) else arranca()
        }
        l.addView(botonJugar)

        val version = TextView(this)
        version.text = getString(R.string.version_y_actualizar, BuildConfig.VERSION_NAME)
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        version.setTextColor(ContextCompat.getColor(this, R.color.texto_suave))
        version.gravity = Gravity.CENTER
        version.setPadding(0, dp(32), 0, 0)
        version.setOnClickListener { buscaActualizacion() }
        l.addView(version)

        l.visibility = View.GONE
        return l
    }

    private fun muestraLogin(mensaje: String, puedeJugar: Boolean) {
        textoLogin.text = mensaje
        botonJugar.visibility = if (puedeJugar) View.VISIBLE else View.GONE
        pantallaLogin.visibility = View.VISIBLE
    }

    /** Atrás: historial de la web; si no hay, menú con versión, actualización y cerrar. */
    private fun atras() {
        val w = webView
        if (pantallaLogin.visibility == View.VISIBLE) {
            moveTaskToBack(true)
        } else if (w != null && paginaVisible) {
            // Primero la web cierra lo que tenga abierto (sección, chat, menú); si no cerró nada, lo de siempre.
            w.evaluateJavascript(ReglasWeb.JS_ATRAS) { r ->
                if (r != "true") {
                    val v = webView
                    if (v != null && v.canGoBack()) v.goBack() else menu()
                }
            }
        } else if (w != null && w.canGoBack()) {
            w.goBack()
        } else {
            menu()
        }
    }

    private fun menu() {
        val opciones = arrayOf(
            getString(R.string.menu_minimizar),
            getString(R.string.menu_actualizar),
            getString(R.string.menu_pasos),
            getString(R.string.menu_diagnostico),
            getString(R.string.menu_cerrar),
        )
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(getString(R.string.menu_titulo, BuildConfig.VERSION_NAME))
            .setItems(opciones) { _, i ->
                when (i) {
                    0 -> moveTaskToBack(true)
                    1 -> buscaActualizacion()
                    2 -> conectaPasos()
                    3 -> muestraDiagnostico()
                    4 -> cierraConGuardado()
                }
            }
            .setNegativeButton(R.string.menu_seguir, null)
            .show()
    }

    // ───────────────────────── Diagnóstico ─────────────────────────

    /** Datos para saber por qué no arranca el juego: WebView, aislamiento, hilos y consola. */
    private fun muestraDiagnostico() {
        val w = webView
        if (w == null) {
            enseñaDiagnostico(textoDiagnostico("(sin WebView)"))
            return
        }
        w.evaluateJavascript(JS_DIAGNOSTICO) { crudo ->
            // evaluateJavascript devuelve el valor como JSON: aquí, una cadena JSON entre comillas.
            val valor = try {
                JSONTokener(crudo).nextValue()?.toString() ?: crudo
            } catch (e: Exception) {
                crudo
            }
            enseñaDiagnostico(textoDiagnostico(valor))
        }
    }

    private fun textoDiagnostico(resultadoJs: String?): String {
        val paquete = WebView.getCurrentWebViewPackage()
        val webViewTxt = if (paquete == null) "desconocido" else "${paquete.packageName} ${paquete.versionName}"
        val consolaTxt = consola.todas().let { if (it.isEmpty()) "(vacía)" else it.joinToString("\n") }
        return buildString {
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("WebView: $webViewTxt")
            appendLine("Aislamiento: $estadoAislamiento")
            appendLine("Avisos: ${Avisos.estado(this@MainActivity)}")
            appendLine("Pasos: ${if (SincroPasos.conectados(this@MainActivity)) "conectados" else "sin conectar"} · última: ${SincroPasos.ultima(this@MainActivity)}")
            appendLine("User agent: ${webView?.settings?.userAgentString}")
            appendLine("URL: ${webView?.url}")
            appendLine("JS: $resultadoJs")
            appendLine()
            appendLine("Consola (últimos ${consola.todas().size}):")
            append(consolaTxt)
        }
    }

    private fun enseñaDiagnostico(texto: String) {
        if (isFinishing || isDestroyed) return
        val t = TextView(this)
        t.text = texto
        t.setTextIsSelectable(true)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        t.setPadding(dp(20), dp(12), dp(20), dp(12))
        val desliza = ScrollView(this)
        desliza.addView(t)
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.menu_diagnostico)
            .setView(desliza)
            .setPositiveButton(R.string.diagnostico_copiar) { _, _ ->
                val portapapeles = getSystemService(ClipboardManager::class.java)
                portapapeles?.setPrimaryClip(ClipData.newPlainText("Diagnóstico de Esmeralda", texto))
                Toast.makeText(this, R.string.diagnostico_copiado, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.diagnostico_cerrar, null)
            .show()
    }

    // ───────────────────────── WebView ─────────────────────────

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun creaWebView(): WebView {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        val w = WebView(this)
        w.setBackgroundColor(ContextCompat.getColor(this, R.color.fondo))
        w.settings.apply {
            allowFileAccess = false // nada de file:// ni content:// en el WebView
            allowContentAccess = false
            javaScriptEnabled = true
            domStorageEnabled = true // localStorage / sessionStorage (IndexedDB va con JS)
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false // el audio del juego arranca solo, como en Chrome
            useWideViewPort = true // respeta la etiqueta viewport de la web, como Chrome
            loadWithOverviewMode = true
            textZoom = 100 // que el tamaño de letra del sistema no descoloque la interfaz
        }
        w.addJavascriptInterface(PuenteJs(this), PuenteJs.NOMBRE)
        // Sin WebChromeClient no salen alert/confirm (avisos de conflicto); además guarda la consola.
        w.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                consola.apunta(m.messageLevel().name, m.message(), m.sourceId(), m.lineNumber())
                return super.onConsoleMessage(m)
            }
        }
        w.webViewClient = ClienteJuego()
        activaAislamiento(w)
        return w
    }

    /**
     * mGBA usa hilos (WebAssembly con memoria compartida): necesita crossOriginIsolated, y el
     * WebView no lo da con COOP/COEP porque no aísla procesos por sitio. Desde AndroidX WebKit
     * 1.18 se puede permitir para orígenes de confianza (Profile#setCrossOriginIsolatedAllowlist);
     * la página tiene que mandar además la cabecera Document-Isolation-Policy.
     */
    private fun activaAislamiento(w: WebView) {
        estadoAislamiento = try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.CROSS_ORIGIN_ISOLATED_ALLOWLIST)
            ) {
                WebViewCompat.getProfile(w).setCrossOriginIsolatedAllowlist(setOf(ORIGEN_JUEGO))
                "lista permitida puesta (${ORIGEN_JUEGO})"
            } else {
                "este WebView no lo admite (hay que actualizar «Android System WebView»)"
            }
        } catch (e: Exception) {
            "error al activarlo: $e"
        }
    }

    /** Dentro del WebView solo el dominio del juego; el login de Access = sesión caducada. */
    private inner class ClienteJuego : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val url = request.url.toString()
            if (Config.esUrlAdmin(url)) {
                abreAdmin() // el panel va en su propia pantalla: el juego sigue cargado
                return true
            }
            if (Config.esUrlDelJuego(url)) return false
            if (Config.esLoginDeAccess(url)) {
                paginaVisible = false
                sesionCaducada()
                return true
            }
            abreFuera(request.url)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            paginaVisible = false
            if (Config.esLoginDeAccess(url)) {
                view.stopLoading()
                sesionCaducada()
            }
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
            paginaVisible = Config.esUrlDelJuego(url)
            if (paginaVisible) view.evaluateJavascript(ReglasWeb.jsModoApp(ajustes.pantalla, ajustes.vibracion), null)
            abreSeccionPendiente()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // El proceso de la web ha muerto (memoria o fallo): en vez de cerrar la app, se rehace.
            if (view === webView) {
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
                webView = null
                paginaVisible = false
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

    // ───────────────────────── Puente (PuenteJs.Anfitrion) ─────────────────────────

    private val vibrador: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun vibra(ms: Long) {
        if (!ajustes.vibracion) return
        val v = vibrador ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    override fun guardadoListo(resultado: String) {
        // Subidas normales de la web: no hay nada que hacer en la app de momento.
    }

    override fun subidaParaCerrar(resultado: String) {
        if (!esperandoCierre) return
        esperandoCierre = false
        principal.removeCallbacks(cierreAgotado)
        if (resultado == "error") ServicioJuego.avisaSubidaDudosa(applicationContext)
        terminaDeVerdad()
    }

    override fun buscaActualizacion() {
        miraActualizacion(aMano = true)
    }

    // ───────────────────────── Actualizar la app ─────────────────────────

    private var actualizando = false
    private var pendienteDePermiso: Actualizacion.Nueva? = null

    /** Mira la última versión: a mano avisa también si ya tienes la última; sola, solo si hay una nueva. */
    private fun miraActualizacion(aMano: Boolean) {
        if (actualizando) return
        val prefs = getSharedPreferences("actualizacion", Context.MODE_PRIVATE)
        if (!aMano && !Actualizacion.tocaMirar(prefs.getLong("ultima", 0), System.currentTimeMillis())) return
        if (aMano) Toast.makeText(this, R.string.actualizar_buscando, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val n = Actualizador.ultima()
            if (n != null) prefs.edit().putLong("ultima", System.currentTimeMillis()).apply()
            when {
                Actualizacion.esNueva(n, BuildConfig.VERSION_CODE) -> ofreceActualizacion(n!!)
                aMano && n == null -> Toast.makeText(this@MainActivity, R.string.actualizar_sin_red, Toast.LENGTH_LONG).show()
                aMano -> Toast.makeText(this@MainActivity, getString(R.string.actualizar_al_dia, BuildConfig.VERSION_NAME), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun ofreceActualizacion(n: Actualizacion.Nueva) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(R.string.actualizar_titulo)
            .setMessage(getString(R.string.actualizar_mensaje, n.nombre, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.actualizar_si) { _, _ -> actualiza(n) }
            .setNegativeButton(R.string.actualizar_luego, null)
            .show()
    }

    /** Descarga e instala; si Android aún no deja a Esmeralda instalar, primero se pide ese permiso (una vez). */
    private fun actualiza(n: Actualizacion.Nueva) {
        if (!packageManager.canRequestPackageInstalls()) {
            pendienteDePermiso = n
            AlertDialog.Builder(this)
                .setTitle(R.string.actualizar_titulo)
                .setMessage(R.string.actualizar_permiso)
                .setPositiveButton(R.string.actualizar_permiso_ir) { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                    } catch (e: ActivityNotFoundException) {
                        pendienteDePermiso = null
                        Toast.makeText(this, R.string.actualizar_fallo_instalar, Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton(R.string.actualizar_luego) { _, _ -> pendienteDePermiso = null }
                .show()
            return
        }
        actualizando = true
        webView?.evaluateJavascript(PuenteJs.JS_SUBE_YA, null) // que la partida suba mientras se descarga
        val barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = true }
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val m = (20 * resources.displayMetrics.density).toInt()
            setPadding(m, m / 2, m, 0)
            addView(barra)
        }
        val dialogo = AlertDialog.Builder(this)
            .setTitle(getString(R.string.actualizar_descargando, n.nombre))
            .setView(caja)
            .setCancelable(false)
            .show()
        lifecycleScope.launch {
            val apk = Actualizador.descarga(this@MainActivity, n.url) { p ->
                if (p >= 0) { barra.isIndeterminate = false; barra.progress = p }
            }
            dialogo.dismiss()
            actualizando = false
            if (apk == null || !Actualizador.instala(this@MainActivity, apk)) {
                Toast.makeText(this@MainActivity, R.string.actualizar_fallo_descarga, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ───────────────────────── Cerrar ─────────────────────────

    /** «Cerrar» (notificación o menú): sube lo pendiente, espera como mucho 10 s y cierra. */
    private fun cierraConGuardado() {
        if (esperandoCierre) return
        val w = webView
        if (w == null || !paginaVisible) {
            terminaDeVerdad()
            return
        }
        esperandoCierre = true
        Toast.makeText(this, R.string.cerrando_subiendo, Toast.LENGTH_SHORT).show()
        w.evaluateJavascript(PuenteJs.JS_SUBE_PARA_CERRAR, null)
        principal.postDelayed(cierreAgotado, ESPERA_CIERRE_MS)
    }

    private fun terminaDeVerdad() {
        cerradoDeVerdad = true
        principal.removeCallbacks(cierreAgotado)
        ServicioJuego.guardandoAlCerrar = false
        if (isDestroyed) {
            // Cierre en segundo plano tras quitar la app de recientes. Si entretanto se ha vuelto
            // a abrir (otra Activity puso alCerrar), el servicio es ya suyo: no se para.
            destruyeWebView()
            if (ServicioJuego.alCerrar == null) ServicioJuego.para(applicationContext)
        } else {
            ServicioJuego.para(applicationContext)
            finishAndRemoveTask()
        }
    }

    private fun destruyeWebView() {
        webView?.let { w ->
            (w.parent as? ViewGroup)?.removeView(w)
            w.destroy()
        }
        webView = null
    }

    // ───────────────────────── Ciclo de vida ─────────────────────────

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
    private fun respetaTecladoYMuesca(vista: FrameLayout) {
        ViewCompat.setOnApplyWindowInsetsListener(vista) { v, insets ->
            val hueco = insets.getInsets(
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(hueco.left, hueco.top, hueco.right, hueco.bottom)
            // Con el teclado fuera (chat), la barra se esconde para dejar sitio.
            if (::barra.isInitialized) {
                barra.visibility = if (insets.isVisible(WindowInsetsCompat.Type.ime())) View.GONE else View.VISIBLE
            }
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
        // Volviendo de dar el permiso de instalar: se sigue con la actualización; si no, se mira sola cada 6 h
        val pendiente = pendienteDePermiso
        if (pendiente != null) {
            pendienteDePermiso = null
            if (packageManager.canRequestPackageInstalls()) actualiza(pendiente)
        } else {
            miraActualizacion(aMano = false)
        }
        if (juegoEnPantalla() && !esperandoCierre) arrancaServicio()
        if (esperandoLogin && salioAlLogin) {
            // Se ha vuelto de Chrome sin el enlace de login (atrás, cerrar la pestaña…).
            esperandoLogin = false
            salioAlLogin = false
            muestraLogin(getString(R.string.login_no_completado), puedeJugar = sesionValida())
        } else {
            revisaSesionAlVolver()
        }
    }

    override fun onPause() {
        webView?.onPause()
        if (esperandoLogin) salioAlLogin = true
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // A segundo plano: que la web suba ya lo que tenga pendiente.
        if (paginaVisible && !isChangingConfigurations && !esperandoCierre) {
            webView?.evaluateJavascript(PuenteJs.JS_SUBE_YA, null)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(K_INTENTO_AUTO, intentoAutoHecho)
        outState.putBoolean(K_ESPERANDO_LOGIN, esperandoLogin)
        outState.putBoolean(K_SALIO_AL_LOGIN, salioAlLogin)
        val w = webView
        if (w != null && paginaVisible) {
            val b = Bundle()
            w.saveState(b)
            outState.putBundle(K_WEB, b)
        }
    }

    override fun onDestroy() {
        if (ServicioJuego.alCerrar === alCerrar) ServicioJuego.alCerrar = null
        val w = webView
        if (isFinishing && !cerradoDeVerdad && w != null && (esperandoCierre || paginaVisible)) {
            // Quitada de recientes (o cerrada a medio «Cerrar»): el WebView sigue vivo fuera de la
            // pantalla hasta que la web confirme la subida o pasen 10 s; mientras, el servicio
            // mantiene el proceso con la notificación «Guardando…». Luego terminaDeVerdad().
            (w.parent as? ViewGroup)?.removeView(w)
            ServicioJuego.guardandoAlCerrar = true
            ServicioJuego.muestraGuardando(applicationContext)
            if (!esperandoCierre) {
                esperandoCierre = true
                w.evaluateJavascript(PuenteJs.JS_SUBE_PARA_CERRAR, null)
                principal.postDelayed(cierreAgotado, ESPERA_CIERRE_MS)
            }
            super.onDestroy()
            return
        }
        principal.removeCallbacks(cierreAgotado)
        if (isFinishing) ServicioJuego.para(applicationContext)
        destruyeWebView()
        super.onDestroy()
    }

    private companion object {
        const val COOKIE = "CF_Authorization"
        const val ORIGEN_JUEGO = "https://poke.crove.cc"

        /** Lo que pidió el controlador y, además, si la memoria compartida se puede clonar (enviar a un worker). */
        const val JS_DIAGNOSTICO =
            "JSON.stringify({coi:self.crossOriginIsolated,sab:typeof SharedArrayBuffer," +
                "wasm:typeof WebAssembly," +
                "threads:(()=>{try{new WebAssembly.Memory({initial:1,maximum:1,shared:true});return true}" +
                "catch(e){return String(e)}})()," +
                "clonar:(()=>{try{structuredClone(new WebAssembly.Memory({initial:1,maximum:1,shared:true}));" +
                "return true}catch(e){return String(e)}})()," +
                "url:location.href})"
        const val ESPERA_CIERRE_MS = 10_000L
        const val UMBRAL_RENOVAR_VOLVER_S = 3_600L
        const val PREFS_APP = "app"
        const val K_PERMISO_PEDIDO = "permiso_avisos_pedido"
        const val K_INTENTO_AUTO = "intento_auto"
        const val K_ESPERANDO_LOGIN = "esperando_login"
        const val K_SALIO_AL_LOGIN = "salio_al_login"
        const val K_WEB = "web"
    }
}
