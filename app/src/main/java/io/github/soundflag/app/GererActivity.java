package io.github.soundflag.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** « Gérer la maison » : accepter, renommer ou retirer des appareils. Réservé aux téléphones qui gèrent. */
public class GererActivity extends Ecran {
    private static final long RYTHME = 3000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout demandes, appareils, dehors, sauvegarde, boitier;
    /** Version du boîtier publiée. null : pas encore su. */
    private MajBoitier maj;
    /** Plusieurs boîtiers : celui auquel on est relié est le principal. */
    private boolean secondaires;
    private static final int RELAIS_NEUF = 1, RELAIS_CHANGE = 2;
    private boolean chercheRatee;
    /** Pendant une mise à jour, le boîtier redémarre : jusqu'à cette heure, son silence est normal. */
    private long patience;
    private String envoi;
    private TextView suivi;
    private TextView etat;
    private String affiche = "", lien = "";
    private boolean visible, droits;
    /** En dessous, l'appli d'un téléphone est trop ancienne pour le boîtier. */
    private int voulue;
    /** Téléphones dont l'appli est trop ancienne pour la prochaine version. */
    private StringBuilder anciens = new StringBuilder();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Gérer la maison", true);
        etat = texte("Un instant…", 16, R.color.discret, false);
        page.addView(etat);
        demandes = colonne();
        page.addView(demandes);
        section("Appareils");
        appareils = carte();
        dehors = colonne();
        page.addView(dehors);
        sauvegarde = colonne();
        page.addView(sauvegarde);
        boitier = colonne();
        page.addView(boitier);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        demander("GET", "/api/maison", null);
        chercherMaj();
    }

    private void chercherMaj() {
        new Thread(() -> {
            MajBoitier v = null;
            try {
                v = MajBoitier.publiee();
            } catch (IOException | RuntimeException e) {
                // pas d'internet : on le dit, sans gêner le reste
            }
            MajBoitier s = v;
            runOnUiThread(() -> {
                maj = s;
                chercheRatee = s == null;
            });
        }).start();
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        h.removeCallbacksAndMessages(null);
    }

    /** Une action, puis l'état du boîtier : on ne montre que ce qu'il confirme. */
    private void demander(String methode, String chemin, JSONObject corps) {
        String a = memoire.adresse(), j = memoire.jeton();
        if (j == null || !Maison.est(a)) {
            finish();
            return;
        }
        h.removeCallbacksAndMessages(null);
        new Thread(() -> {
            String erreur = null;
            JSONObject r = null;
            try {
                if (corps != null) Serveur.demander(a, j, methode, chemin, corps);
            } catch (Serveur.Refus e) {
                erreur = e.getMessage();
            } catch (IOException | RuntimeException e) {
                erreur = "Le boîtier ne répond pas. Rien n'a changé.";
            }
            try {
                r = Serveur.demander(a, j, "GET", "/api/maison", null);
            } catch (Serveur.Refus e) {
                erreur = e.getMessage();
            } catch (IOException | RuntimeException e) {
                if (erreur == null) erreur = "Le boîtier ne répond pas.";
            }
            JSONObject o = r;
            String p = erreur;
            h.post(() -> {
                if (!visible) return;
                try {
                    if (o != null) montrer(o);
                } catch (JSONException e) {
                    etat.setText("Réponse illisible.");
                }
                boolean attend = o == null && SystemClock.elapsedRealtime() < patience;
                montrer(etat, p != null);
                if (p != null) etat.setText(attend ? "Le boîtier redémarre… Ne le débranche pas." : p);
                h.postDelayed(() -> demander("GET", "/api/maison", null), p != null && o != null ? 2 * RYTHME : RYTHME); // le temps de lire
            });
        }).start();
    }

    private void agir(String quoi, JSONObject o) {
        demander("POST", "/api/maison/" + quoi, o);
    }

    private static JSONObject id(JSONObject o) {
        return new JSONObject(Collections.singletonMap("id", o.optLong("id")));
    }

    private void montrer(JSONObject o) throws JSONException {
        JSONArray l = o.getJSONArray("appareils"), d = o.getJSONArray("demandes");
        long moi = o.getLong("moi");
        StringBuilder cle = new StringBuilder(d.toString()).append(o.opt("relais")).append(o.opt("boitier")).append(o.opt("creneau")).append(envoi).append(maj == null ? null : maj.version).append(chercheRatee).append(o.opt("appli"));
        Sauvegarde s = suivreSauvegarde(o.optString("sauvegarde"));
        cle.append(o.has("sauvegarde")).append(s == null ? 0 : s.date);
        for (int i = 0; i < l.length(); i++) cle.append(l.getJSONObject(i).getString("nom")).append(l.getJSONObject(i).getLong("id")).append(etatDe(l.getJSONObject(i), moi)).append('\n');
        if (cle.toString().equals(affiche)) return; // ne pas bouger sous le doigt
        affiche = cle.toString();
        voulue = o.optInt("appli");
        demandes.removeAllViews();
        for (int i = 0; i < d.length(); i++) {
            JSONObject x = d.getJSONObject(i);
            LinearLayout c = colonne(), boutons = ligne();
            c.setBackground(forme(this, getColor(R.color.carte), 22));
            c.setPadding(dp(16), dp(14), dp(16), dp(14));
            c.addView(texte("« " + x.getString("nom") + " » demande à rejoindre", 18, R.color.encre, true));
            c.addView(note("Accepte seulement si tu le reconnais. Il recevra toutes les alertes."));
            boutons.addView(pilule("Refuser", R.color.creux, R.color.encre, 17, () -> agir("refuser", id(x))), reste());
            boutons.addView(new android.view.View(this), dp(10), 1);
            boutons.addView(pilule("Accepter", R.color.marque, R.color.surMarque, 17, () -> agir("accepter", id(x))), reste());
            c.addView(boutons, large(10));
            demandes.addView(c, large(8));
        }
        appareils.removeAllViews();
        droits = o.optBoolean("droits"); // absent : boîtier d'avant le partage de la gestion
        int telephones = 0, gerants = 0;
        for (int i = 0; i < l.length(); i++) if (!"boitier".equals(l.getJSONObject(i).optString("genre"))) {
            telephones++;
            gerants += l.getJSONObject(i).optInt("gerant");
        }
        if (telephones > 1 && gerants < 2) appareils.addView(note(droits ? "⚠️ Un seul téléphone gère la maison. S'il est perdu, tu seras bloqué : touche « Modifier » sur un autre pour lui donner les droits." : "Un seul téléphone gère la maison. Pour en ajouter un deuxième, il faut une carte de boîtier plus récente."));
        secondaires = false;
        for (int i = 0; i < l.length(); i++) secondaires |= l.getJSONObject(i).optInt("distant") == 1;
        for (int i = 0; i < l.length(); i++) {
            JSONObject x = l.getJSONObject(i);
            LinearLayout r = ligne(), mots = colonne();
            mots.addView(texte(x.getString("nom"), 17, R.color.encre, true));
            mots.addView(note(etatDe(x, moi)));
            r.addView(mots, reste());
            r.addView(pilule("Modifier", R.color.creux, R.color.encre, 15, () -> modifier(x, x.optLong("id") == moi)));
            r.setPadding(0, dp(6), 0, dp(6));
            appareils.addView(r);
        }
        int previennent = 0;
        for (int i = 0; i < l.length(); i++) if ("telephone".equals(l.getJSONObject(i).optString("genre")) && l.getJSONObject(i).optInt("muet") == 0) previennent++;
        if (previennent == 0) appareils.addView(note("⚠️ Aucun téléphone ne reçoit les alertes. Dans les réglages d'un téléphone, touche « Recevoir à nouveau »."));
        if (o.optBoolean("plusieurs")) appareils.addView(pilule("Ajouter un autre boîtier", R.color.creux, R.color.encre, 17, this::ajouter), large(8)); // absent : boîtier trop ancien
        dehors.removeAllViews();
        if (o.has("relais")) montrerRelais(o.optJSONObject("relais")); // absent : boîtier d'avant les relais
        sauvegarde.removeAllViews();
        montrerSauvegarde(s, o.has("sauvegarde"), telephones == 1);
        boitier.removeAllViews();
        anciens = new StringBuilder();
        for (int i = 0; maj != null && i < l.length(); i++) {
            JSONObject x = l.getJSONObject(i);
            if ("telephone".equals(x.optString("genre")) && x.has("appli") && x.optInt("appli") < maj.appli) anciens.append(anciens.length() == 0 ? "" : ", ").append(x.getString("nom"));
        }
        montrerBoitier(o.optJSONObject("boitier"), o.optJSONObject("creneau"));
    }

    /** Un boîtier de plus, pour une autre pièce. */
    private void ajouter() {
        LinearLayout c = colonne();
        c.setPadding(dp(20), dp(8), dp(20), 0);
        EditText nom = champ(c, "Nom du boîtier", "Chambre", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        c.addView(note("Il écoute une autre pièce, et prévient les mêmes téléphones. L'alerte dit quel boîtier a entendu.\n\nIl lui faut un micro et la même carte que le premier."));
        new AlertDialog.Builder(this).setTitle("Ajouter un autre boîtier").setView(c).setNegativeButton("Annuler", null).setPositiveButton("Continuer", (d, i) -> {
            String n = nom.getText().toString().trim();
            startActivity(new Intent(this, MiseEnRouteActivity.class).putExtra(MiseEnRouteActivity.NOM, n.isEmpty() ? "Autre boîtier" : n));
        }).show();
    }

    /** Celle du boîtier. En retard sur ses réglages : ce téléphone la reprend. etat : vide pour un boîtier qui ne sait pas en faire. */
    private Sauvegarde suivreSauvegarde(String etat) {
        Sauvegarde s = Sauvegarde.actuelle(memoire);
        String a = memoire.adresse(), j = memoire.jeton();
        if (!etat.isEmpty() && (s == null || !s.etat.equals(etat))) new Thread(() -> sauver(a, j)).start();
        return s;
    }

    /** Sans gêner la suite : une mise à jour n'attend pas une sauvegarde. */
    private boolean sauver(String a, String j) {
        try {
            Sauvegarde.prendre(memoire, a, j);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private void montrerSauvegarde(Sauvegarde s, boolean sait, boolean seul) {
        TextView t = texte("Sauvegarde", 16, R.color.encre, true);
        t.setPadding(dp(4), dp(18), 0, dp(6));
        sauvegarde.addView(t);
        LinearLayout c = colonne();
        c.setBackground(forme(this, getColor(R.color.carte), 22));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        sauvegarde.addView(c, large(0));
        if (!sait) {
            c.addView(note("Ce boîtier ne sait pas encore faire de sauvegarde. Mets-le d'abord à jour."));
            return;
        }
        c.addView(texte(s == null ? "Pas encore faite" : "Faite le " + s.quand(), 17, R.color.encre, true));
        c.addView(note("Ce téléphone la garde, et la refait tout seul quand un réglage change. Si le boîtier tombe en panne, tu la remets sur un autre. Le mot de passe du Wi-Fi n'y est pas."));
        c.addView(pilule("Sauvegarder", R.color.creux, R.color.encre, 17, () -> {
            String a = memoire.adresse(), j = memoire.jeton();
            new Thread(() -> {
                boolean fait = sauver(a, j);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    android.widget.Toast.makeText(this, fait ? "Sauvegarde faite" : "Le boîtier ne répond pas. L'ancienne sauvegarde reste.", android.widget.Toast.LENGTH_LONG).show();
                    if (visible) demander("GET", "/api/maison", null);
                });
            }).start();
        }), large(10));
        c.addView(pilule("Remettre une sauvegarde", R.color.creux, R.color.encre, 17, () -> {
            if (seul && !Sauvegarde.autres(memoire).isEmpty()) Sauvegarde.proposer(this, this::commencer);
            else new AlertDialog.Builder(this).setTitle("Remettre une sauvegarde")
                    .setMessage("Une sauvegarde se remet sur un boîtier neuf. Débranche l'ancien, branche le nouveau, puis touche « Changer de boîtier » : ce téléphone te la proposera.\n\nLes autres téléphones n'auront rien à refaire.")
                    .setNegativeButton("Plus tard", null).setPositiveButton("Changer de boîtier", (d, i) -> startActivity(new Intent(this, MaisonActivity.class))).show();
        }), large(8));
    }

    /** b : null pour un boîtier d'avant les mises à jour par l'appli. creneau : null s'il ne laisse pas encore choisir ses heures. */
    private void montrerBoitier(JSONObject b, JSONObject creneau) {
        boolean sait = b != null && !b.isNull("maj") && !b.isNull("version");
        if (b == null || b.isNull("version")) return;
        JSONObject e = sait ? b.optJSONObject("maj").optJSONObject("etat") : null;
        String version = sait ? b.optString("version") : "", etape = e == null ? "" : e.optString("etape");
        boolean neuve = sait && maj != null && MiseAJour.plusRecente(maj.version, version), charge = etape.equals("telecharge"), encours = charge || etape.equals("essai");
        boolean auto = sait && b.optJSONObject("maj").optBoolean("telecharge"), seul = auto && !(e != null && e.optBoolean("reseau"));
        if (encours) patience = SystemClock.elapsedRealtime() + 5 * 60_000;
        TextView t = texte("Programme du boîtier", 16, R.color.encre, true);
        t.setPadding(dp(4), dp(18), 0, dp(6));
        boitier.addView(t);
        LinearLayout c = colonne();
        c.setBackground(forme(this, getColor(R.color.carte), 22));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        boitier.addView(c, large(0));
        if (!sait) {
            c.addView(note("Ce boîtier ne sait pas se mettre à jour par l'appli. Il faut lui copier une carte plus récente, une dernière fois."));
            return;
        }
        c.addView(texte(encours || envoi != null ? "Mise à jour en cours…" : neuve ? "Mise à jour " + maj.version + " prête" : maj != null ? "À jour" : "Version " + version, 17, R.color.encre, true));
        if (encours || envoi != null) {
            suivi = note(envoi != null ? envoi : charge ? "Le boîtier télécharge. Ne le débranche pas." : "Le boîtier vérifie que tout marche. Ne le débranche pas.");
            c.addView(suivi);
            return;
        }
        if (etape.equals("rate")) c.addView(note("⚠️ La dernière mise à jour n'a pas marché. Le boîtier a remis tout seul la version d'avant."));
        else if (etape.equals("refus")) c.addView(note("⚠️ " + e.optString("raison") + (e.optBoolean("reseau") ? " Ce téléphone peut le faire à sa place : touche le bouton." : "")));
        if (maj != null) c.addView(note("Version " + version));
        else if (chercheRatee) c.addView(note("Impossible de chercher une mise à jour : pas d'internet sur ce téléphone."));
        if (auto) c.addView(note(Creneau.phrase(creneau)));
        if (neuve && maj.appli > BuildConfig.VERSION_CODE) c.addView(note("⚠️ Mets d'abord à jour l'appli de ce téléphone."));
        else if (neuve && voulue > 0) c.addView(note("Le boîtier attend que les téléphones marqués « Appli trop ancienne » soient à jour."));
        if (neuve && maj.appli <= BuildConfig.VERSION_CODE) c.addView(pilule("Mettre à jour le boîtier", R.color.marque, R.color.surMarque, 17, () -> confirmerMaj(seul)), large(10));
        if (auto && creneau != null) c.addView(pilule("Choisir quand", R.color.creux, R.color.encre, 17, () -> Creneau.changer(this, creneau, () -> demander("GET", "/api/maison", null))), large(8));
    }

    private void confirmerMaj(boolean seul) {
        new AlertDialog.Builder(this).setTitle("Mettre à jour le boîtier ?")
                .setMessage("Il ne préviendra plus les téléphones le temps de redémarrer. Ne le débranche pas.\n\nLe Wi-Fi, les téléphones et les réglages restent. Si ça ne marche pas, il remet la version d'avant." + (anciens.length() == 0 ? "" : "\n\n⚠️ Appli trop ancienne sur : " + anciens + ". Mets-la d'abord à jour, sinon ce téléphone risque de ne plus recevoir les alertes."))
                .setNegativeButton("Plus tard", null).setPositiveButton("Mettre à jour", (d, i) -> lancerMaj(seul)).show();
    }

    private void lancerMaj(boolean seul) {
        if (envoi != null) return;
        String a = memoire.adresse(), j = memoire.jeton();
        envoi = "Un instant…";
        demander("GET", "/api/maison", null);
        new Thread(() -> {
            String erreur = null;
            try {
                sauver(a, j);
                MajBoitier.lancer(a, j, seul, t -> runOnUiThread(() -> {
                    if (envoi == null || isDestroyed()) return;
                    envoi = t;
                    if (suivi != null) suivi.setText(t);
                }));
            } catch (Serveur.Refus e) {
                erreur = e.getMessage();
            } catch (IOException | RuntimeException e) {
                erreur = "Ça s'est coupé. Rien n'a changé, recommence.";
            }
            String p = erreur;
            runOnUiThread(() -> { // pas « h » : il est vidé à chaque demande
                envoi = null;
                if (isDestroyed()) return;
                if (p == null) patience = SystemClock.elapsedRealtime() + 5 * 60_000;
                else new AlertDialog.Builder(this).setMessage(p).setPositiveButton("D'accord", null).show();
                if (visible) demander("GET", "/api/maison", null);
            });
        }).start();
    }

    /** r : null sans relais. */
    private void montrerRelais(JSONObject r) {
        TextView t = texte("Hors de la maison", 16, R.color.encre, true);
        t.setPadding(dp(4), dp(18), 0, dp(6));
        dehors.addView(t);
        LinearLayout c = colonne();
        c.setBackground(forme(this, getColor(R.color.carte), 22));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(texte(r == null ? "Pas de relais" : r.optBoolean("relie") ? "Relais branché" : "⚠️ Relais injoignable", 17, R.color.encre, true));
        c.addView(note(r == null ? "Les alertes arrivent seulement à la maison. Un relais les fait suivre partout, sans pouvoir les lire." : r.optString("adresse").replaceFirst("^https?://", "") + "\nIl sert quand un téléphone n'est pas à la maison. Chaque téléphone l'apprend à la maison, tout seul."));
        c.addView(pilule(r == null ? "Ajouter un relais" : "Modifier le relais", R.color.creux, R.color.encre, 17, () -> modifierRelais(r != null)), large(10));
        dehors.addView(c, large(0));
    }

    private void modifierRelais(boolean deja) {
        LinearLayout c = colonne();
        c.setPadding(dp(20), dp(8), dp(20), 0);
        EditText l = champ(c, "Lien du relais", "https://…/#…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        l.setText(lien);
        c.addView(note("Il est donné par la personne qui tient le relais. Ce lien est secret."));
        AlertDialog[] ouvert = new AlertDialog[1];
        c.addView(pilule("Scanner son QR code", R.color.creux, R.color.encre, 17, () -> {
            ouvert[0].dismiss();
            startActivityForResult(new Intent(this, ScannerActivity.class).putExtra(ScannerActivity.RELAIS, true), deja ? RELAIS_CHANGE : RELAIS_NEUF);
        }), large(10));
        if (!deja) c.addView(guide("Comment installer un relais", "relais-pour-être-prévenu-dehors"), large(8));
        AlertDialog.Builder d = new AlertDialog.Builder(this).setView(c).setNegativeButton("Annuler", null).setPositiveButton("Enregistrer", (a, i) -> {
            lien = l.getText().toString().trim();
            if (!lien.isEmpty()) regler(lien);
        });
        if (deja) d.setNeutralButton("Enlever", (a, i) -> new AlertDialog.Builder(this)
                .setMessage("Enlever le relais ? Hors de la maison, plus aucune alerte n'arrivera.").setNegativeButton("Annuler", null)
                .setPositiveButton("Enlever", (a2, i2) -> regler("")).show());
        ouvert[0] = d.show();
    }

    /** Le lien lu est montré : rien ne change avant « Enregistrer ». */
    @Override
    protected void onActivityResult(int n, int r, Intent i) {
        super.onActivityResult(n, r, i);
        if (r != RESULT_OK || i == null || n != RELAIS_NEUF && n != RELAIS_CHANGE) return;
        lien = i.getStringExtra(ScannerActivity.RELAIS);
        modifierRelais(n == RELAIS_CHANGE);
    }

    private void regler(String lien) {
        etat.setText("Un instant…");
        montrer(etat, true);
        agir("relais", new JSONObject(Collections.singletonMap("lien", lien)));
    }

    private String etatDe(JSONObject x, long moi) {
        boolean boitier = "boitier".equals(x.optString("genre")), ecoute = boitier || x.optInt("ecoute") == 1;
        boolean coupe = x.optInt("oreille") == 2;
        String e = coupe ? (x.optInt("passif") == 1 ? "Micro coupé" : x.optInt("absent") == 1 ? "⚠️ Ne répond plus" : "Coupure du micro…") : x.optInt("passif") == 1 && x.optInt("muni") == 1 ? "Le micro redémarre…" : x.optInt("passif") == 1 ? "Sans micro, relie les téléphones" : !ecoute ? (x.optInt("muet") == 1 ? "Ne reçoit pas les alertes" : "Reçoit les alertes") : x.isNull("vu") ? "Pas encore démarré" : x.optInt("absent") == 1 ? "⚠️ Ne répond plus" : x.optInt("micro") == 0 ? "⚠️ Micro en panne" : x.optInt("muet") == 1 ? "Écoute, ne reçoit pas les alertes" : "Écoute";
        return (x.optLong("id") == moi ? "Ce téléphone · " : boitier ? secondaires && x.optInt("distant") == 0 ? "Boîtier principal · " : "Boîtier · " : "") + (x.optInt("gerant") == 1 ? "Gère la maison · " : "") + (!boitier && x.has("appli") && x.optInt("appli") < voulue ? "⚠️ Appli trop ancienne · " : "") + e;
    }

    private void micro(JSONObject x, boolean coupe) {
        try {
            agir("micro", id(x).put("coupe", coupe));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void modifier(JSONObject x, boolean moi) {
        LinearLayout c = colonne();
        c.setPadding(dp(20), dp(8), dp(20), 0);
        EditText nom = champ(c, "Nom", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        nom.setText(x.optString("nom"));
        AlertDialog.Builder d = new AlertDialog.Builder(this).setView(c).setNegativeButton("Annuler", null).setPositiveButton("Renommer", (a, i) -> {
            String n = nom.getText().toString().trim();
            try {
                if (!n.isEmpty()) agir("renommer", id(x).put("nom", n));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        });
        boolean loin = x.optInt("distant") == 1;
        if (!moi && (loin || !"boitier".equals(x.optString("genre")))) d.setNeutralButton("Retirer", (a, i) -> new AlertDialog.Builder(this)
                .setMessage("Retirer « " + x.optString("nom") + " » ? " + (loin ? "Il ne préviendra plus personne. Pour t'en resservir, débranche-le et rebranche-le." : "Il ne recevra plus aucune alerte.")).setNegativeButton("Annuler", null)
                .setPositiveButton("Retirer", (a2, i2) -> agir("retirer", id(x))).show());
        AlertDialog fenetre = d.create();
        if (droits && (x.optInt("muni") == 1 || x.optInt("oreille") == 2)) {
            boolean coupe = x.optInt("oreille") == 2;
            c.addView(pilule(coupe ? "Rallumer le micro" : "Couper le micro", R.color.creux, R.color.encre, 16, () -> {
                fenetre.dismiss();
                if (coupe) micro(x, false);
                else new AlertDialog.Builder(this).setTitle("Couper le micro ?").setMessage("« " + x.optString("nom") + " » n'entendra plus rien, même une alarme. Il continue de relier les téléphones.\n\nVérifie qu'un téléphone ou un autre boîtier écoute.")
                        .setNegativeButton("Annuler", null).setPositiveButton("Couper", (a, i) -> micro(x, true)).show();
            }), large(12));
        }
        if (droits && !moi && !"boitier".equals(x.optString("genre"))) {
            boolean gere = x.optInt("gerant") == 1;
            c.addView(pilule(gere ? "Ne plus le laisser gérer" : "Le laisser gérer la maison", R.color.creux, R.color.encre, 16, () -> {
                fenetre.dismiss();
                new AlertDialog.Builder(this).setMessage(gere ? "« " + x.optString("nom") + " » ne pourra plus gérer la maison. Il recevra toujours les alertes."
                                : "« " + x.optString("nom") + " » pourra tout faire : accepter ou retirer des appareils, même ce téléphone.")
                        .setNegativeButton("Annuler", null).setPositiveButton(gere ? "Enlever les droits" : "Donner les droits", (a, i) -> {
                            try {
                                agir("gerant", id(x).put("oui", !gere));
                            } catch (JSONException e) {
                                throw new IllegalStateException(e);
                            }
                        }).show();
            }), large(12));
        }
        fenetre.show();
    }
}
