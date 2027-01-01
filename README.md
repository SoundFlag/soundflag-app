<h1 align="center">SoundFlag</h1>

<p align="center"><strong>Les sons importants de la maison, signalés sur ton téléphone quand tu ne peux pas les entendre.</strong></p>

<p align="center">
  <img src="docs/alerte.png" width="23%" alt="Alerte en plein écran : une cloche, le mot Sonnette, la pièce, l'heure et un grand bouton « J'ai vu »">
  <img src="docs/accueil.png" width="23%" alt="Accueil : qui écoute, et derniers sons entendus">
  <img src="docs/reglages.png" width="23%" alt="Réglages : flash, sonnerie et choix pour chaque son">
  <img src="docs/accueil-nuit.png" width="23%" alt="Le même accueil en mode sombre">
</p>

> **English:** SoundFlag tells deaf and hard-of-hearing people when an important sound is heard at home (doorbell, alarm, baby…). The phone listens with its own microphone, entirely offline, then vibrates and flashes until they tap the button. Phones can also alert each other through your own server. No Google services, no ads, no tracking. The app is in French for now.

SoundFlag s'adresse aux personnes sourdes ou malentendantes, surtout quand elles ne portent pas leur appareil ou leur implant. Le téléphone écoute la pièce, reconnaît les sons et prévient : vibration, flash et plein écran, **jusqu'à ce qu'on appuie sur « J'ai vu »**.

Il marche **seul**, sans serveur, sans boîtier et sans internet.

> [!WARNING]
> **SoundFlag ne remplace pas un détecteur de fumée certifié pour personnes sourdes ou malentendantes.** Une panne de courant, d'internet ou de téléphone peut empêcher une alerte d'arriver.

> [!NOTE]
> Première version, encore en essai. Le serveur et le boîtier, tous deux facultatifs, ne sont pas encore publiés.

## Deux façons de l'utiliser

| | Ce téléphone seul | Avec un serveur (facultatif) |
|---|---|---|
| Qui écoute | Ce téléphone | Les téléphones et les boîtiers de ton choix |
| Qui est prévenu | Ce téléphone | Tous les téléphones et boîtiers de la maison |
| Internet | Inutile | Pour prévenir les autres |
| Micro du téléphone | Oui | Facultatif |

Relié à un serveur, un téléphone qui écoute **prévient aussi les autres** : utile quand plusieurs personnes malentendantes vivent ensemble. Cela se coupe dans « Qui écoute ? ».

Le téléphone qui écoute doit être posé dans la pièce, branché si possible. Il entend mal dans une poche, et pas pendant un appel. Pour la maison, un boîtier toujours branché est prévu.

## Ce qu'elle fait

- **Sept sons** : alarme, sonnette, coups à la porte, bébé, verre cassé, téléphone, chien. Chacun a sa couleur et sa vibration.
- **Sa propre sonnerie**, avec une version plus pressante pour l'alarme. On peut la couper.
- **Un choix pour chaque son** : alerte continue, simple notification ou rien. L'alarme ne peut pas être coupée.
- **La nuit** : aux heures choisies, seuls les sons que tu as gardés préviennent. L'alarme prévient toujours.
- **Qui écoute ?** : ce téléphone, les autres, les boîtiers. Tu choisis lesquels, et quels sons ce téléphone reconnaît.
- **Une notification permanente** dit qui écoute, et prévient si personne n'écoute ou si aucun serveur n'est relié.
- **Un rappel régulier** tant que le micro écoute : toutes les 1, 2 ou 4 heures, ou jamais.
- **Plusieurs téléphones**, avec un serveur : « J'ai vu » arrête aussi les autres, si tu es au même endroit que le son.
- **Maison ou dehors** : loin de la maison, un son ordinaire arrive en simple notification. Une alarme sonne toujours. Dans le doute, l'alerte est complète.
- **Ajouter un téléphone** : un QR code sur un téléphone déjà relié, puis un accord sur la page de gestion.
- **Pas de silence trompeur** : l'appli prévient si le micro, un appareil ou le serveur ne répond plus.
- **Lisible** : gros textes, contrastes forts, mode sombre, et l'appli suit la taille de texte du téléphone.

## Installer

Il faut Android 10 ou plus récent. L'appli marche aussi sans services Google, par exemple sur /e/OS.

1. Télécharge le fichier `.apk` de la [dernière version](https://github.com/soundflag/soundflag-app/releases/latest) et ouvre-le sur le téléphone.
2. Choisis **Utiliser ce téléphone**. Si tu as un serveur SoundFlag : **Relier à un serveur**, puis l'adresse et le code donnés par sa page de gestion. Si un téléphone est déjà relié, scanne plutôt son QR code : **Réglages**, **Ajouter un téléphone**.
3. Accepte les autorisations demandées, puis appuie sur **Faire un essai**.

Après un redémarrage du téléphone, ouvre l'appli une fois : Android ne lui rend le micro qu'à ce moment-là. Une notification le rappelle.

<details>
<summary>Vérifier que le fichier vient bien de nous</summary>

Empreinte SHA-256 du certificat de signature, à comparer avec `apksigner verify --print-certs` :

```
3267f73d2817c1883914bb857d3de026c238783ec47fc68c975ef7620de54b8c
```
</details>

## Vie privée

- Aucune publicité, aucun suivi.
- **Le micro ne sert que si tu le demandes**, et tu peux le couper à tout moment.
- **Le son ne quitte jamais le téléphone.** Il est analysé sur place, environ une seconde à la fois, puis oublié. Rien n'est enregistré.
- Sans serveur, l'appli n'envoie rien du tout. Avec un serveur, elle lui envoie le nom du téléphone, le nom du son reconnu (« Sonnette »), l'état de l'écoute, tes « J'ai vu », et si tu es en Wi-Fi ou en réseau mobile. Jamais de son, jamais de position. Pour savoir si tu es à la maison, le serveur compare les connexions internet des téléphones, sans les enregistrer.
- Elle ne parle qu'au serveur que tu as choisi. Aucune adresse n'est fournie par défaut.

| Autorisation | Pourquoi |
|---|---|
| Micro | Reconnaître les sons, seulement si tu l'as activé |
| Notifications et plein écran | Montrer l'alerte, même téléphone verrouillé |
| Vibration | Prévenir sans le son |
| Activité en arrière-plan, sans économie de batterie | Écouter et recevoir une alerte quand le téléphone dort |
| Démarrage du téléphone | Se reconnecter, ou rappeler d'ouvrir l'appli |
| Réseau | Joindre ton serveur, si tu en as un |

## Construire

Il faut Java 21, Gradle 9.9 et le kit Android 36.

```sh
gradle assembleDebug testDebugUnitTest lintDebug
```

L'appli est écrite en Java. Sa seule dépendance est LiteRT, le moteur qui fait tourner le modèle de reconnaissance. Les essais font tourner les écrans et une alerte complète dans un Android simulé.

## Un problème, une idée ?

Ouvre un [ticket](https://github.com/soundflag/soundflag-app/issues) avec le modèle du téléphone et la version d'Android. N'y mets jamais l'adresse de ton serveur ni un code.

## Licence

Code ouvert, usage non commercial : [PolyForm Noncommercial 1.0.0](LICENSE.md). Tu peux l'utiliser, le modifier et le partager en gardant la licence et la mention de [NOTICE.md](NOTICE.md). La vente et l'usage commercial sont interdits.

La reconnaissance des sons vient de **YAMNet** et de **LiteRT**, de Google, sous licence Apache 2.0. Ils gardent leur licence, qui n'est pas limitée par la nôtre. La liste complète et tous les textes sont dans [licences.txt](app/src/main/assets/licences.txt), et dans l'appli : Réglages, « Licences ». SoundFlag n'est ni fait, ni soutenu par Google.
