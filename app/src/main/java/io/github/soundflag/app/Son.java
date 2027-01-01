package io.github.soundflag.app;

import java.util.Locale;

/** Les sons, du plus important au moins important. Mêmes noms et couleurs que sur le boîtier. */
enum Son {
    ALARME("Alarme", 0xFFC00000, "🚨", R.drawable.ic_alarme, Mode.CONTINU, true, 0, 1000, 150, 1000, 150),
    SONNETTE("Sonnette", 0xFF003CD0, "🔔", R.drawable.ic_sonnette, Mode.CONTINU, false, 0, 250, 150, 700, 900),
    PORTE("On frappe à la porte", 0xFF7B00C4, "🚪", R.drawable.ic_porte, Mode.CONTINU, false, 0, 150, 120, 150, 120, 150, 900),
    BEBE("Bébé qui pleure", 0xFFB54700, "👶", R.drawable.ic_bebe, Mode.CONTINU, true, 0, 600, 300, 600, 900),
    VERRE("Verre cassé", 0xFF444444, "💥", R.drawable.ic_verre, Mode.CONTINU, true, 0, 100, 100, 100, 100, 600, 700),
    TELEPHONE("Téléphone", 0xFF08702B, "📞", R.drawable.ic_telephone, Mode.SIMPLE, false, 0, 400, 200, 400, 1500),
    CHIEN("Chien", 0xFF8A5A00, "🐕", R.drawable.ic_chien, Mode.SIMPLE, false, 0, 200, 1500),
    PANNE("Appareil en panne", 0xFF003C5A, "⚠️", R.drawable.ic_attention, Mode.SIMPLE, false, 0, 500, 700),
    RETOUR("Appareil rétabli", 0xFF08702B, "✅", R.drawable.ic_bien, Mode.SIMPLE, false, 0, 200, 1500),
    AUTRE("Autre", 0xFF003C5A, "⚠️", R.drawable.ic_attention, Mode.SIMPLE, false, 0, 500, 700);

    /** CONTINU : jusqu'à « J'ai vu ». SIMPLE : une notification. RIEN : dans l'historique seulement. */
    enum Mode { CONTINU, SIMPLE, RIEN }

    final String nom, image;
    final int couleur, icone;
    final Mode defaut;
    final boolean laNuit; // au départ ; la personne peut changer
    final long[] vibration; // attente, vibre, attente, vibre… en millisecondes

    Son(String nom, int couleur, String image, int icone, Mode defaut, boolean laNuit, long... vibration) {
        this.nom = nom;
        this.couleur = couleur;
        this.image = image;
        this.icone = icone;
        this.defaut = defaut;
        this.laNuit = laNuit;
        this.vibration = vibration;
    }

    static Son de(String cle) {
        for (Son s : values()) if (s.cle().equals(cle)) return s;
        return AUTRE;
    }

    String cle() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Une alarme ne peut pas être coupée. */
    boolean reglable() {
        return this != ALARME && this != RETOUR && this != AUTRE;
    }

    Mode mode(Mode choisi, boolean muet) {
        if (this == ALARME) return Mode.CONTINU;
        return muet ? Mode.RIEN : choisi;
    }

    /** Minutes depuis minuit. La nuit peut passer minuit (22 h à 7 h). */
    static boolean dansLaNuit(int minute, int debut, int fin) {
        return debut <= fin ? minute >= debut && minute < fin : minute >= debut || minute < fin;
    }
}
