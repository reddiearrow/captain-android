# Captain Android-apps
Bouwt de apk van Captain Orderdesk (orderdesk/) en Captain Compliance (was Captain Inspection; inspectie/) via GitHub Actions.


## Versies (5-12-2026)
| Map | App | Versie | versionCode |
|---|---|---|---|
| `orderdesk/` | Captain (Orderdesk) | 3.57.4 | 29 |
| `inspectie/` | Captain Compliance | 0.8.0 | 16 |
| `orderdesk-starter/` | Orderdesk (eigen icoon; opent het Orderdesk-dashboard in de Captain-app) | 1.0.0 | 1 |

Openbare repo: er staan geen sleutels, wachtwoorden, adressen of saldi in. De ondertekensleutel komt alleen uit de vier repository-secrets.
Het eigen Tailscale-adres is in voorbeeldteksten vervangen door `jouw-pc.jouw-tailnet.ts.net`.
Zet de optionele secret `CAPTAIN_PC_ADRES` (de Tailscale-naam van je pc), dan vult de bouw het adres vooraf in. Zonder die secret vraagt de app het adres bij de eerste keer openen.
