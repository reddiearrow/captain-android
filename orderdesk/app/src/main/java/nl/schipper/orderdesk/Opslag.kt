package nl.schipper.orderdesk

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** 🔒 Adres, toestelsleutel en laatst-geziene melding — versleuteld met een sleutel uit de Android-Keystore. */
class Opslag(ctx: Context) {
    private val prefs: SharedPreferences = try {
        val mk = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            ctx, "orderdesk_veilig", mk,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        ctx.getSharedPreferences("orderdesk", Context.MODE_PRIVATE)   // noodgeval: oude toestellen zonder Keystore
    }

    var url: String?
        get() = prefs.getString("url", null)
        set(v) = prefs.edit().putString("url", v).apply()

    var toestel: String?
        get() = prefs.getString("toestel", null)
        set(v) = prefs.edit().putString("toestel", v).apply()

    var laatsteMelding: Int
        get() = prefs.getInt("laatste", 0)
        set(v) = prefs.edit().putInt("laatste", v).apply()

    companion object {
        /** Alleen https naar je eigen Orderdesk: Tailscale (…ts.net) of je Railway-server (…up.railway.app). */
        fun toegestaan(u: String): Boolean {
            val uri = Uri.parse(u)
            val h = uri.host ?: return false
            return uri.scheme == "https" && (h.endsWith(".ts.net") || h.endsWith(".up.railway.app"))
        }
    }
}
