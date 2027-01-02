package io.github.soundflag.app;

import android.app.AlertDialog;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * La sauvegarde d'un boîtier : téléphones, droits, noms, finesse et relais, jamais le Wi-Fi. Un téléphone qui gère la maison
 * la garde tout seul, fermée par le boîtier, et ne l'envoie qu'à un boîtier neuf, quand la personne le demande.
 * Une par maison que ce téléphone a gérée : relier un boîtier neuf n'efface pas celle de l'ancien.
 */
final class Sauvegarde {
    private static final String OU = "sauvegardes";
    private static final int MAX = 4;

    final String adresse, jeton, contenu, etat;
    final long date, generation;
    /** Nombre d'appareils, pour s'y retrouver. */
    final int appareils;

    private Sauvegarde(JSONObject o) throws JSONException {
        adresse = o.getString("adresse");
        jeton = o.getString("jeton");
        contenu = o.getString("m");
        etat = o.getString("etat");
        date = o.getLong("date");
        generation = o.optLong("g");
        appareils = o.optInt("n");
    }

    private JSONObject json() throws JSONException {
        return new JSONObject().put("adresse", adresse).put("jeton", jeton).put("m", contenu).put("etat", etat).put("date", date).put("g", generation).put("n", appareils);
    }

    private boolean de(String adresse, String jeton) {
        return this.adresse.equals(adresse) && this.jeton.equals(jeton);
    }

    private static synchronized List<Sauvegarde> toutes(Memoire m) {
        List<Sauvegarde> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(m.lireTexte(OU).isEmpty() ? "[]" : m.lireTexte(OU));
            for (int i = 0; i < a.length(); i++) l.add(new Sauvegarde(a.getJSONObject(i)));
        } catch (JSONException e) {
            // illisible : elle se refera
        }
        return l;
    }

    /** La plus récente d'abord. nouvelle : null pour seulement oublier celle de cette maison. */
    private static synchronized void ranger(Memoire m, String adresse, String jeton, Sauvegarde nouvelle) {
        JSONArray a = new JSONArray();
        try {
            if (nouvelle != null) a.put(nouvelle.json());
            for (Sauvegarde s : toutes(m)) if (!s.de(adresse, jeton) && a.length() < MAX) a.put(s.json());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        m.texte(OU, a.toString());
    }

    static void oublier(Memoire m, String adresse, String jeton) {
        ranger(m, adresse, jeton, null);
    }

    /** Celle du boîtier relié en ce moment, ou null. */
    static Sauvegarde actuelle(Memoire m) {
        for (Sauvegarde s : toutes(m)) if (s.de(m.adresse(), m.jeton())) return s;
        return null;
    }

    /** Celles des boîtiers que ce téléphone gérait avant. */
    static List<Sauvegarde> autres(Memoire m) {
        List<Sauvegarde> l = toutes(m);
        l.removeIf(s -> s.de(m.adresse(), m.jeton()));
        return l;
    }

    /** Un boîtier secondaire de cette maison. Seul un téléphone qui gère a de quoi lui parler : c'est écrit dans sa sauvegarde. */
    static final class Second {
        final Sauvegarde maison;
        final String nom, secret;

        Second(Sauvegarde maison, String nom, String secret) {
            this.maison = maison;
            this.nom = nom;
            this.secret = secret;
        }
    }

    /** Le boîtier à cet hôte est-il un secondaire d'une maison que ce téléphone gère ? null sinon. Hors du fil principal. */
    static Second second(Memoire m, String hote) {
        for (Sauvegarde s : toutes(m)) try {
            JSONArray l = Maison.ouvrirSauvegarde(s.jeton, s.contenu).getJSONArray("appareils");
            for (int i = 0; i < l.length(); i++) {
                JSONObject x = l.getJSONObject(i);
                if (x.optBoolean("distant") && Maison.estA(hote, Maison.SECOND, "#" + x.getString("h"))) return new Second(s, x.getString("nom"), "#" + x.getString("h"));
            }
        } catch (IOException | JSONException e) {
            // illisible : on regarde les autres
        }
        return null;
    }

    /** Demande au boîtier sa sauvegarde du moment. Hors du fil principal. Un boîtier trop ancien répond par un refus, 404. */
    static void prendre(Memoire m, String adresse, String jeton) throws IOException {
        JSONObject o = Serveur.demander(adresse, jeton, "GET", "/api/maison/sauvegarde", null);
        try {
            Sauvegarde s = new Sauvegarde(o.put("adresse", adresse).put("jeton", jeton).put("date", System.currentTimeMillis()).put("g", Maison.generation(adresse, jeton)));
            if (jeton.equals(m.jeton())) ranger(m, adresse, jeton, s);
        } catch (JSONException e) {
            throw new IOException("Sauvegarde illisible", e);
        }
    }

    /** « 2 janvier à 14:30, 3 appareils » */
    String quand() {
        return new java.text.SimpleDateFormat("d MMMM", java.util.Locale.FRENCH).format(new Date(date)) + " à " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(date)) + (appareils > 1 ? ", " + appareils + " appareils" : "");
    }

    /**
     * Remet cette sauvegarde sur le boîtier relié en ce moment, qui doit être neuf. Il reprend alors le numéro de l'ancien,
     * et ce téléphone sa place d'avant. Hors du fil principal.
     */
    void remettre(Memoire m) throws IOException {
        remettre(m, m.adresse(), m.jeton());
    }

    /** Sur le boîtier « neuf », joint avec le secret « provisoire ». */
    void remettre(Memoire m, String neuf, String provisoire) throws IOException {
        String hote = Maison.hote(neuf);
        long g = generation;
        try {
            JSONObject corps = new JSONObject().put("sauvegarde", contenu).put("h", Maison.empreinte(jeton)).put("g", generation);
            g = Serveur.demander(neuf, provisoire, "POST", "/api/maison/remettre", corps).optLong("g");
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        } catch (Serveur.Refus e) {
            if (e.code != 401) throw e;
            if (!Maison.estA(hote, adresse, jeton)) throw e;
        } catch (IOException e) { // réponse perdue en route ? c'est peut-être fait quand même
            if (!Maison.estA(hote, adresse, jeton)) throw e;
        }
        Maison.hote(adresse, hote);
        Maison.generation(adresse, jeton, g);
        m.relier(adresse, jeton);
        oublier(m, neuf, provisoire);
    }

    /**
     * Un boîtier neuf vient d'être relié : si ce téléphone a la sauvegarde d'un ancien, il propose de la remettre. Puis « suite »,
     * dans tous les cas. Fil principal.
     */
    static void proposer(Ecran e, Runnable suite) {
        List<Sauvegarde> l = autres(e.memoire);
        String a = e.memoire.adresse(), j = e.memoire.jeton();
        if (l.isEmpty() || !Maison.est(a)) {
            suite.run();
            return;
        }
        new Thread(() -> {
            boolean possible = false;
            try {
                JSONObject o = Serveur.demander(a, j, "GET", "/api/maison", null);
                int telephones = 0;
                for (int i = 0; i < o.getJSONArray("appareils").length(); i++) if ("telephone".equals(o.getJSONArray("appareils").getJSONObject(i).optString("genre"))) telephones++;
                possible = o.has("sauvegarde") && telephones == 1;
            } catch (IOException | JSONException | RuntimeException x) {
                // on continue sans : la mise en route ne doit pas s'arrêter là
            }
            boolean oui = possible;
            e.runOnUiThread(() -> {
                if (e.isDestroyed()) return;
                if (oui) choisir(e, l, suite);
                else suite.run();
            });
        }).start();
    }

    private static void choisir(Ecran e, List<Sauvegarde> l, Runnable suite) {
        AlertDialog.Builder d = new AlertDialog.Builder(e).setCancelable(false).setNegativeButton("Commencer à zéro", (x, i) -> suite.run());
        if (l.size() == 1) d.setTitle("Remettre ta sauvegarde ?").setMessage("Elle date du " + l.get(0).quand() + ".\n\nLes téléphones, les droits, les noms, la finesse et le relais reviennent. Les autres téléphones n'ont rien à refaire.\n\nL'ancien boîtier ne servira plus : débranche-le.")
                .setPositiveButton("Remettre", (x, i) -> poser(e, l.get(0), suite));
        else {
            String[] noms = new String[l.size()];
            for (int i = 0; i < noms.length; i++) noms[i] = l.get(i).quand();
            d.setTitle("Remettre une sauvegarde ?").setItems(noms, (x, i) -> poser(e, l.get(i), suite));
        }
        d.show();
    }

    private static void poser(Ecran e, Sauvegarde s, Runnable suite) {
        new Thread(() -> {
            String erreur = null;
            try {
                s.remettre(e.memoire);
            } catch (Serveur.Refus x) {
                erreur = x.getMessage();
            } catch (IOException | RuntimeException x) {
                erreur = "Le boîtier n'a pas répondu.";
            }
            String p = erreur;
            e.runOnUiThread(() -> {
                if (e.isDestroyed()) return;
                if (p == null) suite.run();
                else new AlertDialog.Builder(e).setCancelable(false).setTitle("Sauvegarde pas remise").setMessage(p).setNegativeButton("Continuer sans", (x, i) -> suite.run())
                        .setPositiveButton("Réessayer", (x, i) -> poser(e, s, suite)).show();
            });
        }).start();
    }
}
