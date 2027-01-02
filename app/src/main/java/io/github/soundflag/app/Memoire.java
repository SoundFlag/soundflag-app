package io.github.soundflag.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;

/** Ce que l'appli retient sur le téléphone. */
final class Memoire {
    private static final int HISTORIQUE_MAX = 100;
    /** Sous ce numéro : sons entendus avec un ancien boîtier. Ils ne se mélangent pas à ceux du nouveau. */
    static final long ANCIEN = -1_000_000_000_000_000L;
    static final int NUIT_DEBUT = 22 * 60, NUIT_FIN = 7 * 60;
    private final SharedPreferences p;

    Memoire(Context c) {
        p = c.getSharedPreferences("alerte", Context.MODE_PRIVATE);
    }

    String adresse() {
        String a = p.getString("adresse", null), h = p.getString("hote", null);
        if (Maison.est(a) && Maison.hote(a) == null && h != null) Maison.hote(a, h);
        String r = p.getString("relais-hote", null);
        if (Maison.est(a) && r != null && Maison.relais(a) == null) Maison.relais(a, r);
        if (Maison.est(a) && p.getLong("generation", 0) > 0) Maison.generation(a, jeton(), p.getLong("generation", 0));
        return a;
    }

    /** Ce boîtier a pris la suite d'un autre : à savoir encore au prochain démarrage. */
    void retenirGeneration() {
        long g = Maison.generation(adresse(), jeton());
        if (g != p.getLong("generation", 0)) p.edit().putLong("generation", g).apply();
    }

    /** Relié à un boîtier sur le Wi-Fi de la maison, sans serveur en ligne. */
    boolean maison() {
        return Maison.est(adresse());
    }

    /** Le boîtier vient de répondre ici : à retrouver au prochain démarrage. */
    void retenirHote() {
        String h = Maison.hote(adresse());
        if (h != null && !h.equals(p.getString("hote", null))) p.edit().putString("hote", h).apply();
    }

    /** Donné par le boîtier, à la maison. null : aucun relais. */
    void relais(String hote) {
        String a = adresse();
        if (!Maison.est(a)) return;
        p.edit().putString("relais-hote", hote).apply();
        Maison.relais(a, hote);
    }

    /** Ce téléphone gère la maison : il accepte et retire les autres. */
    boolean gerant() {
        return maison() && lireOption("gerant", false);
    }

    String jeton() {
        return p.getString("jeton", null);
    }

    /** Nouveau boîtier ou serveur : les réglages, le nom du téléphone et les derniers sons restent. */
    void relier(String adresse, String jeton) {
        garder();
        if (Maison.est(adresse())) Maison.relais(adresse(), null);
        p.edit().putString("adresse", adresse).putString("jeton", jeton)
                .remove("depuis").remove("actives").remove("boitiers").remove("annonce").remove("lieu").remove("ou").remove("dehors").remove("gerant").remove("hote").remove("relais-hote").remove("appli-voulue").remove("generation").commit();
        if (!Maison.est(adresse)) return;
        retenirHote();
        retenirGeneration();
    }

    /** Les numéros d'appareils et de sons n'ont de sens que pour un boîtier. Un appareil ignoré l'est par son nom jusqu'à ce qu'on le retrouve. */
    private void garder() {
        java.util.Set<String> ignores = new java.util.HashSet<>(p.getStringSet("ignores", java.util.Collections.emptySet()));
        JSONArray l = boitiers();
        for (int i = 0; i < l.length(); i++) if (l.optJSONObject(i) != null && !suit(l.optJSONObject(i).optLong("id"))) ignores.add(l.optJSONObject(i).optString("nom"));
        SharedPreferences.Editor e = p.edit().putStringSet("ignores", ignores);
        for (String k : p.getAll().keySet()) if (k.startsWith("suit-")) e.remove(k);
        e.commit();
        List<Message> h = historique();
        long n = ANCIEN;
        for (Message m : h) n = Math.min(n, m.id);
        for (int i = 0; i < h.size(); i++) if (h.get(i).id > ANCIEN) h.set(i, h.get(i).numerotee(--n));
        ecrire("historique", h);
    }

    /** Nom de ce téléphone, tel qu'il a été donné la dernière fois. */
    String nom() {
        String n = lireTexte("nom-ici");
        return n.isEmpty() ? android.os.Build.MODEL : n;
    }

    void oublier() {
        relier(null, null);
        p.edit().remove("recevoir").apply();
    }

    /** Ce téléphone écoute-t-il avec son micro ? Jamais sans que la personne l'ait demandé. */
    boolean ecouteIci() {
        return ecouteVoulue() && ecouteEnPause() == 0;
    }

    /** L'a-t-elle demandé, même si l'écoute est en pause en ce moment ? */
    boolean ecouteVoulue() {
        return lireOption("ecoute-ici", false);
    }

    /** Heure où l'écoute reprend toute seule (millisecondes), 0 si elle n'est pas en pause. */
    long ecouteEnPause() {
        return ecouteVoulue() ? encore("ecoute-pause") : 0;
    }

    void ecouteEnPause(long fin) {
        p.edit().putLong("ecoute-pause", fin).apply();
    }

    /** Ce qu'il entend prévient aussi les autres téléphones et les boîtiers. */
    boolean relaie() {
        return ecouteIci() && jeton() != null && lireOption("relais", true);
    }

    /** Heures entre deux rappels « l'écoute est en cours », 0 : jamais. */
    int rappel() {
        return lireMinute("rappel", 2);
    }

    boolean utile() {
        return jeton() != null || ecouteVoulue();
    }

    boolean entendIci(Son s) {
        return s == Son.ALARME || lireOption("ici-" + s.cle(), true);
    }

    /** Finesse de la détection ici, de 0 (ne rien rater) à Detecteur.STRICT (moins de fausses alertes). */
    int finesse(Son s) {
        return Math.max(0, Math.min(Detecteur.STRICT, lireMinute("finesse-" + s.cle(), Detecteur.NORMAL)));
    }

    void finesse(Son s, int n) {
        minute("finesse-" + s.cle(), Math.max(0, Math.min(Detecteur.STRICT, n)));
    }

    /** Ce que ce téléphone en dit aux autres. */
    org.json.JSONObject finesses() {
        java.util.Map<String, Integer> l = new java.util.HashMap<>();
        for (Son s : Son.values()) if (Detecteur.connait(s)) l.put(s.cle(), finesse(s));
        return new org.json.JSONObject(l);
    }

    /** Une fausse alerte ne se compte qu'une fois. Le numéro d'un son d'ici change quand le serveur le connaît : pas son heure. */
    boolean fausse(Message m) {
        return java.util.Arrays.asList(lireTexte("fausses").split(" ")).contains(m.heure + m.son.cle());
    }

    void noterFausse(Message m) {
        String[] l = (m.heure + m.son.cle() + " " + lireTexte("fausses")).split(" ");
        texte("fausses", String.join(" ", java.util.Arrays.asList(l).subList(0, Math.min(l.length, HISTORIQUE_MAX))));
    }

    private static final long PAUSE_MAX = 25 * 3600_000L; // au-delà, l'horloge du téléphone a changé

    /** Ce son ne prévient pas ici jusqu'à cette heure (millisecondes), 0 sinon. Jamais l'alarme. */
    long pause(Son s) {
        return s.reglable() ? encore("pause-" + s.cle()) : 0;
    }

    private long encore(String pause) {
        long fin = p.getLong(pause, 0), t = System.currentTimeMillis();
        return fin > t && fin - t < PAUSE_MAX ? fin : 0;
    }

    void pause(Son s, long fin) {
        p.edit().putLong("pause-" + s.cle(), fin).apply();
    }

    /** « Bébé ou enfant jusqu'à 15:30 », un par son en pause. */
    List<String> pauses() {
        List<String> l = new ArrayList<>();
        for (Son s : Son.values()) if (pause(s) > 0) l.add(s.nom + " jusqu'à " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date(pause(s))));
        return l;
    }

    /** Fin de la nuit la plus proche. */
    long demainMatin() {
        Calendar c = Calendar.getInstance();
        int m = lireMinute("nuit-fin", NUIT_FIN);
        c.set(Calendar.HOUR_OF_DAY, m / 60);
        c.set(Calendar.MINUTE, m % 60);
        c.set(Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) c.add(Calendar.DATE, 1);
        return c.getTimeInMillis();
    }

    /** Ce téléphone prévient-il ? Non : il gère ou il écoute, sans rien montrer, même pour une alarme. Seul, sans boîtier, il prévient toujours. */
    boolean recoit() {
        return jeton() == null || lireOption("recevoir", true);
    }

    /** Ce téléphone suit-il cet appareil ? Une alarme passe toujours. */
    boolean suit(long appareil) {
        return lireOption("suit-" + appareil, true);
    }

    /** Le serveur sait-il gérer « Je suis dehors » et les invitations ? (depuis la 0.8) */
    boolean serveurRecent() {
        return jeton() != null && lireOption("lieu", false);
    }

    boolean dehors() {
        return serveurRecent() && lireOption("dehors", false);
    }

    /** Où est ce téléphone, d'après le serveur ou le boîtier : « maison », « dehors », « ? » si le serveur hésite, vide s'il ne le dit pas. */
    String ou() {
        return maison() && !Maison.parRelais(adresse()) ? "maison" : !serveurRecent() ? "" : dehors() ? "dehors" : p.getString("ou", "");
    }

    void lieu(boolean dehors, String ou) {
        p.edit().putBoolean("lieu", true).putBoolean("dehors", dehors).putString("ou", ou).apply();
    }

    /** Derniers appareils annoncés par le serveur. */
    JSONArray boitiers() {
        try {
            return new JSONArray(p.getString("boitiers", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    void boitiers(JSONArray l) {
        SharedPreferences.Editor e = p.edit().putString("boitiers", l.toString());
        java.util.Set<String> ignores = new java.util.HashSet<>(p.getStringSet("ignores", java.util.Collections.emptySet()));
        for (int i = 0; i < l.length() && !ignores.isEmpty(); i++) {
            org.json.JSONObject o = l.optJSONObject(i);
            if (o != null && !o.optBoolean("moi") && ignores.remove(o.optString("nom"))) e.putBoolean("suit-" + o.optLong("id"), false).putStringSet("ignores", ignores);
        }
        e.apply();
    }

    /** Numéro du dernier message reçu, -1 si aucun. */
    long depuis() {
        return p.getLong("depuis", -1);
    }

    void depuis(long numero) {
        p.edit().putLong("depuis", numero).apply();
    }

    Son.Mode mode(Son s) {
        try {
            return Son.Mode.valueOf(p.getString("mode-" + s.cle(), s.defaut.name()));
        } catch (IllegalArgumentException e) {
            return s.defaut;
        }
    }

    void mode(Son s, Son.Mode m) {
        p.edit().putString("mode-" + s.cle(), m.name()).apply();
    }

    /** Heures de nuit, en minutes depuis minuit. */
    /** La sonnerie se coupe pour tout, ou son par son. Vibration, flash et écran restent. */
    boolean sonne(Son s) {
        return lireOption("sonnerie", true) && lireOption("sonne-" + s.cle(), true);
    }

    boolean flashe(Son s) {
        return lireOption("flash", true) && lireOption("flash-" + s.cle(), true);
    }

    String lireTexte(String nom) {
        return p.getString(nom, "");
    }

    void texte(String nom, String valeur) {
        p.edit().putString(nom, valeur).apply();
    }

    int lireMinute(String nom, int defaut) {
        return p.getInt(nom, defaut);
    }

    void minute(String nom, int valeur) {
        p.edit().putInt(nom, valeur).apply();
    }

    /** Ce son prévient-il aussi la nuit ? */
    boolean laNuit(Son s) {
        return lireOption("nuit-" + s.cle(), s.laNuit);
    }

    boolean nuit() {
        Calendar c = Calendar.getInstance();
        return lireOption("nuit", false) && Son.dansLaNuit(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), lireMinute("nuit-debut", NUIT_DEBUT), lireMinute("nuit-fin", NUIT_FIN));
    }

    boolean lireOption(String nom, boolean defaut) {
        return p.getBoolean(nom, defaut);
    }

    void option(String nom, boolean valeur) {
        p.edit().putBoolean(nom, valeur).apply();
    }

    List<Message> historique() {
        return lire("historique");
    }

    /** Alertes pas encore vues : gardées pour reprendre si le téléphone redémarre. */
    List<Message> actives() {
        return lire("actives");
    }

    void actives(List<Message> l) {
        ecrire("actives", l);
    }

    /** false si ce message a déjà été reçu. */
    boolean ajouter(Message m) {
        List<Message> l = historique();
        for (Message ancien : l) if (ancien.id == m.id) return false;
        l.add(0, m);
        ecrire("historique", l.subList(0, Math.min(l.size(), HISTORIQUE_MAX)));
        return true;
    }

    void remplacer(Message ancien, Message nouveau) {
        List<Message> l = historique();
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == ancien.id) l.set(i, nouveau);
        ecrire("historique", l);
    }

    private List<Message> lire(String nom) {
        List<Message> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(nom, "[]"));
            for (int i = 0; i < a.length(); i++) l.add(Message.lire(a.getString(i)));
        } catch (JSONException e) {
            l.clear();
        }
        return l;
    }

    private void ecrire(String nom, List<Message> l) {
        JSONArray a = new JSONArray();
        for (Message m : l) a.put(m.toString());
        p.edit().putString(nom, a.toString()).commit(); // écrit tout de suite : une alerte ne doit pas se perdre
    }
}
