<div align="center">

# 💬 Murmure

### Talkie-walkie privé — un appui, et vous vous parlez.

Parlez à vos proches à distance, en direct, d'une simple pression sur un bouton.
Pas de numéro à composer : votre voix sort tout de suite chez votre proche, qui répond d'un geste.

![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Firebase](https://img.shields.io/badge/Firebase-Auth%20%7C%20Firestore%20%7C%20FCM-FFCA28?logo=firebase&logoColor=black)
![WebRTC](https://img.shields.io/badge/WebRTC-Voix%20temps%20r%C3%A9el-333333?logo=webrtc&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26%20(Android%208.0)-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/Licence-Privée-lightgrey)

</div>

---

## ✨ Fonctionnalités

- 🔐 **Connexion Google** en un geste (Firebase Auth + Credential Manager)
- 🏷️ **Pseudo unique**, garanti par le serveur, et **ajout d'amis** réciproque par pseudo
- 🔒 **Profils visibles de sa bande seulement** (voir `transition()` dans [`firestore.rules`](firestore.rules))
- 🎙️ **Mains libres** : la voix de l'appelant s'entend aussitôt ; « Répondre » ouvre l'autre micro, sans rien maintenir
- 📞 **Appels entrants** en plein écran, même téléphone verrouillé (bandeau Répondre/Refuser s'il est utilisé)
- 📼 **Messages en cas d'absence** : sans réponse, ce qui a été dit arrive en texte et en audio
- 📡 **Recherche sur le même Wi-Fi** pour inviter sans échanger de pseudo
- 🟢 **Présence** : qui est joignable en ce moment (signal toutes les 5 minutes)
- 🕘 **Historique** des appels (sortants, entrants, manqués, durée)
- 🎨 **Interface Material 3**, thèmes clair et sombre selon le téléphone ou au choix

> **Respect de la vie privée by design** : le micro ne s'active que pendant
> un appel que vous avez passé (dès la recherche du signal, pour garder votre message si personne ne répond), ou après avoir touché « Répondre » (indicateur micro Android visible). Chaque
> personne installe l'app sur son propre téléphone et parle en connaissance de cause.

---

## 📱 Aperçu

| Connexion | Pseudo | Mes proches | Appel |
|:---:|:---:|:---:|:---:|
| _capture_ | _capture_ | _capture_ | _capture_ |

> _Remplacez par vos captures d'écran une fois l'app lancée._

---

## 🏗️ Architecture

```
┌──────────────┐    offre / réponse / ICE     ┌──────────────┐
│  Téléphone A │ ───────────────────────────▶ │  Téléphone B │
│   (appelant) │     via Firestore (signal)   │   (appelé)   │
└──────┬───────┘                              └──────┬───────┘
       │                                             │
       │          flux audio direct (WebRTC)         │
       └─────────────────────────────────────────────┘
                 (STUN / TURN pour traverser le NAT)

Firebase ── Auth (Google) ── Firestore (profils, amis, signal, historique)
         └─ Cloud Messaging (réveil appel entrant) ◀── Cloud Function
```

- **Signalisation** : Firestore sert de boîte aux lettres pour l'échange SDP/ICE.
- **Média** : le son transite en **pair-à-pair** via WebRTC (faible latence).
- **Réveil** : une Cloud Function envoie un push FCM à la création d'un appel.

---

## 🛠️ Stack technique

| Domaine | Technologie |
|---|---|
| Langage | **Kotlin 2.1** |
| UI | **Jetpack Compose** + **Material 3** |
| Architecture | MVVM (ViewModel + StateFlow) |
| Authentification | Firebase Auth + **Credential Manager** (Google) |
| Base de données | **Cloud Firestore** |
| Voix temps réel | **WebRTC** (`io.getstream:stream-webrtc-android`) |
| Arrière-plan | Foreground Service (`microphone`, `mediaPlayback`, `specialUse`) |
| Transcription | Moteur vocal du téléphone (Android 13+), rien n'est envoyé à un service tiers |
| Push | **Firebase Cloud Messaging** + Cloud Function (à déployer) |
| Build | Gradle 8.11 · AGP 8.7 · minSdk 26 / targetSdk 35 |

---

## 🚀 Démarrage rapide

### Prérequis
- [Android Studio](https://developer.android.com/studio) (dernière version)
- Un projet [Firebase](https://console.firebase.google.com) (gratuit)
- Un téléphone Android 8.0+ (ou un émulateur avec micro)

### 1. Cloner & ouvrir
```bash
git clone <votre-repo> murmure
```
Ouvrez le dossier dans Android Studio et laissez Gradle synchroniser.

### 2. Configurer Firebase

<details>
<summary><b>▶ Étapes détaillées (cliquez pour déplier)</b></summary>

1. **Créer le projet** sur [console.firebase.google.com](https://console.firebase.google.com).
2. **Authentication → Sign-in method →** activer **Google** (+ e-mail d'assistance).
3. **Firestore Database → Create** (mode production), puis onglet **Rules** :
   collez le contenu de [`firestore.rules`](firestore.rules) → **Publish**.
4. **Project settings → Your apps → Android** :
   - Package : `com.alex.murmure`
   - **SHA-1** du certificat debug :
     ```bash
     ./gradlew signingReport   # copiez la ligne SHA1 du variant debug
     ```
   - Téléchargez **`google-services.json`** dans le dossier [`app/`](app/).
5. Copiez le **Web client ID** (OAuth client `client_type: 3` de
   `google-services.json`) dans
   [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml)
   → `default_web_client_id`.

</details>

### 3. Lancer
Branchez le téléphone (débogage USB) ou l'émulateur, puis **Run** ▶ dans Android Studio.
Tester l'ajout d'amis et la voix nécessite **deux comptes / deux appareils**.

---

## ⬆️ Mises à jour à distance

Les versions sont distribuées par **Firebase App Distribution** (gratuit) : l'APK reste
privé, seules les personnes invitées peuvent l'installer.

**Une seule fois :**

1. Console Firebase → **App Distribution** → *Commencer*, puis créer un groupe `amis`
   avec les adresses e-mail des personnes à inviter.
2. Google Cloud Console (même projet) → activer **Firebase App Testers API**.
3. Sur le PC : `npx firebase-tools login`.

**À chaque nouvelle version :**

```powershell
.\publier.ps1 0.3.0 "Ce qui change"
```

Le numéro interne suit la version : `0.13.0` donne `1300`, `0.13.1` donne `1301`.

Chaque personne invitée reçoit un e-mail, et un bandeau apparaît en direct
en haut de l'app tant que la nouvelle version n'est pas installée.
Elle ouvre la page de téléchargement dans le navigateur.
Android demande toujours une confirmation avant d'installer.

> Les APK sont signés avec `~/.android/debug.keystore`. Sauvegardez ce fichier :
> sans lui, les téléphones refuseront les mises à jour suivantes.

---

## 🔊 La voix en direct

Dès l'appel, la voix de l'appelant sort du téléphone du proche, sans action de sa part
(réservé aux personnes de sa liste). Son propre micro reste éteint jusqu'à ce qu'il touche
**« Répondre »** ; les deux micros restent ensuite ouverts jusqu'à **« Terminer »**.

> ⚠️ **TURN requis entre réseaux différents** (ex. 4G ↔ Wi-Fi). Renseignez `turn.host`,
> `turn.user` et `turn.password` dans `local.properties`, qui n'est jamais envoyé sur GitHub.

**Sans réponse**, la voix de l'appelant devient un message : le son dans `messageAudio`, le
texte dans `messages`. Seul le destinataire peut les lire. Rien n'est laissé s'il a répondu ou
coupé lui-même.

---

## 🔔 Notifications push (appel reçu app fermée)

> **Pas encore déployée** : tant qu'elle ne l'est pas, l'app doit tourner en arrière-plan pour
> recevoir un appel.

Une Cloud Function ([`functions/index.js`](functions/index.js)) envoie un push FCM
dès qu'un appel est créé dans Firestore.

```bash
npm install -g firebase-tools && firebase login
cd functions && npm install
firebase deploy --only functions
```

> Les Cloud Functions requièrent le plan **Blaze** (gratuit en pratique pour un usage
> personnel ; FCM lui-même est 100 % gratuit).

---

## 🗂️ Structure du projet

```
app/src/main/java/com/alex/murmure/
├── MainActivity.kt            Aiguillage selon l'état de connexion
├── auth/                      Connexion Google + états d'authentification
│   ├── GoogleAuthClient.kt
│   └── AuthViewModel.kt
├── data/                      Modèles + accès Firestore
│   ├── UserProfile.kt · CallRecord.kt
│   ├── UserRepository.kt      Profil, bande, invitations
│   └── MessageRepository.kt   Messages laissés sans réponse
├── call/                      Cœur temps réel
│   ├── SignalingClient.kt     Échange SDP/ICE via Firestore
│   ├── WebRtcManager.kt       Connexion audio pair-à-pair
│   ├── CallManager.kt         Orchestration des appels (singleton)
│   ├── VoiceRecorder.kt · EarlyMic.kt · Transcriber.kt   Message laissé et son texte
│   ├── CallService.kt         Service de premier plan
│   ├── MurmureMessagingService.kt   Réception FCM
│   └── Notifications.kt
└── ui/
    ├── theme/                 Couleurs, typo, Material 3
    └── screens/               SignIn · Pseudo · Home (Friends, Messages, History) · Search · Call
functions/                     Cloud Function FCM (Node 20)
firestore.rules                Règles de sécurité Firestore
```

---

## 🧭 Roadmap

- [x] Connexion Google, pseudo, amis
- [x] Voix en direct (push-to-talk, WebRTC)
- [x] Service arrière-plan + appels entrants
- [x] Présence, historique
- [x] Serveur TURN (voix fiable sur tous réseaux)
- [x] Messages en cas d'absence, avec transcription
- [ ] Déployer le réveil push (app fermée)
- [ ] Salons de groupe (plus de 2 participants)
- [ ] Chiffrement de bout en bout renforcé (DTLS-SRTP déjà actif via WebRTC)

---

## ⚠️ Limitations connues

| Sujet | Détail |
|---|---|
| **Transcription** | Android 13 minimum sur l'un des deux téléphones |
| **Cloud Functions** | Plan Blaze requis pour le réveil « app tuée » |
| **Xiaomi / HyperOS** | Activer *Démarrage auto* + batterie sans restriction pour l'arrière-plan |

---

## 📄 Licence

Projet personnel — tous droits réservés. Usage privé.

<div align="center">

**Fait avec ❤️ pour rester proche, à distance.**

</div>
