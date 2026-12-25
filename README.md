# SOS Plus — Application Android

Application Android native (Kotlin + WebView) qui affiche la plateforme SOS Plus
existante : **https://sosplus.freebuff.site**.

Elle ne crée ni deuxième plateforme ni nouvelle base de données. La base, les API,
l’authentification, les rôles et les fonctionnalités existants sont conservés.

- **Nom** : SOS Plus
- **Package** : `com.sosplus.app`
- **Version** : 1.0.0 (versionCode 1)
- **Android minimum** : 7.0 (API 24)
- **Android cible** : 15 (API 35)

---

## Fonctionnalités

- **Splash Screen 100 % natif** (indépendant du chargement WebView) : logo SOS Plus,
  animation d’ouverture, fond blanc et couleurs de la marque.
- **Guide utilisateur natif** au premier lancement : services (dépannage,
  remorquage, batterie, pneus, assistance routière), illustrations, bouton
  « Commencer ». Consultable à nouveau depuis les paramètres.
- **Premier écran après le splash** : `/auth` (connexion / inscription) de la
  plateforme. La page d’accueil publique n’est jamais le premier écran.
- **Connexion et rôles** : le formulaire existant est utilisé tel quel. Après
  authentification, la plateforme redirige vers l’espace du profil connecté
  (conducteur `/dashboard`, dépanneur `/partner` ou `/partenaire/attente`,
  team, administrateur `/admin`). La session WebView est conservée.
- **Navigation** : aucune Bottom Navigation Bar native, aucune deuxième barre.
  La navigation web existante est conservée et optimisée pour mobile.
- **Intégration Android** : bouton Retour, GPS, caméra et galerie, téléchargements
  PDF, appels téléphoniques (`tel:`), liens externes (Custom Tabs), e-mails et
  autres schémas, notifications.
- **Connexion Internet** : écran natif « Connexion Internet perdue » avec bouton
  « Réessayer » ; rechargement automatique au retour du réseau ; session
  préservée.
- **Design** : Material Design 3, icône SOS Plus personnalisée, barres système
  accordées au thème clair / sombre de la page.
- Aucune modification du site web n’est nécessaire.

---

## Prérequis

- **Android Studio** (Ladybug ou version plus récente), ou
- **JDK 17** + **Android SDK** (Platform 35, Build-Tools 35.0.0), avec la variable
  `ANDROID_HOME` définie (ou `sdk.dir` dans `local.properties`).

Le projet utilise Gradle 8.7 et le Android Gradle Plugin 8.5.2. Android Studio
télécharge Gradle automatiquement. En ligne de commande, installer Gradle 8.7
(ou lancer `gradle wrapper --gradle-version 8.7` pour générer le wrapper).

---

## Compilation

Depuis le dossier du projet :

```bash
# APK de test
gradle assembleDebug

# APK de production signé
gradle assembleRelease

# AAB de production signé (Google Play)
gradle bundleRelease
```

Avec le wrapper généré (`gradle wrapper --gradle-version 8.7`), remplacer
`gradle` par `./gradlew` (`gradlew.bat` sous Windows).

Fichiers produits :

| Version | Chemin |
| --- | --- |
| APK debug | `app/build/outputs/apk/debug/app-debug.apk` |
| APK release signé | `app/build/outputs/apk/release/app-release.apk` |
| AAB release signé | `app/build/outputs/bundle/release/app-release.aab` |

Installation directe sur un téléphone :

```bash
adb install app/build/outputs/apk/release/app-release.apk
```

---

## Signature release

Le keystore et les mots de passe **ne sont pas dans le dépôt** (voir `.gitignore`).

1. Créer une clé de signature :

   ```bash
   mkdir -p keystore
   keytool -genkeypair -v -keystore keystore/sosplus-release.jks \
     -alias sosplus -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Créer `keystore.properties` à la racine du projet Android :

   ```properties
   storeFile=keystore/sosplus-release.jks
   storePassword=MOT_DE_PASSE
   keyAlias=sosplus
   keyPassword=MOT_DE_PASSE
   ```

3. Lancer `gradle assembleRelease bundleRelease` (ou `./gradlew ...` si le wrapper
   est généré).

Sans `keystore.properties`, la version release n’est pas signée. Conserver le
keystore et les mots de passe en lieu sûr : la même clé est obligatoire pour
publier des mises à jour sur Google Play.

Vérifier la signature d’un APK :

```bash
apksigner verify --verbose app/build/outputs/apk/release/app-release.apk
```

Clé de signature de production (à conserver pour toutes les mises à jour) :

- **Alias** : `sosplus`
- **Titulaire** : `CN=SOS Plus, OU=Mobile, O=SOS Plus, L=Tunis, C=TN`
- **Algorithme** : RSA 2048 bits, SHA256withRSA
- **Empreinte SHA-256 du certificat** :
  `8A:A0:D6:63:AE:F1:73:19:29:77:DC:B1:B1:06:53:0A:65:3F:9B:D8:64:4A:8C:7F:E0:26:80:6F:39:95:81:A3`
- **Empreinte SHA-1** :
  `BA:46:C2:D0:D5:32:D4:3D:59:6A:15:97:F8:E6:3C:B8:17:86:9C:84`

---

## Automatisation GitHub Actions

Le workflow `.github/workflows/android-release.yml` compile, signe, vérifie et
publie l’APK et l’AAB à chaque `push` sur `main`, sur un tag `v*` ou via
`workflow_dispatch`.

Secrets à définir dans le dépôt (Settings → Secrets and variables → Actions) :

| Secret | Contenu |
| --- | --- |
| `SOS_PLUS_KEYSTORE_BASE64` | Fichier `sosplus-release.jks` encodé en base64 (`base64 -w0`) |
| `SOS_PLUS_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `SOS_PLUS_KEY_PASSWORD` | Mot de passe de la clé |
| `SOS_PLUS_KEY_ALIAS` | `sosplus` |

Le workflow :

1. restaure le keystore et écrit `keystore.properties` à partir des secrets ;
2. compile `assembleRelease` et `bundleRelease` ;
3. vérifie les signatures (`apksigner verify`, `jarsigner -verify`) ;
4. contrôle que l’APK n’est pas une version debug ;
5. archive les fichiers et leurs sommes SHA-256 (`sos-plus-release.apk`,
   `sos-plus-release.aab`, `SHA256SUMS.txt`) ;
6. publie une GitHub Release avec les deux fichiers téléchargeables.

Les mots de passe et le keystore ne sont jamais dans le dépôt.

---

## Notifications Push (Firebase Cloud Messaging)

Le service de réception est déjà dans le code
(`notifications/SosFirebaseMessagingService.kt`, canal « Alertes SOS Plus »).
Pour activer les Push à distance :

1. Créer un projet Firebase et y ajouter l’application Android
   `com.sosplus.app`.
2. Télécharger `google-services.json` et le placer dans `app/`.
3. Reconstruire l’application. Le plugin Google Services est appliqué
   automatiquement dès que ce fichier est présent.

Sans `google-services.json`, l’application compile et fonctionne normalement.
Les notifications natives des nouvelles notifications de la plateforme (compteur
non lu de la cloche) restent actives, ainsi que le canal Android.

---

## Utilisation

- **Premier lancement** : Splash animé → guide utilisateur → « Commencer » →
  page de connexion / inscription (`/auth`).
- **Lancements suivants** : Splash court → page de connexion / inscription.
  La session est conservée dans la WebView.
- **Rouvrir le guide ou les paramètres** :
  - appui long sur l’icône SOS Plus de l’écran d’accueil → « Revoir le guide »
    ou « Paramètres » (raccourcis Android natifs) ;
  - ou dans l’application : maintenir **trois doigts** sur l’écran environ
    0,7 seconde pour ouvrir le menu de l’application (Revoir le guide,
    Paramètres, Recharger la page).
- **Paramètres** : revoir le guide utilisateur, localisation GPS, notifications,
  autorisations Android, vider le cache de navigation (session conservée),
  ouvrir le site, version de l’application.

Les autorisations (localisation, caméra, notifications) sont demandées au moment
où la fonction correspondante est utilisée, ou depuis les paramètres.

---

## Comportement réseau et erreurs

- Écran natif « Connexion Internet perdue » avec « Réessayer ».
- Rechargement automatique dès que la connexion revient.
- Les pages d’erreur techniques de la WebView ne sont jamais montrées.
- Les messages d’erreur techniques (Convex, exceptions JavaScript, erreurs
  réseau brutes) sont remplacés par un message clair dans les alertes et toasts.
- Aucun effacement des données de session lors d’une coupure réseau.

---

## Sécurité

- HTTPS uniquement (`usesCleartextTraffic="false"`, configuration réseau
  stricte) ; les erreurs de certificat sont bloquées.
- Fichiers sensibles ignorés par Git : `keystore.properties`, `keystore/`,
  `*.jks`, `google-services.json`, `local.properties`.
- Le pont JavaScript → Android (`WebAppBridge`) n’expose que quatre actions :
  couleur du thème, compteur de notifications, enregistrement d’un fichier
  téléchargé et signalement d’un échec de téléchargement.

---

## Structure du projet

```
.github/workflows/
└── android-release.yml            # compilation, signature, vérification, GitHub Release
app/src/main/
├── AndroidManifest.xml
├── java/com/sosplus/app/
│   ├── SplashActivity.kt          # splash natif animé
│   ├── GuideActivity.kt           # guide utilisateur (services + étapes)
│   ├── MainActivity.kt            # WebView, réseau, permissions, caméra, menu
│   ├── WebDownloads.kt            # téléchargements PDF et fichiers (DownloadManager, blob)
│   ├── WebScripts.kt              # scripts injectés (thème, notifications, erreurs)
│   ├── SettingsActivity.kt        # paramètres de l’application
│   ├── WebAppBridge.kt            # pont JavaScript → Android
│   ├── SosApplication.kt          # canaux de notification, Push
│   ├── notifications/             # notifications locales + Firebase Messaging
│   └── util/AppPrefs.kt           # préférences locales
└── res/
    ├── layout/                    # écrans Material Design 3
    ├── drawable/                  # icônes vectorielles, formes
    ├── drawable-nodpi/            # illustrations du guide
    ├── mipmap-*/                  # icônes de lanceur
    ├── values/                    # couleurs, thèmes, textes (français)
    └── xml/                       # raccourcis, FileProvider, réseau, sauvegarde
```

La page de départ est `MainActivity.START_URL` :
`https://sosplus.freebuff.site/auth`.

---

## Releases officielles

Les fichiers livrés sont générés dans `releases/` (hors dépôt) :

- `releases/sos-plus-release.apk` — APK release signé, installation directe.
- `releases/sos-plus-release.aab` — Android App Bundle signé pour Google Play.

Chaque GitHub Release reprend ces deux fichiers sous les mêmes noms.

---

## Points à vérifier sur un téléphone réel

La compilation et la signature ont été vérifiées. Les parcours qui dépendent d’un
appareil n’ont pas pu être exécutés ici (pas d’émulateur) :

- affichage réel de la page de connexion dans la WebView et connexion avec un
  compte de chaque rôle ;
- demande et utilisation du GPS, de la caméra et de la galerie ;
- téléchargement du PDF de convention et ouverture depuis la notification ;
- appel téléphonique (`tel:`), liens externes ;
- coupure / retour du réseau ;
- notifications Push (nécessite un projet Firebase et `google-services.json`).
