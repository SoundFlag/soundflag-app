"""Compose les deux sonneries de SoundFlag, dans app/src/main/res/raw. Demande numpy.

Le boîtier ne doit pas les prendre pour une alarme ou une sonnette : à vérifier après chaque changement.
"""
import wave
from pathlib import Path

import numpy as np

F = 22050
NOTE = {n: i for i, n in enumerate("C C# D D# E F F# G G# A A# B".split())}


def hz(n):
    return 440 * 2 ** ((NOTE[n[:-1]] + 12 * (int(n[-1]) + 1) - 69) / 12)


# Partiels (rang, force, durée relative), attaque et durée de vie en secondes.
TIMBRES = {
    "corde": ([(k, 1 / k, 1 / k ** .5) for k in range(1, 9)], .006, .45),
    "orgue": ([(1, 1, 9), (2, .6, 9), (3, .35, 9), (4, .2, 9), (6, .1, 9)], .025, .9),
    "cuivre": ([(k, 1 / k ** .8, 9) for k in range(1, 10)], .04, .9),
}


def jouer(piste, debut, note, duree, force, timbre):
    partiels, attaque, vie = TIMBRES[timbre]
    t = np.arange(int((duree + .25) * F)) / F
    son = sum(a * np.exp(-t / (vie * d)) * np.sin(2 * np.pi * hz(note) * k * t) for k, a, d in partiels if hz(note) * k < F / 2.2)
    son *= np.minimum(t / attaque, 1) * np.clip((duree + .25 - t) / .25, 0, 1)
    i = (int(debut * F) + np.arange(len(t))) % len(piste)  # la fin déborde sur le début : boucle sans coupure
    np.add.at(piste, i, force * son)


def composer(melodie, accords, temps, longueur, chant, fond):
    """melodie : (temps, note, durée). accords : (temps, notes, durée). Une unité = `temps` secondes."""
    piste = np.zeros(int(longueur * temps * F))
    for d, n, l in melodie:
        jouer(piste, d * temps, n, l * temps, 1, chant)
    for d, notes, l in accords:
        for n in notes.split():
            jouer(piste, d * temps, n, l * temps, .4, fond)
    piste = np.tanh(1.6 * piste / np.abs(piste).max() * 1.3)
    return piste / np.abs(piste).max() * .95


# Le motif SoundFlag : quatre notes qui montent, puis la réponse.
APPEL = [(0, "D5", 1), (1, "A4", 1), (2, "D5", 1), (3, "F#5", 2), (5, "E5", 1), (6, "A5", 2),
         (8, "B4", 1), (9, "D5", 1), (10, "G5", 2), (12, "F#5", 1), (13, "E5", 1), (14, "D5", 2)]
ACCORDS = [(0, "D3 A3 F#4", 4), (4, "A3 C#4 E4", 4), (8, "G3 B3 D4", 4), (12, "A3 C#4 E4", 2), (14, "D3 A3 F#4", 2)]
# Alarme : même famille, mineure, serrée.
URGENCE = [(0, "D5", 1), (1, "F5", 1), (2, "A5", 2), (4, "D5", 1), (5, "F5", 1), (6, "A#5", 2),
           (8, "D5", 1), (9, "F5", 1), (10, "A5", 2), (12, "G5", 1), (13, "F5", 1), (14, "E5", 2)]
SOMBRES = [(0, "D3 D4 F4", 3.5), (4, "A#3 D4 F4", 3.5), (8, "D3 D4 F4", 3.5), (12, "A3 C#4 E4", 3.5)]


def ecrire(chemin, son):
    with wave.open(str(chemin), "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(F)
        f.writeframes((son * 32767).astype("<i2").tobytes())


if __name__ == "__main__":
    ou = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"
    ecrire(ou / "sonnerie.wav", composer(APPEL, ACCORDS, .2, 18, "corde", "orgue"))
    ecrire(ou / "alarme.wav", composer(URGENCE, SOMBRES, .13, 16, "cuivre", "orgue"))
