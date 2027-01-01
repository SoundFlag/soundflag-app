package io.github.soundflag.app;

import java.util.EnumMap;
import java.util.Map;

/** Décide, à partir des notes du modèle, quels sons signaler. Mêmes réglages que le boîtier. */
final class Detecteur {
    static final int FREQUENCE = 16_000; // échantillons par seconde attendus par le modèle
    static final int FENETRE = 15_600; // 0,975 s de son par analyse
    static final int PAS = 8_000; // une analyse toutes les 0,5 s
    static final int NOTES = 521;
    private static final long REPOS = 10_000; // avant de signaler de nouveau le même son

    /** Ce que fait le téléphone lui-même : il ne doit pas s'entendre. */
    enum Bruit {
        /** Rien de gênant. */
        AUCUN,
        /** Une alerte sonne : seule une alarme qui insiste passe. */
        ALERTE,
        /** Tout ce qu'on entend peut venir d'un téléphone : alarme en cours, alerte qui vient de finir, notification, appel, réveil. */
        AUTRE;

        boolean laisse(Son s) {
            return this == AUCUN || this == ALERTE && s == Son.ALARME;
        }
    }

    /** Certitude demandée, puis numéros dans la liste du modèle. */
    private static final Map<Son, float[]> SONS = new EnumMap<>(Son.class);

    static {
        SONS.put(Son.ALARME, new float[] {.3f, 393, 394, 382, 390, 391});
        SONS.put(Son.SONNETTE, new float[] {.3f, 349, 350});
        SONS.put(Son.PORTE, new float[] {.3f, 353});
        SONS.put(Son.BEBE, new float[] {.3f, 20});
        SONS.put(Son.VERRE, new float[] {.4f, 437});
        SONS.put(Son.TELEPHONE, new float[] {.4f, 383, 384, 385});
        SONS.put(Son.CHIEN, new float[] {.5f, 69, 70});
    }

    /** Le vibreur passe parfois pour une alarme. Une vraie revient : il faut la reconnaître 3 fois en 10 s. */
    private static final int PREUVES = 3;
    private static final long DELAI_PREUVES = 10_000;

    private final java.util.ArrayDeque<Long> preuves = new java.util.ArrayDeque<>();
    private final float[] fenetre = new float[FENETRE];
    private final Map<Son, Long> derniers = new EnumMap<>(Son.class);

    static boolean connait(Son s) {
        return SONS.containsKey(s);
    }

    static float[] reglage(Son s) {
        return SONS.get(s).clone();
    }

    /** Fait glisser la fenêtre : les PAS nouvelles valeurs arrivent à la fin. */
    float[] glisser(short[] bloc) {
        System.arraycopy(fenetre, PAS, fenetre, 0, FENETRE - PAS);
        for (int i = 0; i < PAS; i++) fenetre[FENETRE - PAS + i] = bloc[i] / 32768f;
        return fenetre;
    }

    void oublier() {
        java.util.Arrays.fill(fenetre, 0);
    }

    java.util.List<Son> choisir(float[] notes, Bruit bruit, long maintenant) {
        java.util.List<Son> l = new java.util.ArrayList<>();
        if (bruit != Bruit.ALERTE) preuves.clear();
        for (Map.Entry<Son, float[]> e : SONS.entrySet()) {
            Son s = e.getKey();
            float[] r = e.getValue();
            if (!bruit.laisse(s)) continue;
            float note = 0;
            for (int i = 1; i < r.length; i++) note = Math.max(note, notes[(int) r[i]]);
            Long avant = derniers.get(s);
            if (note < r[0] || avant != null && maintenant - avant < REPOS) continue;
            if (bruit == Bruit.ALERTE) {
                preuves.add(maintenant);
                while (maintenant - preuves.peek() > DELAI_PREUVES) preuves.remove();
                if (preuves.size() < PREUVES) continue;
                preuves.clear();
            }
            derniers.put(s, maintenant);
            l.add(s);
        }
        return l;
    }
}
