import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ⚓ 3.56.3 — ondertekensleutel buiten de broncode. Volgorde per gegeven: omgevingsvariabele → Gradle-eigenschap
// (captain.<naam> in gradle.properties van je gebruikersmap, of -Pcaptain.<naam>=…) → <gebruikersmap>/.captain/onderteken.properties.
//   sleutelbestand   CAPTAIN_KEYSTORE              captain.keystore             standaard: <gebruikersmap>/.captain/onderteken.keystore
//   wachtwoord       CAPTAIN_KEYSTORE_WACHTWOORD   captain.keystoreWachtwoord   keystoreWachtwoord=…
//   alias            CAPTAIN_SLEUTEL_ALIAS         captain.sleutelAlias         sleutelAlias=…
//   wachtwoord alias CAPTAIN_SLEUTEL_WACHTWOORD    captain.sleutelWachtwoord    sleutelWachtwoord=…
// Het moet dezelfde sleutel blijven als van de app op je telefoon; anders installeert een nieuwe APK niet over de oude heen.
val captainMap = File(System.getProperty("user.home"), ".captain")
val sleutelEigenschappen = Properties().apply {
    val f = File(captainMap, "onderteken.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun sleutelGegeven(omgeving: String, naam: String): String? =
    System.getenv(omgeving)?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("captain.$naam") as String?)?.takeIf { it.isNotBlank() }
        ?: sleutelEigenschappen.getProperty(naam)?.takeIf { it.isNotBlank() }

val sleutelBestand = File(sleutelGegeven("CAPTAIN_KEYSTORE", "keystore") ?: File(captainMap, "onderteken.keystore").path)
val sleutelWachtwoordKeystore = sleutelGegeven("CAPTAIN_KEYSTORE_WACHTWOORD", "keystoreWachtwoord")
val sleutelAlias = sleutelGegeven("CAPTAIN_SLEUTEL_ALIAS", "sleutelAlias")
val sleutelWachtwoordSleutel = sleutelGegeven("CAPTAIN_SLEUTEL_WACHTWOORD", "sleutelWachtwoord")
val sleutelCompleet = sleutelBestand.isFile && sleutelWachtwoordKeystore != null && sleutelAlias != null && sleutelWachtwoordSleutel != null

// Zonder de eigen sleutel zou Android de standaard-debugsleutel van deze pc pakken: die APK past niet over de bestaande app.
gradle.taskGraph.whenReady {
    val bouwt = allTasks.any { it.project == project && Regex("^(assemble|package|install|bundle).*").matches(it.name) }
    if (bouwt && !sleutelCompleet) {
        throw GradleException(
            "Ondertekensleutel niet compleet. Verwacht: " + sleutelBestand.path + " (bestaat: " + sleutelBestand.isFile + ") en de drie " +
                "gegevens (wachtwoord, alias, wachtwoord van de alias) via CAPTAIN_*-omgevingsvariabelen of " +
                File(captainMap, "onderteken.properties").path + ". Op de pc regelt maak_apk.bat dit; op GitHub de secrets (zie README)."
        )
    }
}

android {
    namespace = "nl.schipper.orderdesk"
    compileSdk = 34

    defaultConfig {
        applicationId = "nl.schipper.orderdesk"
        minSdk = 26
        targetSdk = 34
        versionCode = 28
        versionName = "3.57.3"
    }
    // 3.33.0: vaste ondertekening, zodat elke nieuwe APK (GitHub of maak_apk.bat) over de vorige heen installeert zonder
    // opnieuw koppelen. 3.56.3: de sleutel en de wachtwoorden staan NIET meer in de broncode (zie bovenaan dit bestand).
    signingConfigs {
        getByName("debug") {
            if (sleutelCompleet) {
                storeFile = sleutelBestand
                storePassword = sleutelWachtwoordKeystore
                keyAlias = sleutelAlias
                keyPassword = sleutelWachtwoordSleutel
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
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
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.biometric:biometric:1.1.0")                 // 👆 vingerafdruk / gezicht (B54)
    implementation("androidx.work:work-runtime-ktx:2.9.1")               // 🔔 meldingen ophalen op de achtergrond
    implementation("androidx.security:security-crypto:1.1.0-alpha06")    // 🔒 adres + toestelsleutel versleuteld bewaren
}
