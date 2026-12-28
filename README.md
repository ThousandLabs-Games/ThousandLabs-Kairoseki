# Kairoseki

Bloqueur de publicités, de pistage et de sites dangereux pour Android, qui filtre directement sur le téléphone. Une application **Thousand Labs**.

**Télécharger la dernière version : [Kairoseki.apk](https://github.com/ThousandLabs-Games/ThousandLabs-Kairoseki/releases/latest/download/Kairoseki.apk)**

Site officiel : https://thousandlabs.github.io

## Fonctions

- **Filtre DNS local** : chaque fois qu'une appli ou un site demande l'adresse d'un serveur, Kairoseki vérifie s'il s'agit d'une publicité, d'un traceur ou d'un site dangereux, et le bloque. Aucun serveur, aucun compte, aucune carte bancaire.
- **Listes reconnues** : filtre DNS AdGuard, HaGeZi Pro, HaGeZi Pop-ups (redirections forcées) et HaGeZi Menaces (arnaques, hameçonnage, malwares). Plus de 500 000 domaines, mis à jour chaque semaine.
- **Vos règles** : bloquer ou autoriser n'importe quel domaine ; elles passent avant les listes.
- **Journal en direct** : chaque requête, avec l'appli qui l'a faite ; un appui pour autoriser ou bloquer un domaine.
- **Résolveur chiffré** (DNS over HTTPS) : Quad9, Cloudflare, Mullvad ou Google. Votre opérateur ne voit plus les sites que vous ouvrez. Repli automatique si le résolveur ne répond pas, pour ne jamais rester sans Internet.
- **Applis exclues** : une appli bancaire ou capricieuse peut passer à côté du filtre.
- Bouton dans les réglages rapides, compatible « VPN permanent » d'Android, relance après redémarrage.
- **Alerte de coupure** : si le téléphone arrête la protection sans votre accord, Kairoseki tente de la relancer et vous prévient par une notification.
- **Traceurs cachés démasqués** : un traceur déguisé en sous-domaine du site visité (alias CNAME) est bloqué lui aussi.
- **Pause de 5 minutes ou 1 heure**, quand un site refuse de fonctionner, avec reprise automatique.
- **Classement du jour** : domaines les plus bloqués et applis qui en demandent le plus.
- **Sauvegarde** de vos règles et réglages dans un fichier.
- Guide « Comment faire » et mises à jour intégrés.

## Installation

1. Installez `Kairoseki.apk`, ouvrez-le et touchez le bouclier. Acceptez la demande « connexion VPN » d'Android.
2. Sur l'accueil, touchez **Autoriser en arrière-plan**. Sur un Tecno (HiOS), autorisez aussi le démarrage automatique dans Phone Master.
3. Paramètres d'Android › VPN › Kairoseki › activez **VPN permanent**.
4. Paramètres › Connexions › **DNS privé** : mettez « Désactivé » ou « Automatique » (une adresse comme AdGuard passerait avant Kairoseki).

## Limites

- Les publicités de YouTube, Instagram ou Facebook viennent des mêmes serveurs que le contenu : aucun filtre DNS ne peut les bloquer.
- Android n'accepte qu'un seul VPN à la fois (Kairoseki ou Privado VPN, par exemple).

## Vie privée

Rien n'est envoyé à Thousand Labs. Le journal reste en mémoire. Internet sert uniquement à joindre le résolveur choisi, à télécharger les listes et à vérifier les mises à jour.

## Nouveautés

- Résolveur personnel : branchez votre Cloudflare Zero Trust pour un double filtrage.
- Nouveau logo : le gisement de granite marin. Sécurité renforcée et blocage des contournements DNS.
- Alerte quand la protection est coupée, détection des traceurs cachés, pause, classement du jour, sauvegarde.
- Première version.
