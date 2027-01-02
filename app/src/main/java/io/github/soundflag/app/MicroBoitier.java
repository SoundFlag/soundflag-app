package io.github.soundflag.app;

import android.app.AlertDialog;
import android.widget.Toast;
import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Le micro d'un boîtier : la personne choisit s'il écoute. Coupé, le boîtier relie seulement les téléphones. */
final class MicroBoitier {
    private MicroBoitier() {}

    /** À la mise en route : demande si le boîtier a un micro, et que rien n'est encore choisi. Un boîtier muet ou ancien n'arrête rien. */
    static void proposer(Ecran e, Runnable suite) {
        String a = e.memoire.adresse(), j = e.memoire.jeton();
        if (!Maison.est(a)) {
            suite.run();
            return;
        }
        new Thread(() -> {
            JSONObject b = null;
            try {
                JSONArray l = Serveur.demander(a, j, "GET", "/api/maison", null).getJSONArray("appareils");
                for (int i = 0; i < l.length(); i++) {
                    JSONObject x = l.getJSONObject(i);
                    if ("boitier".equals(x.optString("genre")) && x.optInt("distant") == 0 && x.optInt("muni") == 1 && x.optInt("oreille") == 0) b = x;
                }
            } catch (IOException | JSONException | RuntimeException x) {
                // on continue sans : le choix reste possible dans « Gérer la maison »
            }
            JSONObject o = b;
            e.runOnUiThread(() -> {
                if (e.isDestroyed()) return;
                if (o == null) suite.run();
                else new AlertDialog.Builder(e).setTitle("Ce boîtier a un micro").setCancelable(false)
                        .setMessage("Il peut écouter la maison et prévenir les téléphones. Rien n'est enregistré.\n\nSi tu le coupes, le boîtier relie seulement les téléphones : l'un d'eux doit écouter.\n\nTu pourras changer dans « Gérer la maison ».")
                        .setNegativeButton("Couper le micro", (d, i) -> regler(e, a, j, o.optLong("id"), true, suite))
                        .setPositiveButton("Le laisser écouter", (d, i) -> regler(e, a, j, o.optLong("id"), false, suite)).show();
            });
        }).start();
    }

    private static void regler(Ecran e, String adresse, String jeton, long id, boolean coupe, Runnable suite) {
        new Thread(() -> {
            boolean rate = false;
            try {
                Serveur.demander(adresse, jeton, "POST", "/api/maison/micro", new JSONObject().put("id", id).put("coupe", coupe));
            } catch (IOException | JSONException | RuntimeException x) {
                rate = true;
            }
            boolean r = rate;
            e.runOnUiThread(() -> {
                if (e.isDestroyed()) return;
                if (r) Toast.makeText(e, "Le micro n'a pas changé. Recommence dans « Gérer la maison ».", Toast.LENGTH_LONG).show();
                suite.run();
            });
        }).start();
    }
}
