package nl.schipper.orderdesk

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

/**
 * ⚓ Schipper Orderdesk — Android-app (2.19.1, B54). De pc blijft de baas: deze app is het bedienpaneel.
 *
 *  - 👆 App-slot: vingerafdruk/gezicht (of de telefooncode) bij openen en na 2 minuten weg.
 *  - 👆 Extra controle voor Orderdesk (nieuw toestel/plek, live, automatisch handelen, hefboom): een sleutel in de
 *    Android-Keystore ondertekent een uitdaging van Orderdesk, alleen direct na je vingerafdruk/gezicht.
 *  - 🔒 Alleen https naar je eigen Orderdesk (…ts.net of …up.railway.app). Andere links → gewone browser.
 *  - 🔔 Eigen meldingen: alleen toestemming nodig en echte 🔴-problemen.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var slot: LinearLayout
    private val opslag by lazy { Opslag(this) }
    private val main = Handler(Looper.getMainLooper())
    private var wegSinds = 0L
    private var open = false
    // 3.38.1: bestand kiezen (zip uploaden) werkte niet in de app — de app had geen bestandskiezer
    private var kiezer: ValueCallback<Array<Uri>>? = null
    private val bestand = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        val uris = when {
            d?.clipData != null -> Array(d.clipData!!.itemCount) { i -> d.clipData!!.getItemAt(i).uri }
            d?.data != null -> arrayOf(d.data!!)
            else -> null
        }
        kiezer?.onReceiveValue(uris)
        kiezer = null
    }

    private val kijk = object : Runnable {
        override fun run() {
            Thread { try { Meldingen.haal(applicationContext) } catch (_: Exception) {} }.start()
            main.postDelayed(this, 30_000)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Meldingen.kanaal(this)
        Meldingen.plan(this)
        oudAdresOvernemen()

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportZoom(false)
            settings.userAgentString = settings.userAgentString + " OrderdeskApp/3.52.0"
            webViewClient = Client()
            setDownloadListener { url, _, _, _, _ -> try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {} }
            webChromeClient = Vensters()   // 3.36.2: vragen (Intrekken, bevestigen) werkten niet in de app
            addJavascriptInterface(Brug(), "OrderdeskApp")
        }
        swipe = SwipeRefreshLayout(this).apply {
            addView(web, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setOnRefreshListener { web.reload() }
            setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 }
        }
        slot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B1A30"))                              // 3.52.0: eigen stijl donkerblauw + goud
            addView(TextView(context).apply { text = "⚓ Captain"; textSize = 28f; setTextColor(Color.parseColor("#D4AF37")); gravity = Gravity.CENTER
                slotTitel = this })
            addView(Button(context).apply {
                text = "👆 Ontgrendel"; minHeight = (48 * resources.displayMetrics.density).toInt()
                setBackgroundColor(Color.parseColor("#D4AF37")); setTextColor(Color.parseColor("#0B1A30"))
                setOnClickListener { ontgrendel() }
            })
            isClickable = true
        }
        setContentView(FrameLayout(this).apply { addView(swipe); addView(slot) })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack()                    // 3.57.3: precies één stap terug; aan het begin = app dicht
                else finish()
            }
        })
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val url = opslag.url
        if (url.isNullOrBlank() || !Opslag.toegestaan(url)) askUrl()
        else if (!naarDoel(intent)) {                                                           // 3.57.3: Captain openen = dashboard van de pc
            val tab = intent?.getStringExtra("tab")
            if (tab != null) load(url, tab) else naarDoel(Intent().putExtra("doel", "captain"))
        }
        ontgrendel()
        beginschermEenmalig()
    }

    /** 3.54.1: staat de app nu op Orderdesk zelf (zelfde poort als het ingestelde adres)? */
    private fun opBasis(): Boolean {
        val b = Uri.parse(opslag.url ?: return true)
        val nu = Uri.parse(web.url ?: return true)
        return nu.host == b.host && nu.port == b.port
    }

    /** 3.54.1: één keer na installeren de vier snelkoppelingen op het beginscherm aanbieden (Android vraagt per knop 'Toevoegen').
     *  Daarna nooit meer; ze blijven ook altijd onder lang drukken op het ⚓-icoon. */
    private val LANG = mapOf("start" to R.string.sk_start_lang, "genesis" to R.string.sk_genesis_lang,
        "inspectie" to R.string.sk_inspectie_lang, "nu" to R.string.sk_nu_lang)

    private fun beginschermEenmalig() {
        val pref = getSharedPreferences("captain_app", MODE_PRIVATE)
        if (pref.getBoolean("beginscherm_354", false) || opslag.url.isNullOrBlank()) return
        val sm = getSystemService(ShortcutManager::class.java) ?: return
        if (!sm.isRequestPinShortcutSupported) return
        pref.edit().putBoolean("beginscherm_354", true).apply()
        val rij = listOf("genesis" to (R.string.sk_genesis to R.drawable.sk_genesis), "inspectie" to (R.string.sk_inspectie to R.drawable.sk_inspectie),
            "nu" to (R.string.sk_nu to R.drawable.sk_orderdesk), "start" to (R.string.sk_start to R.drawable.sk_orderdesk))
        val al = sm.pinnedShortcuts.map { it.id }.toSet()
        val open = rij.filter { it.first !in al }.toMutableList()
        val actie = "nl.schipper.orderdesk.PIN_VOLGENDE"
        fun volgende() {
            val (id, rs) = open.removeFirstOrNull() ?: return
            val i = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("doel", id)
            val info = ShortcutInfo.Builder(this, id).setShortLabel(getString(rs.first)).setLongLabel(getString(LANG[id] ?: rs.first)).setIcon(Icon.createWithResource(this, rs.second)).setIntent(i).build()
            val cb = PendingIntent.getBroadcast(this, id.hashCode(), Intent(actie).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
            try { sm.requestPinShortcut(info, cb.intentSender) } catch (_: Exception) {}
        }
        val ontvanger = object : BroadcastReceiver() { override fun onReceive(c: Context, x: Intent) { volgende() } }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(ontvanger, IntentFilter(actie), Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(ontvanger, IntentFilter(actie))
        main.postDelayed({ volgende() }, 2500)
    }

    /** Versie 2.1 bewaarde het adres onversleuteld; eenmalig overzetten. */
    private fun oudAdresOvernemen() {
        val oud = getSharedPreferences("orderdesk", MODE_PRIVATE)
        val u = oud.getString("url", null)
        if (opslag.url == null && u != null) {
            opslag.url = u
            oud.edit().remove("url").apply()
        }
    }

    // ------------------------------------------------------------------ 👆 app-slot
    private var slotTitel: TextView? = null

    private fun ontgrendel() {
        val bm = BiometricManager.from(this)
        val soort = if (Build.VERSION.SDK_INT >= 30)
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        else BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (bm.canAuthenticate(soort) != BiometricManager.BIOMETRIC_SUCCESS) {      // geen schermvergrendeling: niet blokkeren
            slot.visibility = View.GONE; open = true; return
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("⚓ " + doelNaam() + " openen")
            .setSubtitle("Vingerafdruk, gezicht of je telefooncode")
            .setAllowedAuthenticators(soort)
            .build()
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                slot.visibility = View.GONE; open = true
            }
        }).authenticate(info)
    }

    // ------------------------------------------------------------------ 🌉 brug voor het dashboard
    inner class Brug {
        @JavascriptInterface
        fun hasKey(): Boolean = AppSleutel.bestaat()

        @JavascriptInterface
        fun publicKey(): String = AppSleutel.publiek()

        /** 3.32.0 📡 Casten: TV-scherm openen en de Cast-keuze van Android tonen (scherm spiegelen naar je tv). */
        @JavascriptInterface
        fun casten(url: String) {
            runOnUiThread {
                if (Opslag.toegestaan(url)) web.loadUrl(url)
                val keuzes = listOf(Intent(Settings.ACTION_CAST_SETTINGS), Intent("android.settings.WIFI_DISPLAY_SETTINGS"))
                for (k in keuzes) {
                    try {
                        startActivity(k.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break
                    } catch (e: Exception) {
                        continue
                    }
                }
            }
        }

        @JavascriptInterface
        fun setDevice(token: String) {
            if (token.isNotBlank()) opslag.toestel = token
        }

        /** Ondertekent de uitdaging van Orderdesk na vingerafdruk/gezicht; roept daarna window[cb](sig, fout) aan. */
        @JavascriptInterface
        fun sign(challenge: String, cb: String) {
            main.post {
                val terug = { sig: String?, fout: String? ->
                    web.evaluateJavascript("window['$cb'] && window['$cb'](${JSONObject.quote(sig ?: "")}, " +
                        "${JSONObject.quote(fout ?: "")})", null)
                }
                val sg = try { AppSleutel.ondertekenaar() } catch (e: Exception) {
                    terug(null, "sleutel niet bruikbaar (nieuwe vingerafdruk toegevoegd? Koppel opnieuw)"); return@post
                }
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("⚓ Bevestig met je vingerafdruk of gezicht")
                    .setSubtitle("Extra controle van Orderdesk")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .setNegativeButtonText("Annuleren")
                    .build()
                BiometricPrompt(this@MainActivity, ContextCompat.getMainExecutor(this@MainActivity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            try {
                                val s = result.cryptoObject!!.signature!!
                                s.update(challenge.toByteArray(Charsets.UTF_8))
                                terug(Base64.encodeToString(s.sign(), Base64.NO_WRAP), null)
                            } catch (e: Exception) {
                                terug(null, e.message)
                            }
                        }

                        override fun onAuthenticationError(code: Int, msg: CharSequence) {
                            terug(null, msg.toString())
                        }
                    }).authenticate(info, BiometricPrompt.CryptoObject(sg))
            }
        }
    }

    // ------------------------------------------------------------------ laden
    private fun load(url: String, tab: String? = null) {
        web.loadUrl(url.trimEnd('/') + "/?app=1" + (tab?.let { "#$it" } ?: ""))
    }

    /** 3.52.0: snelkoppeling (lang drukken op het icoon) → Genesis of Captain Inspection via het vaste Tailscale-adres :8443. */
    /** 3.57.1: de losse ingangen (eigen icoon in de app-lade, zonder extra anker-badge) zijn activity-aliassen. */
    private fun doelVan(i: Intent?): String? = i?.getStringExtra("doel") ?: when (i?.component?.className?.substringAfterLast('.')) {
        "GenesisIngang" -> "genesis"
        "InspectieIngang" -> "inspectie"
        "OrderdeskIngang" -> "nu"
        else -> null
    }

    /** 3.57.1: het ontgrendelscherm noemt het programma dat je opent (eerst stond er altijd "Orderdesk openen"). */
    private var huidigDoel: String? = null
    private fun doelNaam(): String = when (huidigDoel) {
        "genesis" -> getString(R.string.sk_genesis_lang)
        "inspectie" -> getString(R.string.sk_inspectie_lang)
        "nu" -> getString(R.string.sk_nu_lang)
        else -> "Captain"                                   // dashboard van de pc
    }

    private fun naarDoel(i: Intent?): Boolean {
        val doel = doelVan(i) ?: return false
        huidigDoel = doel
        slotTitel?.text = "⚓ " + doelNaam()
        val basis = opslag.url ?: return false
        val host = Uri.parse(basis).host ?: return false
        when (doel) {
            "captain", "start" -> web.loadUrl(viaOrderdesk(basis, "/genesis/"))     // 3.57.4: dashboard van de pc, via Orderdesk 3.57.1
            "genesis" -> web.loadUrl(viaOrderdesk(basis, "/genesis/apps"))          // 3.57.4: Genesis = programma's en knooppunt
            "inspectie" -> web.loadUrl("https://$host:8443/")
            "nu" -> load(basis, "nu")                                  // 3.54.1: Orderdesk-dashboard
            else -> web.loadUrl(viaOrderdesk(basis, "/genesis/"))
        }
        return true
    }

    /** 3.57.4: het adres van Orderdesk kent de app al; Orderdesk 3.57.1 geeft /genesis door aan Genesis (alleen kijken). */
    private fun viaOrderdesk(basis: String, pad: String): String {
        val u = Uri.parse(basis)
        return Uri.Builder().scheme(u.scheme).encodedAuthority(u.encodedAuthority).encodedPath(pad).build().toString()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        huidigDoel = null; slotTitel?.text = "⚓ Captain"                 // 3.57.1: gewoon openen = Captain
        if (naarDoel(intent)) return
        if (intent.action == Intent.ACTION_MAIN && intent.getStringExtra("tab") == null) {   // 3.57.3: het Captain-icoon = dashboard
            naarDoel(Intent().putExtra("doel", "captain")); return
        }
        val tab = intent.getStringExtra("tab") ?: return
        opslag.url?.let { load(it, tab) }
    }

    private fun askUrl(error: String? = null) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            hint = "https://jouw-pc.tailxxxx.ts.net"
            setText(opslag.url ?: "https://")
        }
        AlertDialog.Builder(this)
            .setTitle("Adres van je Orderdesk")
            .setMessage((error?.let { "$it\n\n" } ?: "") +
                "Op de pc: groep ⚙️ Systeem › tabblad Instellingen › 📱 Telefoon koppelen.\nVoorbeeld: https://workstation-boven.jouw-naam.ts.net\nTailscale moet op deze telefoon aan staan.")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Verbinden") { _, _ ->
                val u = input.text.toString().trim().trimEnd('/')
                if (!Opslag.toegestaan(u)) {
                    askUrl("Alleen https naar je eigen Orderdesk: een adres dat eindigt op .ts.net (Tailscale) of .up.railway.app.")
                } else {
                    opslag.url = u
                    load(u)
                }
            }
            .setNegativeButton("Afsluiten") { _, _ -> finish() }
            .show()
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url
            val home = Uri.parse(opslag.url ?: return true)
            return if (target.host == home.host && target.scheme == "https") {
                false
            } else {
                startActivity(Intent(Intent.ACTION_VIEW, target))
                true
            }
        }

        override fun onPageFinished(view: WebView, url: String) {
            swipe.isRefreshing = false
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            swipe.isRefreshing = false
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Orderdesk niet bereikbaar")
                .setMessage("Staat je pc aan, draait Orderdesk, en is Tailscale op deze telefoon verbonden?\n\n(${error.description})")
                .setPositiveButton("Opnieuw") { _, _ -> view.reload() }
                .setNeutralButton("Adres wijzigen") { _, _ -> askUrl() }
                .setNegativeButton("Sluiten", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        if (open && wegSinds > 0 && SystemClock.elapsedRealtime() - wegSinds > 120_000) {
            open = false; slot.visibility = View.VISIBLE; ontgrendel()
        }
        main.removeCallbacks(kijk)
        main.post(kijk)
    }

    override fun onPause() {
        wegSinds = SystemClock.elapsedRealtime()
        main.removeCallbacks(kijk)
        web.onPause()
        super.onPause()
    }

    /** 3.36.2: confirm/alert/prompt van de webpagina als gewoon Android-venster tonen. */
    inner class Vensters : WebChromeClient() {
        override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            kiezer?.onReceiveValue(null); kiezer = cb
            return try {
                val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                bestand.launch(Intent.createChooser(i, "Kies een bestand")); true
            } catch (_: Exception) { kiezer = null; false }
        }
        override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult): Boolean {
            AlertDialog.Builder(this@MainActivity).setMessage(message).setCancelable(false)
                .setPositiveButton("OK") { _, _ -> result.confirm() }.show(); return true
        }
        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult): Boolean {
            AlertDialog.Builder(this@MainActivity).setMessage(message)
                .setPositiveButton("Ja") { _, _ -> result.confirm() }
                .setNegativeButton("Nee") { _, _ -> result.cancel() }
                .setOnCancelListener { result.cancel() }.show(); return true
        }
        override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean {
            val veld = EditText(this@MainActivity).apply { setText(defaultValue ?: "") }
            AlertDialog.Builder(this@MainActivity).setMessage(message).setView(veld)
                .setPositiveButton("OK") { _, _ -> result.confirm(veld.text.toString()) }
                .setNegativeButton("Annuleren") { _, _ -> result.cancel() }
                .setOnCancelListener { result.cancel() }.show(); return true
        }
    }
}
