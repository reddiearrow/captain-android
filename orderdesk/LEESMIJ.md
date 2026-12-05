# ⚓ Orderdesk — Android-app (2.19.1, B54)

De pc blijft de baas: daar draaien de handel, de sleutels en de YubiKey. Deze app is het **bedienpaneel**.

| Wat | Hoe |
|---|---|
| 👆 App openen | vingerafdruk, gezicht of je telefooncode; na 2 minuten weg opnieuw |
| 👆 Extra controle | nieuw toestel/plek, live zetten, automatisch handelen, hefboom: vingerafdruk/gezicht. Een sleutel in de Android-Keystore ondertekent dan een uitdaging van Orderdesk. Die sleutel verlaat de telefoon nooit. |
| 🔒 Verbinding | alleen https naar je eigen Orderdesk (…`.ts.net` of …`.up.railway.app`); andere links openen in de browser |
| 🔔 Meldingen | alleen als jouw toestemming nodig is of bij een echt 🔴-probleem. App open: binnen 30 s. App dicht: binnen ± 15 min (Android-grens). Tik = juiste scherm. |
| 🖥 Alleen op de pc | sleutels, YubiKeys, IP-lijst, gebruikers |

> **Eerlijk:** deze app is niet door Claude gebouwd of op een telefoon getest (geen Android-bouwomgeving beschikbaar).
> Lukt het bouwen niet, stuur dan de foutmelding uit GitHub → Actions; dan lossen we het samen op.

## 🔑 De ondertekensleutel staat buiten de broncode (3.56.3)
De sleutel waarmee de APK ondertekend wordt, zit niet meer in de zip of in GitHub. Het blijft **dezelfde sleutel**: alleen
dan installeert een nieuwe APK over de app die al op je telefoon staat (koppeling blijft bewaard).

- **Op de pc:** `%USERPROFILE%\.captain\onderteken.keystore` + `onderteken.properties` (wachtwoord, alias, wachtwoord van de alias).
  Orderdesk en `maak_apk.bat` kopiëren de sleutel van je vorige installatie daar één keer heen. Maak er een back-up van.
- **Op GitHub:** vier secrets (zie hieronder en `.github/workflows/apk.yml`). Stap 5 hieronder draait nu bij een **tag**
  (`apk-3.55.0`) of met de hand (Actions → APK bouwen → Run workflow), niet meer bij elke push.
- Staat de broncode als geheel in één repo (map `android` in een submap)? Kopieer `android/.github/workflows/apk.yml`
  dan naar `.github/workflows/apk-orderdesk.yml` in de hoofdmap van die repo; GitHub leest alleen daar.

| Secret | Inhoud |
|---|---|
| `CAPTAIN_KEYSTORE_BASE64` | het bestand `onderteken.keystore` als base64-tekst |
| `CAPTAIN_KEYSTORE_WACHTWOORD` | wachtwoord van de keystore |
| `CAPTAIN_SLEUTEL_ALIAS` | alias van de sleutel |
| `CAPTAIN_SLEUTEL_WACHTWOORD` | wachtwoord van de alias |

Base64 maken (PowerShell, zet de tekst op het klembord):
`[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.captain\onderteken.keystore")) | Set-Clipboard`

## APK laten bouwen door GitHub (geen Android Studio nodig)
1. **Browser (pc) → https://github.com** → *Sign up* (gratis) of inloggen.
2. **GitHub → rechtsboven ＋ → New repository** → naam `orderdesk-app` → kies **Private** → *Create repository*.
3. **GitHub, venster van de nieuwe repo → link "uploading an existing file"**.
4. **Verkenner (pc) → je Orderdesk-map → map `android`** → selecteer **alles wat erin staat** (ook de map `.github`;
   zie je die niet: Verkenner → *Beeld* → *Weergeven* → *Verborgen items*) → sleep het naar het GitHub-venster →
   *Commit changes*.
5. **GitHub → tabblad Actions** → "APK bouwen" draait vanzelf (± 5 min, groen vinkje = klaar).
6. **Actions → de bovenste run → onderaan *Artifacts* → `orderdesk-apk`** → downloaden (zip met `app-debug.apk`).

## Installeren op de POCO
1. **POCO → Bestanden (of Downloads)** → open `orderdesk-apk.zip` → tik `app-debug.apk`.
2. Android vraagt *Installeren uit onbekende bron toestaan* → **Toestaan** (alleen voor deze app-bron) → *Installeren*.
3. **POCO → Instellingen → Wachtwoorden & beveiliging** → zorg dat er een **vingerafdruk** (of gezicht) is ingesteld.

## Eerste keer openen
1. **POCO → Tailscale-app** → verbonden (zelfde account als de pc).
2. **App ⚓ Orderdesk** → vul het adres in: `https://<jouw-pc>.<tailnet>.ts.net`
   (pc-dashboard → Instellingen → Telefoon koppelen).
3. **Pc-dashboard → Instellingen → Telefoon koppelen** → koppelcode maken → **in de app** typen + pincode kiezen.
4. **App → ⚙️ Systeem → 🛡️ Beveiliging → 👆 Koppel duim/gezicht op dit toestel** → pincode + eenmalig de 6 cijfers
   uit je authenticator (of YubiKey) → vingerafdruk. Klaar.
5. Android vraagt om **meldingen** toe te staan → **Toestaan**.

## Telefoon kwijt?
Stuur `/kwijt` in Telegram (of op de pc: Instellingen → Telefoons → 📵). De app is dan ontkoppeld; de pc blijft werken.

## Bijwerken
Nieuwe zip van Orderdesk → map `android` opnieuw uploaden naar dezelfde GitHub-repo (zelfde stappen 3–6) →
nieuwe APK over de oude installeren. Je koppeling blijft bewaard.
