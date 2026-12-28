# Carte de Kairoseki

Filtre DNS local pour Android (VpnService qui ne route que le DNS). Kotlin + Jetpack Compose, minSdk 29.

## Où est quoi

| Sujet | Fichier | Repère |
|---|---|---|
| Réglages stockés (clés SharedPreferences « kairoseki ») | `data/Prefs.kt` | `object Prefs` |
| Résolveurs proposés | `data/Prefs.kt` | `enum class Upstream` |
| Listes de blocage (adresses, téléchargement, format) | `data/Blocklists.kt` | `val sources`, `parseLine` |
| Décision bloqué / autorisé | `data/Blocklists.kt` | `object Filter`, `isBlocked` |
| Journal et compteurs | `data/QueryLog.kt` | `object QueryLog` |
| Lecture / fabrication des paquets DNS | `vpn/DnsPacket.kt` | `parse`, `blockedAnswer`, `wrapResponse` |
| Envoi chiffré + cache + repli UDP | `vpn/Resolver.kt` | `resolve`, `doh` |
| Le « VPN » (démarrage, applis exclues, nom des applis) | `vpn/FilterVpnService.kt` | `openTunnel`, `handle`, `BootReceiver` |
| Alerte de coupure et vérification toutes les 15 min | `vpn/Watchdog.kt` | `Watchdog.check`, `WatchdogReceiver` |
| Traceurs cachés (CNAME) | `vpn/DnsPacket.kt` + `FilterVpnService.handle` | `cnameTargets` |
| Pause du filtrage | `data/Blocklists.kt` (`Filter.isPaused`), `ui/Screens.kt` | `PauseCard` |
| Sauvegarde des règles | `data/Backup.kt` | `export`, `import` |
| Bouton des réglages rapides | `vpn/ToggleTile.kt` | `class ToggleTile` |
| Écrans (accueil, journal, filtres, réglages) | `ui/Screens.kt` | `HomeScreen`, `LogScreen`, `FiltersScreen`, `SettingsScreen` |
| Guide « Comment faire » | `ui/Screens.kt` | `val GUIDE` |
| Mises à jour intégrées | `update/Updater.kt` | `API_URL` |
| Couleurs | `ui/Theme.kt` | `val Accent` |

## À chaque changement visible

- Guide intégré (`GUIDE`), README (Fonctions, Nouveautés), cette carte si un fichier bouge.

## Pièges connus

- Kairoseki s'exclut lui-même du VPN (`addDisallowedApplication(packageName)`) : sinon il ne pourrait pas joindre le résolveur ni télécharger les listes.
- Seule l'adresse 10.111.222.2/32 est routée : le reste du trafic ne passe jamais par l'appli.
- Les listes sont stockées en empreintes 64 bits triées (`filesDir/lists/*.block`) ; ne pas changer `DomainHash` sans retélécharger les listes.
- Ne jamais renommer une clé de `Prefs`.
- Le DNS privé « strict » d'Android et le « DNS sécurisé » des navigateurs contournent le filtre : l'accueil et le guide le signalent.
- Résolveur « Personnel » : `Upstream.PERSO` + `Prefs.customDoh`, adresse vérifiée par `normalizeDoh` (Prefs.kt), sauvegardée dans Backup.kt. Sert au double filtrage avec Cloudflare.
- Arrêt voulu = `ACTION_STOP` (pas d'alerte) ; tout autre arrêt avec `Prefs.wanted` vrai déclenche l'alerte.

## Compilation et publication

- GitHub Actions (`.github/workflows/build.yml`) : `main` compile et publie une version `v1.N` ; `test/**` compile sans publier.
- Signature fixe : `signing/kairoseki.p12`.

## Filtre DNS Cloudflare (sans appli)

- `cloudflare/sync_lists.py` + `.github/workflows/cloudflare.yml` : chaque lundi, charge 100 000 domaines (limite de l'offre gratuite) choisis par utilité parmi HaGeZi Contournements, HaGeZi Windows et Office (télémétrie), HaGeZi Pro mini, HaGeZi Light et le filtre AdGuard DNS dans les listes « Kairoseki NN » et met à jour les règles « Kairoseki pubs NN ».
- Secret requis : `CF_API_TOKEN` (jeton Cloudflare, Compte › Zero Trust › Modifier). Sans lui, le robot ne fait rien.
- Emplacement DNS « Thousand Labs - Mouhamed » : adresse DNS privé `o1rqi9h6el.cloudflare-gateway.com`. Historique coupé. Règle « Menaces » sur les catégories de sécurité gratuites.
- Les changements dans `cloudflare/` ne recompilent pas l'APK.
