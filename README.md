<h1 align="center">SoundFlag</h1>

<p align="center"><strong>Les sons importants de la maison, signalés sur ton téléphone quand tu ne peux pas les entendre.</strong></p>

<p align="center">
  <img src="docs/alerte.png" width="23%" alt="Alerte en plein écran : une cloche, le mot Sonnette, la pièce, l'heure et un grand bouton « J'ai vu »">
  <img src="docs/accueil.png" width="23%" alt="Accueil : relié au serveur, état des boîtiers et derniers sons entendus">
  <img src="docs/reglages.png" width="23%" alt="Réglages : flash, sonnerie et choix pour chaque son">
  <img src="docs/accueil-nuit.png" width="23%" alt="Le même accueil en mode sombre">
</p>

> **English:** SoundFlag tells deaf and hard-of-hearing people when an important sound is heard at home (doorbell, alarm, baby…). The phone vibrates and flashes until they tap the button. No Google services, no ads, no tracking. The app is in French for now.

SoundFlag s'adresse aux personnes sourdes ou malentendantes, surtout quand elles ne portent pas leur appareil ou leur implant. Un petit boîtier écoute la maison, reconnaît les sons, et l'appli prévient : vibration, flash et plein écran, **jusqu'à ce qu'on appuie sur « J'ai vu »**.

> [!WARNING]
> **SoundFlag ne remplace pas un détecteur de fumée certifié pour personnes sourdes ou malentendantes.** Une panne de courant, d'internet ou de téléphone peut empêcher une alerte d'arriver.

> [!NOTE]
> Première version, encore en essai. L'appli a besoin d'un serveur et d'un boîtier SoundFlag, qui ne sont pas encore publiés.

## Ce qu'elle fait

- **Sept sons** : alarme, sonnette, coups à la porte, bébé, verre cassé, téléphone, chien. Chacun a sa couleur et sa vibration.
- **Sa propre sonnerie**, avec une version plus pressante pour l'alarme. On peut la couper.
- **Un choix pour chaque son** : alerte continue, simple notification ou rien. L'alarme ne peut pas être coupée.
- **La nuit** : aux heures choisies, seuls les sons que tu as gardés préviennent. L'alarme prévient toujours.
- **Plusieurs téléphones** : « J'ai vu » sur l'un arrête l'alerte sur tous les autres.
- **Pas de silence trompeur** : l'appli prévient si le boîtier ou le serveur ne répond plus.
- **Lisible** : gros textes, contrastes forts, mode sombre, et l'appli suit la taille de texte du téléphone.

## Installer

Il faut Android 10 ou plus récent. L'appli marche aussi sans services Google, par exemple sur /e/OS.

1. Télécharge le fichier `.apk` de la [dernière version](https://github.com/soundflag/soundflag-app/releases/latest) et ouvre-le sur le téléphone.
2. Tape l'adresse de ton serveur, puis le code donné par sa page de gestion (« Ajouter un téléphone »).
3. Accepte les autorisations demandées, puis appuie sur **Faire un essai**.

<details>
<summary>Vérifier que le fichier vient bien de nous</summary>

Empreinte SHA-256 du certificat de signature, à comparer avec `apksigner verify --print-certs` :

```
3267f73d2817c1883914bb857d3de026c238783ec47fc68c975ef7620de54b8c
```
</details>

## Vie privée

- Aucune publicité, aucun suivi, aucune bibliothèque extérieure.
- **L'appli n'utilise pas le micro du téléphone.** C'est le boîtier qui écoute, et il n'enregistre ni n'envoie aucun son.
- Elle ne parle qu'au serveur que tu as choisi. Aucune adresse n'est fournie par défaut.

| Autorisation | Pourquoi |
|---|---|
| Notifications et plein écran | Montrer l'alerte, même téléphone verrouillé |
| Vibration | Prévenir sans le son |
| Activité en arrière-plan, sans économie de batterie | Recevoir une alerte quand le téléphone dort |
| Démarrage du téléphone | Reprendre l'écoute après un redémarrage |
| Réseau | Joindre ton serveur |

## Construire

Il faut Java 21, Gradle 9.9 et le kit Android 36.

```sh
gradle assembleDebug testDebugUnitTest lintDebug
```

L'appli est écrite en Java, sans dépendance. Les essais font tourner les écrans et une alerte complète dans un Android simulé.

## Un problème, une idée ?

Ouvre un [ticket](https://github.com/soundflag/soundflag-app/issues) avec le modèle du téléphone et la version d'Android. N'y mets jamais l'adresse de ton serveur ni un code.

## Licence

Code ouvert, usage non commercial : [PolyForm Noncommercial 1.0.0](LICENSE.md). Tu peux l'utiliser, le modifier et le partager en gardant la licence et la mention de [NOTICE.md](NOTICE.md). La vente et l'usage commercial sont interdits.
