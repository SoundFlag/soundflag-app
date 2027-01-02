package io.github.soundflag.app;

import android.app.AlertDialog;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

/** Quand le boîtier s'installe ses mises à jour : tout seul, dans un créneau de deux heures, ou jamais sans qu'on le demande. */
final class Creneau {
    /** De 2 h à 4 h, si la personne ne change rien. */
    private static final int DEPART = 2 * 60, DUREE = 2 * 60, JOURNEE = 24 * 60;

    private boolean auto;
    private int debut;

    private Creneau(JSONObject o) {
        auto = o.optBoolean("auto", true);
        debut = o.optInt("debut", DEPART);
    }

    /** « 2 h », ou « 2 h 30 ». */
    private static String heure(int m) {
        m %= JOURNEE;
        return m / 60 + " h" + (m % 60 == 0 ? "" : String.format(java.util.Locale.ROOT, " %02d", m % 60));
    }

    /** o : ce que dit le boîtier, ou null s'il est trop ancien pour qu'on choisisse. */
    static String phrase(JSONObject o) {
        if (o == null) return "Il se met à jour tout seul, la nuit.";
        if (!o.optBoolean("auto", true)) return "Rien ne s'installe tout seul. Ce téléphone te prévient quand une nouvelle version existe : les corrections de sécurité attendent ton geste.";
        return "Il se met à jour tout seul, entre " + heure(o.optInt("debut")) + " et " + heure(o.optInt("fin")) + ".";
    }

    /** À la première mise en route : demande, sauf si le choix est déjà fait, par exemple dans une sauvegarde. Un boîtier muet ou ancien n'arrête rien. */
    static void proposer(Ecran e, Runnable suite) {
        String a = e.memoire.adresse(), j = e.memoire.jeton();
        if (!Maison.est(a)) {
            suite.run();
            return;
        }
        new Thread(() -> {
            JSONObject c = null;
            try {
                c = Serveur.demander(a, j, "GET", "/api/maison", null).optJSONObject("creneau");
            } catch (IOException | RuntimeException x) {
                // on continue sans : il garde ses heures de départ
            }
            JSONObject o = c;
            e.runOnUiThread(() -> {
                if (e.isDestroyed()) return;
                if (o == null || o.optBoolean("choisi")) suite.run();
                else new Creneau(o).demander(e, a, j, false, suite);
            });
        }).start();
    }

    /** Depuis « Gérer la maison ». */
    static void changer(Ecran e, JSONObject o, Runnable suite) {
        new Creneau(o).demander(e, e.memoire.adresse(), e.memoire.jeton(), true, suite);
    }

    private void demander(Ecran e, String adresse, String jeton, boolean annulable, Runnable suite) {
        LinearLayout c = e.colonne();
        c.setPadding(e.dp(20), e.dp(12), e.dp(20), 0);
        TextView quoi = e.note("");
        Button[] heures = new Button[1];
        Runnable montrer = () -> {
            quoi.setText(auto ? "Le boîtier installe seul les nouvelles versions, à un moment de ce créneau. Cela prend environ 5 minutes, pendant lesquelles il peut ne pas prévenir."
                    : "Rien ne s'installe tout seul. Ce téléphone te prévient quand une version existe, et tu touches pour l'installer.\n\nLes corrections de sécurité attendent aussi ton geste.");
            heures[0].setText("De " + heure(debut) + " à " + heure(debut + DUREE));
            Ecran.montrer(heures[0], auto);
        };
        heures[0] = e.pilule("", R.color.creux, R.color.encre, 17, () -> {
            String[] l = new String[24];
            for (int i = 0; i < l.length; i++) l[i] = "De " + heure(i * 60) + " à " + heure(i * 60 + DUREE);
            new AlertDialog.Builder(e).setTitle("Quand l'installer ?").setItems(l, (d, i) -> {
                debut = i * 60;
                montrer.run();
            }).show();
        });
        c.addView(e.choix("Mises à jour du boîtier", new String[] {"Automatiques", "À la main"}, auto ? 0 : 1, n -> {
            auto = n == 0;
            montrer.run();
        }), e.large(0));
        c.addView(heures[0], e.large(10));
        c.addView(quoi, e.large(10));
        montrer.run();
        if (!annulable) c.addView(e.note("Tu pourras changer dans « Gérer la maison »."), e.large(8));
        AlertDialog.Builder d = new AlertDialog.Builder(e).setTitle("Mises à jour du boîtier").setView(c).setCancelable(annulable)
                .setPositiveButton("Enregistrer", (x, i) -> enregistrer(e, adresse, jeton, suite));
        if (annulable) d.setNegativeButton("Annuler", null);
        d.show();
    }

    private void enregistrer(Ecran e, String adresse, String jeton, Runnable suite) {
        new Thread(() -> {
            String erreur = null;
            try {
                Serveur.demander(adresse, jeton, "POST", "/api/maison/creneau", new JSONObject().put("auto", auto).put("debut", debut));
            } catch (Serveur.Refus x) {
                erreur = x.getMessage();
            } catch (IOException | JSONException | RuntimeException x) {
                erreur = "Le boîtier n'a pas répondu. Choisis les mises à jour plus tard, dans « Gérer la maison ».";
            }
            String p = erreur;
            e.runOnUiThread(() -> {
                if (e.isDestroyed()) return;
                if (p != null) Toast.makeText(e, p, Toast.LENGTH_LONG).show();
                suite.run();
            });
        }).start();
    }
}
