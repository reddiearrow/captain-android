package nl.schipper.orderdeskstarter

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/** ⚓ Opent het Orderdesk-dashboard in de Captain-app (pakket nl.schipper.orderdesk). Staat die app er niet, dan een korte uitleg. */
class Start : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val i = Intent(Intent.ACTION_VIEW).setClassName("nl.schipper.orderdesk", "nl.schipper.orderdesk.MainActivity")
            .putExtra("doel", "nu").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "⚓ Installeer eerst de Captain-app (Captain-3.57.4.apk of nieuwer).", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
