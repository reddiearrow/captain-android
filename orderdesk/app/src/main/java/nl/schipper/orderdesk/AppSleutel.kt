package nl.schipper.orderdesk

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * 👆 Sleutel in de Android-Keystore (EC P-256). De geheime helft verlaat de telefoon nooit en is ALLEEN te gebruiken
 * direct na een geslaagde vingerafdruk/gezicht (sterke biometrie). Orderdesk krijgt alleen de publieke helft.
 */
object AppSleutel {
    private const val ALIAS = "orderdesk_appsleutel"
    private fun ks(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun bestaat(): Boolean = try { ks().containsAlias(ALIAS) } catch (e: Exception) { false }

    /** Publieke sleutel (X.509/DER, base64). Maakt de sleutel aan als die er nog niet is. Leeg = geen biometrie ingesteld. */
    fun publiek(): String = try {
        if (!bestaat()) maak()
        Base64.encodeToString(ks().getCertificate(ALIAS).publicKey.encoded, Base64.NO_WRAP)
    } catch (e: Exception) {
        ""
    }

    private fun maak() {
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)        // nieuwe vingerafdruk erbij → opnieuw koppelen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            b.setUserAuthenticationValidityDurationSeconds(-1)
        }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(b.build())
            generateKeyPair()
        }
    }

    /** Handtekening klaarzetten; pas te gebruiken na de vingerafdruk (BiometricPrompt met CryptoObject). */
    fun ondertekenaar(): Signature {
        val key = ks().getKey(ALIAS, null) as PrivateKey
        return Signature.getInstance("SHA256withECDSA").apply { initSign(key) }
    }

    fun wis() {
        try { ks().deleteEntry(ALIAS) } catch (_: Exception) {}
    }
}
