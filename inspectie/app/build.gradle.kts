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
    namespace = "nl.schipper.inspectie"
    compileSdk = 34
    defaultConfig {
        applicationId = "nl.schipper.inspectie"
        minSdk = 26
        targetSdk = 34
        versionCode = 16
        versionName = "0.8.0"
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
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    // zelfde set als Order Desk, zodat het bouwen zonder internet dezelfde onderdelen gebruikt
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
