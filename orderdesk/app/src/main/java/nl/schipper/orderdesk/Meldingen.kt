package nl.schipper.orderdesk

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * 🔔 Eigen meldingen (B54) — alleen wat ook door de strakke regels komt: jouw toestemming nodig en 🔴-problemen.
 * App open: elke 30 s kijken. App dicht: Android staat minimaal elke 15 minuten toe (WorkManager).
 */
object Meldingen {
    const val KANAAL = "orderdesk_belangrijk"

    fun kanaal(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val c = NotificationChannel(KANAAL, "Orderdesk — toestemming en problemen", NotificationManager.IMPORTANCE_HIGH)
            c.description = "Alleen als jouw toestemming nodig is of bij een echt (rood) probleem"
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(c)
        }
    }

    fun plan(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<Ophaler>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("orderdesk_meldingen", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Haalt nieuwe meldingen op en toont ze. Draait NIET op de UI-thread. */
    fun haal(ctx: Context) {
        val o = Opslag(ctx)
        val base = o.url ?: return
        val tok = o.toestel ?: return
        if (!Opslag.toegestaan(base)) return
        val c = URL(base.trimEnd('/') + "/api/app/meldingen?since=" + o.laatsteMelding).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("X-Device-Token", tok)
            if (c.responseCode != 200) return
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val items = j.getJSONArray("items")
            for (i in 0 until items.length()) {
                val it = items.getJSONObject(i)
                // 3.32.0: in de melding (en dus ook in de auto) de tekst zonder bedragen
                val tekst = it.optString("auto_tekst", "").ifBlank { it.getString("text") }
                toon(ctx, it.getInt("id"), tekst, it.optBoolean("toestemming"), it.optString("tab", "meldingen"))
            }
            if (j.optInt("last", 0) > o.laatsteMelding) o.laatsteMelding = j.getInt("last")
        } finally {
            c.disconnect()
        }
    }

    private fun toon(ctx: Context, id: Int, tekst: String, toestemming: Boolean, tab: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = Intent(ctx, MainActivity::class.java).apply {
            putExtra("tab", tab)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // 3.32.0 Android Auto: een bericht (MessagingStyle) met 'gelezen' en 'antwoorden'. Antwoorden doet NIETS met
        // je handel: het sluit alleen de melding. Tijdens het rijden geen acties (afspraak).
        val ik = Person.Builder().setName("Ik").build()
        val kapitein = Person.Builder().setName("Captain Orderdesk").setImportant(true).build()
        val stijl = NotificationCompat.MessagingStyle(ik)
            .setConversationTitle(if (toestemming) "⚓ Jouw toestemming nodig" else "⚓ Orderdesk")
            .addMessage(tekst, System.currentTimeMillis(), kapitein)
        val gelezen = PendingIntent.getBroadcast(ctx, id * 2, Intent(ctx, AutoAntwoord::class.java).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val antwoord = PendingIntent.getBroadcast(ctx, id * 2 + 1, Intent(ctx, AutoAntwoord::class.java).putExtra("id", id),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val leesActie = NotificationCompat.Action.Builder(android.R.drawable.ic_menu_view, "Gelezen", gelezen)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false).build()
        val antwoordActie = NotificationCompat.Action.Builder(android.R.drawable.ic_menu_send, "Antwoorden", antwoord)
            .addRemoteInput(RemoteInput.Builder(AutoAntwoord.SLEUTEL).setLabel("Antwoord").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false).build()
        val n = NotificationCompat.Builder(ctx, KANAAL)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(if (toestemming) "⚓ Jouw toestemming nodig" else "⚓ Orderdesk")
            .setContentText(tekst.take(120))
            .setStyle(stijl)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .addAction(antwoordActie)
            .addInvisibleAction(leesActie)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
    }

    class Ophaler(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
        override fun doWork(): Result = try {
            haal(applicationContext); Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
