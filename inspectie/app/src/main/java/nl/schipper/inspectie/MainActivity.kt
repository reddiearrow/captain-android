package nl.schipper.inspectie

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.app.AlertDialog
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

/**
 * ⚓ Inspectie-App voor de telefoon (0.4.0).
 *  - Start in het keuzemenu (geen automatische doorverwijzing). De lijst komt uit assets/apps_registry.json:
 *    een nieuwe app = één blok erbij.
 *  - Inspectie-App: adres staat al ingevuld (https://jouw-pc.jouw-tailnet.ts.net:9443).
 *    Antwoordt dat niet, dan probeert de app vanzelf het reserve-adres (:8443). Het adres dat werkt wordt onthouden.
 *  - Opent een adres een andere app (bv. Order Desk), dan zegt de app dat.
 *  - Captain Orderdesk: opent de eigen Order Desk-app (met eigen beveiliging). Niet hier binnen.
 *  - Bovenbalk met "⚓ Apps" brengt je altijd terug naar het keuzemenu. Terug-knop: één stap terug.
 *  - Geen sleutels, geen saldi, geen pincode in deze app.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var scherm: LinearLayout
    private var kiezer: ValueCallback<Array<Uri>>? = null
    private var inKeuzemenu = true
    private var reserveGeprobeerd = false
    private val prefs by lazy { getSharedPreferences("inspectie", MODE_PRIVATE) }
    private val register by lazy {
        try { JSONObject(assets.open("apps_registry.json").bufferedReader().readText()) } catch (_: Exception) { JSONObject("{\"apps\":[]}") }
    }

    private val bestand = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        kiezer?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        kiezer = null
    }

    private fun inspectieApp(): JSONObject? {
        val a = register.optJSONArray("apps") ?: return null
        for (i in 0 until a.length()) if (a.getJSONObject(i).optString("id") == "inspectie_app") return a.getJSONObject(i)
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1A30"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.userAgentString = settings.userAgentString + " InspectieApp/0.8.0 CaptainCompliance/0.8.0"
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean {
                    val u = req.url
                    if (u.host == Uri.parse(adres()).host && u.scheme == "https") return false
                    startActivity(Intent(Intent.ACTION_VIEW, u)); return true
                }
                override fun onPageFinished(v: WebView, url: String) {
                    swipe.isRefreshing = false
                    val t = (v.title ?: "")
                    val moet = inspectieApp()?.optString("titel_bevat", "Inspectie") ?: "Inspectie"
                    // 0.8.0: nieuwe naam Captain Compliance; de oude titel (Inspectie) blijft ook goed
                    val juist = listOf(moet, "Compliance", "Inspect").any { t.contains(it, ignoreCase = true) }
                    if (t.isNotBlank() && !t.startsWith("http") && !juist) verkeerdeApp(t)
                    else if (juist) { bewaar(Uri.parse(url)); reserveGeprobeerd = false }
                }
                override fun onReceivedError(v: WebView, req: WebResourceRequest, e: WebResourceError) {
                    if (!req.isForMainFrame) return
                    val reserve = inspectieApp()?.optString("reserve_adres", "") ?: ""
                    if (!reserveGeprobeerd && reserve.isNotBlank() && Uri.parse(reserve).host == Uri.parse(adres()).host && reserve != adres()) {
                        reserveGeprobeerd = true; v.loadUrl(reserve); return            // reservepad: andere poort proberen
                    }
                    foutScherm(e.description.toString())
                }
            }
            // 0.7.0: rapport (Word/PDF) downloaden gaat via de browser van de telefoon
            setDownloadListener { url, _, _, _, _ -> try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {} }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                    kiezer?.onReceiveValue(null); kiezer = cb
                    return try { bestand.launch(p.createIntent()); true } catch (_: Exception) { kiezer = null; false }
                }
                // 0.7.0: vragen (Ja/Nee, OK, invullen) werkten niet in de app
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
        swipe = SwipeRefreshLayout(this).apply { addView(web); setOnRefreshListener { web.reload() } }
        scherm = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#0B1A30"))
            addView(bovenbalk(), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(swipe, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    inKeuzemenu -> finish()
                    web.canGoBack() -> web.goBack()
                    else -> keuzemenu()
                }
            }
        })
        keuzemenu()
    }

    /** Opgeslagen adres, anders het vooringevulde adres uit het register. */
    private fun adres(): String {
        val opgeslagen = prefs.getString("adres", "") ?: ""
        return normaliseer(opgeslagen.ifBlank { inspectieApp()?.optString("adres", "") ?: "" })
    }

    private fun bewaar(u: Uri) {
        val a = "https://${u.host}" + (if (u.port > 0) ":${u.port}" else "")
        if (a != prefs.getString("adres", "")) prefs.edit().putString("adres", a).apply()
    }

    /** Zonder poort (of 443) kom je bij Order Desk uit: dan de poort van de Inspectie-App invullen. */
    private fun normaliseer(invoer: String): String {
        var a = invoer.trim().trimEnd('/')
        if (a.isBlank() || a == "https:" || a == "https://") return ""
        if (!a.startsWith("https://")) a = "https://" + a.removePrefix("http://")
        val u = Uri.parse(a)
        val host = u.host ?: return a
        val standaard = Uri.parse(inspectieApp()?.optString("adres", "") ?: "").port.takeIf { it > 0 } ?: 9443
        return if (u.port == -1 || u.port == 443) "https://$host:$standaard" else "https://$host:${u.port}"
    }

    private fun bovenbalk(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(16, 8, 16, 8)
        setBackgroundColor(Color.parseColor("#11264A"))
        addView(Button(this@MainActivity).apply { text = "⚓ Apps"; setOnClickListener { keuzemenu() } })
        addView(TextView(this@MainActivity).apply {
            text = "  Captain Compliance"; setTextColor(Color.parseColor("#D4AF37")); textSize = 16f
        })
    }

    private fun startInspectie() {
        inKeuzemenu = false; reserveGeprobeerd = false
        if (adres().isBlank()) { vraagAdres(); return }
        setContentView(scherm); web.loadUrl(adres())
    }

    private fun startOrderDesk(app: JSONObject) {
        val i = packageManager.getLaunchIntentForPackage(app.optString("pakket", "nl.schipper.orderdesk"))
        if (i != null) { startActivity(i); return }
        val l = vak()
        l.addView(tekst("🧭 Captain Orderdesk", true))
        l.addView(tekst("De Order Desk-app staat niet op dit toestel.\nInstalleer Orderdesk-app (APK) en koppel hem met de QR-code op de pc.\n\nOrder Desk opent hier bewust niet: hij heeft zijn eigen beveiliging."))
        l.addView(Button(this).apply { text = "⚓ Terug naar keuzemenu"; setOnClickListener { keuzemenu() } })
        setContentView(l)
    }

    private fun keuzemenu() {
        inKeuzemenu = true
        val l = vak().apply { gravity = Gravity.CENTER_HORIZONTAL }
        l.addView(tekst("⚓ Kies een app", true))
        val a = register.optJSONArray("apps")
        if (a != null) for (i in 0 until a.length()) {
            val app = a.getJSONObject(i)
            if (!app.optBoolean("actief", true)) continue
            l.addView(Button(this).apply {
                text = "${app.optString("icoon")}  ${app.optString("naam")}\n${app.optString("omschrijving")}"
                isAllCaps = false; textSize = 18f; setPadding(24, 36, 24, 36)
                setOnClickListener {
                    when (app.optString("id")) {
                        "inspectie_app" -> startInspectie()
                        else -> if (app.optString("soort") == "app") startOrderDesk(app)
                                else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.optString("adres"))))
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 24 })
        }
        l.addView(Button(this).apply { text = "Adres Captain Compliance wijzigen"; isAllCaps = false; setOnClickListener { vraagAdres() } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 48 })
        l.addView(tekst("Adres nu: ${adres()}"))
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B1A30")); addView(l) })
    }

    private fun vak(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(56, 56, 56, 56)
        setBackgroundColor(Color.parseColor("#0B1A30"))
    }

    private fun tekst(t: String, groot: Boolean = false) = TextView(this).apply {
        text = t; setTextColor(if (groot) Color.parseColor("#D4AF37") else Color.WHITE); textSize = if (groot) 24f else 16f
        setPadding(0, 16, 0, 16)
    }

    private fun vraagAdres() {
        inKeuzemenu = false
        val l = vak()
        val veld = EditText(this).apply { setText(adres().ifBlank { "https://" }); setTextColor(Color.WHITE); setSingleLine() }
        l.addView(tekst("⚓ Captain Compliance", true))
        l.addView(tekst("Het adres staat al ingevuld. Klopt het niet? Het juiste adres staat op de pc in:\nInspectieApp\\data\\telefoon-adres.txt\n\nVoorbeeld: https://jouw-pc.jouw-tailnet.ts.net:9443\n(alleen de naam van de pc mag ook; de poort vul ik zelf in)\n\nTailscale moet aan staan op deze telefoon."))
        l.addView(veld, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        l.addView(Button(this).apply {
            text = "Opslaan en openen"
            setOnClickListener {
                val a = normaliseer(veld.text.toString())
                if (a.isNotBlank()) { prefs.edit().putString("adres", a).apply(); startInspectie() }
            }
        })
        l.addView(Button(this).apply { text = "⚓ Terug naar keuzemenu"; setOnClickListener { keuzemenu() } })
        setContentView(l)
    }

    private fun verkeerdeApp(titel: String) {
        val l = vak()
        l.addView(tekst("⚓ Dit is niet Captain Compliance", true))
        l.addView(tekst("Dit adres opent \"$titel\".\n\nAdres nu: ${adres()}\nKies een ander adres, of start Captain Compliance (Inspectie-App) op de pc."))
        l.addView(Button(this).apply { text = "Adres wijzigen"; setOnClickListener { vraagAdres() } })
        l.addView(Button(this).apply { text = "⚓ Terug naar keuzemenu"; setOnClickListener { keuzemenu() } })
        setContentView(l)
    }

    private fun foutScherm(oorzaak: String) {
        val l = vak()
        l.addView(tekst("⚓ De pc antwoordt niet", true))
        l.addView(tekst("Staat de pc aan, draait Captain Compliance (Inspectie-App) en staat Tailscale aan op beide toestellen?\n\nAdres: ${adres()}\n($oorzaak)"))
        l.addView(Button(this).apply { text = "Opnieuw"; setOnClickListener { startInspectie() } })
        l.addView(Button(this).apply { text = "Adres wijzigen"; setOnClickListener { vraagAdres() } })
        l.addView(Button(this).apply { text = "⚓ Terug naar keuzemenu"; setOnClickListener { keuzemenu() } })
        setContentView(l)
    }
}
