<h1 align="center">SoundFlag</h1>

<p align="center"><strong>Les sons importants de la maison, signalés sur ton téléphone quand tu ne peux pas les entendre.</strong></p>

<p align="center">
  <img src="docs/alerte.png" width="23%" alt="Alerte en plein écran : une cloche, le mot Sonnette, la pièce, l'heure et un grand bouton « J'ai vu »">
  <img src="docs/accueil.png" width="23%" alt="Accueil : qui écoute, et derniers sons entendus">
  <img src="docs/reglages.png" width="23%" alt="Réglages : flash, sonnerie et choix pour chaque son">
  <img src="docs/accueil-nuit.png" width="23%" alt="Le même accueil en mode sombre">
</p>

> **English:** SoundFlag tells deaf and hard-of-hearing people when an important sound is heard at home (doorbell, alarm, baby…). The phone listens with its own microphone, entirely offline, then vibrates and flashes until they tap the button. Phones can also alert each other through an optional [home box](https://github.com/SoundFlag/soundflag-box) (Raspberry Pi). No Google services, no ads, no tracking. The app is in French for now.

SoundFlag s'adresse aux personnes sourdes ou malentendantes, surtout quand elles ne portent pas leur appareil ou leur implant. Le téléphone écoute la pièce, reconnaît les sons et prévient : vibration, flash et plein écran, **jusqu'à ce qu'on appuie sur « J'ai vu »**.

Il marche **seul**, sans boîtier et sans internet. Pour prévenir plusieurs téléphones, ajoute le petit boîtier : **[installer le boîtier](https://github.com/SoundFlag/soundflag-box#readme)**.

> [!WARNING]
> **SoundFlag ne remplace pas un détecteur de fumée certifié pour personnes sourdes ou malentendantes.** Une panne de courant, d'internet ou de téléphone peut empêcher une alerte d'arriver.

> [!NOTE]
> Encore en essai.

## Deux façons de l'utiliser

| | Ce téléphone seul | Avec un boîtier (facultatif) |
|---|---|---|
| Qui écoute | Ce téléphone | Les téléphones de ton choix, et le boîtier s'il a un micro |
| Qui est prévenu | Ce téléphone | Tous les téléphones de la maison |
| Internet | Inutile | Inutile à la maison |
| Ce qu'il faut | Rien de plus | Un Raspberry Pi Zero 2 W et une carte microSD |

Le téléphone qui écoute doit être posé dans la pièce, branché si possible. Il entend mal dans une poche, et pas pendant un appel.

### Ajouter un boîtier

Il relie les téléphones de la maison : l'un écoute, tous sont prévenus. Utile aussi quand plusieurs personnes malentendantes vivent ensemble.

Tout est expliqué pas à pas dans le mode d'emploi du boîtier :

- [Ce qu'il faut, et l'installer en 3 étapes](https://github.com/SoundFlag/soundflag-box#installer-en-3-étapes)
- [Ajouter un autre téléphone](https://github.com/SoundFlag/soundflag-box#ajouter-un-autre-téléphone)
- [Ajouter un autre boîtier, pour une autre pièce](https://github.com/SoundFlag/soundflag-box#ajouter-un-autre-boîtier)
- [Être prévenu hors de la maison, avec un relais](https://github.com/SoundFlag/soundflag-box#relais-pour-être-prévenu-dehors)
- [Un souci ? Questions et réponses](https://github.com/SoundFlag/soundflag-box#questions)

## Ce qu'elle fait

- **Sept sons** : alarme, sonnette, coups à la porte, bébé ou enfant, verre cassé, téléphone, chien. Chacun a sa couleur et sa vibration.
- **Il ne se déclenche pas tout seul** : pendant une alerte et 4 secondes après, le téléphone ignore les autres sons. Pendant l'alerte, une alarme qui insiste passe encore, si la sonnerie ne la couvre pas.
- **Moins de fausses alertes** : une alarme doit durer au moins 6 secondes, pour ne pas confondre avec un micro-ondes. « Fausse alerte » rend un son plus dur à déclencher, et une pause le fait taire un moment. Tout se règle son par son, et on peut revenir à l'alarme dès le premier bip.
- **Sa propre sonnerie**, avec une version plus pressante pour l'alarme. Elle monte petit à petit, a son propre volume, et sonne même en silencieux. On peut la couper pour tout ou son par son, ou lui faire suivre le silencieux. Coupée, l'appli ne fait plus aucun bruit.
- **Un choix pour chaque son** : alerte continue, simple notification ou rien. Le flash et la sonnerie se coupent aussi son par son. L'alarme ne se coupe pas séparément.
- **La nuit** : aux heures choisies, seuls les sons que tu as gardés préviennent. L'alarme prévient toujours.
- **Qui écoute ?** : ce téléphone, les autres, les boîtiers. Tu choisis lesquels, et quels sons ce téléphone reconnaît.
- **Une notification permanente** dit qui écoute, et prévient si personne n'écoute ou si la liaison est coupée.
- **Un rappel régulier** tant que le micro écoute : toutes les 1, 2 ou 4 heures, ou jamais. Depuis ce rappel, tu peux mettre l'écoute en pause 1 heure : elle reprend toute seule. Pendant la pause, ce téléphone n'entend plus rien, même une alarme.
- **Plusieurs téléphones**, avec un boîtier : « J'ai vu » arrête aussi les autres, si tu es au même endroit que le son.
- **Maison ou dehors** : loin de la maison, un son ordinaire arrive en simple notification. Une alarme sonne toujours. Dans le doute, l'alerte est complète.
- **Ajouter un téléphone** : un QR code sur un téléphone déjà relié, puis un accord dans « Gérer la maison ».
- **Le micro du boîtier** : à l'installation ou plus tard, tu choisis s'il écoute.
- **Gérer sans être prévenu** : un téléphone relié peut couper toutes ses alertes, même l'alarme, dans les réglages. Les autres continuent de prévenir.
- **Savoir d'où vient une panne** : avec un relais, l'appli dit si c'est le boîtier, le relais ou l'internet du téléphone.
- **Une sauvegarde du boîtier**, sur les téléphones qui gèrent la maison : elle se fait toute seule, et se remet sur un autre boîtier en cas de panne. Les autres téléphones n'ont rien à refaire.
- **Plusieurs boîtiers**, un par pièce si tu veux : l'alerte dit lequel a entendu. On les ajoute depuis le téléphone, et si le principal tombe en panne, un autre peut prendre sa place.
- **Pas de silence trompeur** : l'appli prévient si le micro, un appareil ou le boîtier ne répond plus.
- **Mises à jour** : l'appli prévient quand une nouvelle version existe, et dit ce qui change. Rien ne s'installe tout seul sur le téléphone. Pour le boîtier, tu choisis : tout seul, aux heures qui te vont, ou à la main.
- **Lisible** : gros textes, contrastes forts, mode sombre, et l'appli suit la taille de texte du téléphone.

## Installer

Il faut Android 10 ou plus récent. L'appli marche aussi sans services Google, par exemple sur /e/OS.

1. Télécharge le fichier `.apk` de la [dernière version](https://github.com/soundflag/soundflag-app/releases/latest) et ouvre-le sur le téléphone.
2. Choisis ce qui te correspond :
   - **Ce téléphone seul** : touche **Utiliser ce téléphone**.
   - **Un boîtier tout neuf** : [prépare sa carte](https://github.com/SoundFlag/soundflag-box#installer-en-3-étapes), puis touche **Ajouter un boîtier**.
   - **Un boîtier déjà en route avec un autre téléphone** : touche **Scanner un QR code**. Le code s'affiche sur l'autre téléphone : **Réglages**, **Ajouter un téléphone**.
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
- Seule, l'appli n'envoie rien sur toi ni sur tes sons. Avec un boîtier, elle lui envoie le nom du téléphone, le nom du son reconnu (« Sonnette »), l'état de l'écoute, tes « J'ai vu », et si tu es en Wi-Fi ou en réseau mobile. Jamais de son, jamais de position. Pour savoir si tu es à la maison, le serveur compare les connexions internet des téléphones, sans les enregistrer (seulement avec un serveur en ligne).
- Avec un relais, les messages entre les téléphones et le boîtier passent par internet, chiffrés : le relais ne peut pas les lire. Il voit les adresses internet, les heures de connexion et la taille des messages.
- La sauvegarde du boîtier est chiffrée et reste sur le téléphone : elle ne part ni chez Google, ni sur un nouveau téléphone. Le mot de passe du Wi-Fi n'y est pas. Elle n'est envoyée qu'à un boîtier neuf, quand tu le demandes.
- Une fois par jour, elle demande à GitHub le numéro de la dernière version. GitHub voit l'adresse internet du téléphone. Cela se coupe dans les réglages. Si tu as choisi les mises à jour du boîtier à la main, le téléphone qui le gère demande aussi, une fois par jour, s'il y en a une.
- À part cela, elle ne parle qu'au boîtier, au relais ou au serveur que tu as choisis. Aucune adresse n'est fournie par défaut.

| Autorisation | Pourquoi |
|---|---|
| Micro | Reconnaître les sons, seulement si tu l'as activé |
| Notifications et plein écran | Montrer l'alerte, même téléphone verrouillé |
| Appareil photo | Scanner le QR code d'un autre téléphone, seulement quand tu ouvres cet écran. Aucune image n'est gardée |
| Vibration | Prévenir sans le son |
| Activité en arrière-plan, sans économie de batterie | Écouter et recevoir une alerte quand le téléphone dort |
| Démarrage du téléphone | Se reconnecter, ou rappeler d'ouvrir l'appli |
| Réseau | Joindre ton boîtier ou ton relais, si tu en as un, et voir s'il y a une mise à jour |

## Construire

Il faut Java 21, Gradle 9.9 et le kit Android 36.

```sh
gradle assembleDebug testDebugUnitTest lintDebug
```

L'appli est écrite en Java. Elle a deux dépendances : LiteRT, le moteur qui fait tourner le modèle de reconnaissance, et ZXing, qui dessine et lit les QR codes. Les essais font tourner les écrans et une alerte complète dans un Android simulé.

## Un problème, une idée ?

Ouvre un [ticket](https://github.com/soundflag/soundflag-app/issues) avec le modèle du téléphone et la version d'Android. Pour le boîtier ou le relais, c'est [ici](https://github.com/SoundFlag/soundflag-box/issues). N'y mets jamais ton adresse, un lien de relais, un QR code ni un code.

## Avertissement

- **SoundFlag n'est pas un dispositif médical, ni reconnu comme tel.** C'est une aide en plus, pour ceux qui le souhaitent. Il ne sert ni à diagnostiquer, ni à soigner, ni à compenser une perte d'audition. Il ne remplace ni un appareil auditif, ni un implant, ni l'avis d'un professionnel de santé.
- **Ce n'est pas un équipement de sécurité certifié**, dans aucun pays. Il ne remplace ni un détecteur de fumée, ni une alarme, ni la surveillance d'un bébé ou d'une personne fragile.
- **Il peut se tromper** : manquer un son, en confondre deux, ou prévenir trop tard. Ne compte jamais sur lui seul quand la sécurité de quelqu'un est en jeu.
- Il est fourni gratuitement et **tel quel, sans aucune garantie**. Dans les limites permises par la loi de ton pays, ses auteurs ne sont pas responsables des dommages liés à son utilisation. Le texte qui fait foi est celui de la [licence](LICENSE.md).
- Vérifie que son utilisation est permise chez toi, et préviens les personnes présentes que le micro écoute.

> **English:** SoundFlag is an extra help for those who want it. It is not a medical device, nor recognised as one, and not certified safety equipment in any country. It does not replace a hearing aid, a smoke detector, an alarm or the supervision of a child. It can miss or confuse sounds: never rely on it alone for anyone's safety. It is provided free of charge, as is, without any warranty. As far as the law allows, its authors are not liable for any damages arising from its use. See the [licence](LICENSE.md).

## Licence

Code ouvert, usage non commercial : [PolyForm Noncommercial 1.0.0](LICENSE.md). Tu peux l'utiliser, le modifier et le partager en gardant la licence et la mention de [NOTICE.md](NOTICE.md). La vente et l'usage commercial sont interdits.

**Pourquoi cette licence ?** Les aides pour les personnes sourdes ou malentendantes coûtent souvent cher. SoundFlag est gratuit, et nous ne voulons pas que quelqu'un le revende à celles et ceux qui en ont besoin. C'est la seule raison de cette limite : pour tout le reste, le code est ouvert.

La reconnaissance des sons vient de **YAMNet** et de **LiteRT**, de Google, sous licence Apache 2.0. Ils gardent leur licence, qui n'est pas limitée par la nôtre. La liste complète et tous les textes sont dans [licences.txt](app/src/main/assets/licences.txt), et dans l'appli : Réglages, « Licences ». SoundFlag n'est ni fait, ni soutenu par Google.
