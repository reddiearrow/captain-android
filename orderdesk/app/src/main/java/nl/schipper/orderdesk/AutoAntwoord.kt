package nl.schipper.orderdesk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * 3.32.0 Android Auto: 'gelezen' of 'antwoorden' vanuit de auto. Sluit alleen de melding.
 * Er gebeurt NIETS met je handel (afspraak: tijdens het rijden geen acties).
 */
class AutoAntwoord : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        if (id >= 0) NotificationManagerCompat.from(ctx).cancel(id)
    }

    companion object {
        const val SLEUTEL = "orderdesk_antwoord"
    }
}
