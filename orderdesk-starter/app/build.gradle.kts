plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Leest een instelling van buiten de broncode: eerst gradle.properties in de gebruikersmap (of -P), dan de omgeving.
fun captainInstelling(naam: String): String? =
    (project.findProperty(naam) as String?)?.takeIf { it.isNotBlank() } ?: System.getenv(naam)?.takeIf { it.isNotBlank() }

fun captainVerplicht(naam: String): String = captainInstelling(naam) ?: throw GradleException(
    naam + " ontbreekt. Zet hem in %USERPROFILE%\\.gradle\\gradle.properties (zie README, 'Android-sleutel buiten de broncode').")

android {
    namespace = "nl.schipper.orderdeskstarter"
    compileSdk = 34
    defaultConfig {
        applicationId = "nl.schipper.orderdeskstarter"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }
    // Zelfde vaste ondertekening als Order Desk: elke nieuwe APK installeert over de vorige heen.
    // 0.13.0: de sleutel en de wachtwoorden staan NIET meer in de broncode. Zie README › "Android-sleutel buiten de broncode".
    //   sleutelbestand: omgevingsvariabele CAPTAIN_KEYSTORE, of %USERPROFILE%\.captain\onderteken.keystore
    //   wachtwoorden:   %USERPROFILE%\.gradle\gradle.properties (CAPTAIN_KEYSTORE_WACHTWOORD, CAPTAIN_SLEUTEL_ALIAS,
    //                   CAPTAIN_SLEUTEL_WACHTWOORD) of omgevingsvariabelen met dezelfde naam
    signingConfigs {
        getByName("debug") {
            val sleutelbestand = file(captainInstelling("CAPTAIN_KEYSTORE")
                ?: (System.getProperty("user.home") + "/.captain/onderteken.keystore"))
            if (!sleutelbestand.isFile) throw GradleException(
                "De ondertekensleutel ontbreekt: " + sleutelbestand + ". Zet de bestaande onderteken.keystore daar eenmalig neer " +
                "(zie README, 'Android-sleutel buiten de broncode'). Maak GEEN nieuwe sleutel: dan installeert de app niet meer als update.")
            storeFile = sleutelbestand
            storePassword = captainVerplicht("CAPTAIN_KEYSTORE_WACHTWOORD")
            keyAlias = captainVerplicht("CAPTAIN_SLEUTEL_ALIAS")
            keyPassword = captainVerplicht("CAPTAIN_SLEUTEL_WACHTWOORD")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
