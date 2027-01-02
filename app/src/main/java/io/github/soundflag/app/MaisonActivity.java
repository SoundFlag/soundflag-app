package io.github.soundflag.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Ajouter un boîtier : on le cherche sur le Wi-Fi. Le premier téléphone relié gère la maison. */
public class MaisonActivity extends Ecran {
    private static final long DUREE = 15_000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, LinearLayout> cartes = new HashMap<>();
    private LinearLayout liste;
    private TextView etat;
    private EditText nom, hote;
    private Recherche recherche;
    private boolean occupe;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Serveur.reseaux = getSystemService(ConnectivityManager.class);
        entete("Ajouter un boîtier", true);
        section("Boîtier tout neuf ?");
        LinearLayout c = carte();
        c.addView(note("Il n'est pas encore sur ton Wi-Fi. Ce téléphone va l'y mettre."));
        c.addView(pilule("Mettre en route", R.color.marque, R.color.surMarque, 17, () -> {
            startActivity(new Intent(this, MiseEnRouteActivity.class));
            finish();
        }), large(8));
        c.addView(guide("Pas encore de boîtier ? Voir comment faire", "installer-en-3-étapes"), large(8));
        section("Boîtier déjà sur ton Wi-Fi ?");
        c = carte();
        nom = champ(c, "Nom de ce téléphone", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (b == null) nom.setText(memoire.nom());
        etat = texte("", 16, R.color.discret, true);
        page.addView(etat, large(12));
        liste = colonne();
        page.addView(liste);
        page.addView(pilule("Chercher encore", R.color.carte, R.color.encre, 17, this::chercher), large(10));
        section("Il n'apparaît pas ?");
        c = carte();
        c.addView(note("Évite le Wi-Fi « invité » de la box : il sépare les appareils. Tu peux aussi taper l'adresse du boîtier."));
        hote = champ(c, "Adresse du boîtier", "192.168.1.20:8080", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        c.addView(pilule("Essayer cette adresse", R.color.creux, R.color.encre, 17, this::taper), large(8));
    }

    @Override
    protected void onStart() {
        super.onStart();
        chercher();
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacksAndMessages(null);
        if (recherche != null) recherche.arreter();
    }

    private void chercher() {
        if (occupe) return;
        h.removeCallbacksAndMessages(null);
        if (recherche != null) recherche.arreter();
        cartes.clear();
        liste.removeAllViews();
        if (!Maison.possible()) {
            etat.setText("Ce téléphone n'est pas sur un Wi-Fi.");
            return;
        }
        etat.setText("Recherche…");
        recherche = new Recherche(this, DUREE, (x, a) -> saluer(x, a, false));
        h.postDelayed(() -> {
            if (cartes.isEmpty() && !occupe) etat.setText("Aucun boîtier trouvé.");
        }, DUREE);
    }

    private void taper() {
        String x = Maison.verifierHote(hote.getText().toString());
        if (x == null) {
            hote.setError("Adresse incorrecte. Exemple : 192.168.1.20:8080");
            return;
        }
        etat.setText("Connexion…");
        saluer(x, null, true);
    }

    /** annonce : l'adresse durable que le boîtier annonce sur le réseau, ou null si on a tapé la sienne. */
    private void saluer(String x, String annonce, boolean tape) {
        new Thread(() -> {
            try {
                Maison.Trouve t = Maison.saluer(x);
                runOnUiThread(() -> montrer(t));
            } catch (Maison.Muet e) {
                Sauvegarde.Second s = Sauvegarde.second(memoire, x);
                if (s != null) {
                    boolean principal = Maison.estIci(s.maison.adresse, s.maison.jeton);
                    runOnUiThread(() -> montrerSecond(s, x, principal));
                    return;
                }
                runOnUiThread(() -> {
                    if (annonce != null) montrer(new Maison.Trouve(annonce, x, "pris"));
                    else if (!occupe && !isDestroyed()) etat.setText("S'il y a un boîtier à cette adresse, il a déjà un téléphone. Sur celui-ci : Réglages, Appareils de la maison, «\u00a0Ajouter un téléphone\u00a0». Puis scanne son QR code.");
                });
            } catch (IOException | RuntimeException e) {
                if (tape) runOnUiThread(() -> etat.setText(e instanceof Serveur.Refus ? e.getMessage() : "Rien ne répond à cette adresse."));
            }
        }).start();
    }

    private void montrer(Maison.Trouve t) {
        if (occupe || isDestroyed()) return;
        etat.setText("Boîtier trouvé");
        LinearLayout c = cartes.get(t.adresse);
        if (c == null) {
            c = colonne();
            c.setBackground(forme(this, getColor(R.color.carte), 22));
            c.setPadding(dp(16), dp(14), dp(16), dp(14));
            liste.addView(c, large(8));
            cartes.put(t.adresse, c);
        }
        c.removeAllViews();
        c.addView(texte(Maison.nom(t.adresse), 19, R.color.encre, true));
        boolean connu = t.adresse.equals(memoire.adresse());
        if (t.etat.equals("neuf")) { // même numéro, mais plus aucun téléphone : il a été remis à zéro
            c.addView(note(connu ? "Il a été remis à zéro. Relie-le à nouveau : ce téléphone le gérera. Tes réglages restent." : memoire.jeton() == null ? "Il est neuf : ce téléphone le gérera." : "Il est neuf. Il remplacera le serveur ou le boîtier actuel de ce téléphone. Tes réglages restent."));
            c.addView(pilule("Relier ce boîtier", R.color.marque, R.color.surMarque, 17, () -> relier(t)), large(10));
        } else if (connu) c.addView(note("Ce téléphone est déjà relié à ce boîtier."));
        else if (t.etat.equals("attente")) c.addView(note("Débranche-le, rebranche-le, puis touche «\u00a0Chercher encore\u00a0»."));
        else {
            c.addView(note("Il a déjà un téléphone. Sur celui-ci : Réglages, Appareils de la maison, «\u00a0Ajouter un téléphone\u00a0». Puis scanne son QR code."));
            c.addView(pilule("Scanner un QR code", R.color.marque, R.color.surMarque, 17, () -> startActivity(new Intent(this, ScannerActivity.class))), large(10));
        }
    }

    /** principal : le boîtier principal répond, il n'y a rien à remplacer. */
    private void montrerSecond(Sauvegarde.Second s, String x, boolean principal) {
        if (occupe || isDestroyed()) return;
        etat.setText("Boîtier trouvé");
        LinearLayout c = cartes.get(x);
        if (c == null) {
            c = colonne();
            c.setBackground(forme(this, getColor(R.color.carte), 22));
            c.setPadding(dp(16), dp(14), dp(16), dp(14));
            liste.addView(c, large(8));
            cartes.put(x, c);
        }
        c.removeAllViews();
        c.addView(texte(s.nom, 19, R.color.encre, true));
        if (principal) {
            c.addView(note("Il fait partie de ta maison, et prévient le boîtier principal."));
            return;
        }
        c.addView(note("Il fait partie de ta maison, mais le boîtier principal ne répond pas. S'il est en panne, celui-ci peut prendre sa place."));
        c.addView(pilule("En faire le boîtier principal", R.color.marque, R.color.surMarque, 17, () -> new AlertDialog.Builder(this).setTitle("« " + s.nom + " » devient le principal ?")
                .setMessage("Ta sauvegarde du " + s.maison.quand() + " y sera remise. Les autres téléphones et boîtiers n'ont rien à refaire.\n\nL'ancien boîtier principal ne servira plus : débranche-le d'abord.")
                .setNegativeButton("Annuler", null).setPositiveButton("Continuer", (d, i) -> reprendre(s, x)).show()), large(10));
    }

    private void reprendre(Sauvegarde.Second s, String x) {
        if (occupe) return;
        occupe = true;
        etat.setText("Un instant…");
        new Thread(() -> {
            String erreur = null;
            try {
                Maison.hote(Maison.SECOND, x);
                s.maison.remettre(memoire, Maison.SECOND, s.secret);
            } catch (Serveur.Refus e) {
                erreur = e.getMessage();
            } catch (IOException | RuntimeException e) {
                erreur = "Le boîtier n'a pas répondu. Réessaie.";
            }
            String fin = erreur;
            runOnUiThread(() -> {
                occupe = false;
                if (fin != null) etat.setText(fin);
                else Creneau.proposer(this, this::commencer);
            });
        }).start();
    }

    private void relier(Maison.Trouve t) {
        if (occupe) return;
        occupe = true;
        etat.setText("Connexion…");
        String n = nom.getText().toString().trim();
        memoire.texte("nom-ici", n);
        new Thread(() -> {
            String erreur = null;
            try {
                memoire.relier(t.adresse, Maison.reclamer(t, n.isEmpty() ? "Téléphone" : n));
            } catch (Serveur.Refus e) {
                erreur = e.getMessage();
            } catch (IOException | RuntimeException e) {
                erreur = "Le boîtier n'a pas répondu. Réessaie.";
            }
            String fin = erreur;
            runOnUiThread(() -> {
                occupe = false;
                if (fin != null) etat.setText(fin);
                else Sauvegarde.proposer(this, () -> MicroBoitier.proposer(this, () -> Creneau.proposer(this, this::commencer)));
            });
        }).start();
    }
}
