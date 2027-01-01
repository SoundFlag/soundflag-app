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

    /** Finesse, son par son : 0 pour ne rien rater, 4 pour le moins de fausses alertes. */
    static final int NORMAL = 1, STRICT = 4;
    /** Certitude demandée en plus. Une alarme n'en demande jamais plus : elle doit seulement durer. */
    private static final float[] EN_PLUS = {-.08f, 0, .08f, .16f, .24f};
    /** Un son qui dure est reconnu plusieurs fois en 10 s. Un coup de sonnette, lui, ne vient qu'une fois. */
    private static final int[] FOIS = {1, 1, 2, 3, 4};
    private static final java.util.Set<Son> DURENT = java.util.EnumSet.of(Son.BEBE, Son.TELEPHONE, Son.CHIEN);
    private static final long DELAI_PREUVES = 10_000;
    /** Un micro-ondes bipe 5 s au plus ; un détecteur ne s'arrête pas. Millisecondes de sonnerie avant de croire à une alarme. */
    private static final long[] TENUE = {0, 6_000, 10_000, 15_000, 20_000};
    private static final long TENUE_MAX = 30_000, TROU = 4_000;
    /** Ce qui compte pour la durée : le modèle appelle souvent « bip » un vrai détecteur. */
    private static final int BIP = 475, BUZZER = 392, REVEIL = 389;
    private static final float SONNE = .2f;
    /** Le vibreur passe parfois pour une alarme : pendant une alerte, il faut la reconnaître 3 fois. */
    private static final int PREUVES_ALERTE = 3;

    private final Map<Son, java.util.ArrayDeque<Long>> preuves = new EnumMap<>(Son.class);
    private final java.util.function.ToIntFunction<Son> finesse;
    /** Sonnerie en cours : début, dernier instant entendu, analyses, dont celles qui ressemblent plus à un réveil. */
    private long debut, fin;
    private int analyses, reveils;
    private final float[] fenetre = new float[FENETRE];
    private final Map<Son, Long> derniers = new EnumMap<>(Son.class);

    Detecteur() {
        this(s -> NORMAL);
    }

    Detecteur(java.util.function.ToIntFunction<Son> finesse) {
        this.finesse = finesse;
    }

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
        if (bruit == Bruit.AUTRE) {
            preuves.clear();
            analyses = 0;
        }
        for (Map.Entry<Son, float[]> e : SONS.entrySet()) {
            Son s = e.getKey();
            float[] r = e.getValue();
            if (!bruit.laisse(s)) continue;
            float note = 0;
            for (int i = 1; i < r.length; i++) note = Math.max(note, notes[(int) r[i]]);
            int f = Math.max(0, Math.min(STRICT, finesse.applyAsInt(s)));
            java.util.ArrayDeque<Long> p = preuves.computeIfAbsent(s, x -> new java.util.ArrayDeque<>());
            while (!p.isEmpty() && maintenant - p.peek() > DELAI_PREUVES) p.remove();
            boolean sur = note >= (s == Son.ALARME ? r[0] : r[0] + EN_PLUS[f]);
            if (sur) p.add(maintenant);
            if (s == Son.ALARME ? !tient(note, notes, f, maintenant) || p.size() < (bruit == Bruit.ALERTE ? PREUVES_ALERTE : 1)
                    : !sur || DURENT.contains(s) && p.size() < FOIS[f]) continue;
            Long avant = derniers.get(s);
            if (avant != null && maintenant - avant < REPOS) continue;
            p.clear();
            derniers.put(s, maintenant);
            l.add(s);
        }
        return l;
    }

    /** La sonnerie en cours dure-t-elle assez ? Si elle ressemble plus à un réveil, on attend deux fois plus, sans jamais l'écarter. */
    private boolean tient(float alarme, float[] notes, int f, long maintenant) {
        if (Math.max(alarme, Math.max(notes[BIP], Math.max(notes[BUZZER], notes[REVEIL]))) < SONNE) return false;
        if (analyses == 0 || maintenant - fin > TROU) {
            debut = maintenant;
            analyses = reveils = 0;
        }
        fin = maintenant;
        analyses++;
        if (notes[REVEIL] >= alarme) reveils++;
        return maintenant - debut >= (reveils * 2 > analyses ? Math.min(TENUE_MAX, TENUE[f] * 2) : TENUE[f]);
    }
}
