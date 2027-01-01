package io.github.soundflag.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** « Qui écoute ? » : le micro de ce téléphone, et les appareils qu'il suit. */
public class OreillesActivity extends Ecran {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Qui écoute ?", true);
        boolean relie = memoire.jeton() != null;

        section("Ce téléphone");
        LinearLayout c = carte(), plus = colonne();
        boolean[] pret = {false};
        option(c, "Écouter avec ce téléphone", "ecoute-ici", false, () -> {
            montrer(plus, memoire.ecouteIci());
            if (!pret[0]) return; // simple affichage
            if (memoire.ecouteIci() && !EcouteService.micPermis(this)) autoriserMicro();
            appliquer();
        });
        c.addView(note("Le son n'est ni enregistré, ni envoyé : il est reconnu dans le téléphone."));
        c.addView(plus);
        if (relie) {
            option(plus, "Prévenir aussi les autres", "relais", true, () -> {
                if (pret[0]) appliquer();
            });
            plus.addView(note("Les autres téléphones et les boîtiers reçoivent ce qu'il entend."));
        }
        TextView t = note("Sons à reconnaître ici. L'alarme l'est toujours.");
        t.setPadding(0, dp(12), 0, dp(2));
        plus.addView(t);
        for (Son s : Son.values()) if (s != Son.ALARME && Detecteur.connait(s)) option(plus, s.nom, "ici-" + s.cle(), true, null);
        t = note("Pose-le dans la pièce, branché si possible : il use plus de batterie. Il n'entend pas bien dans une poche, ni pendant un appel."
                + " Après un redémarrage du téléphone, ouvre l'appli pour reprendre l'écoute.");
        t.setPadding(0, dp(10), 0, dp(4));
        plus.addView(t);

        section("Autres appareils");
        c = carte();
        JSONArray l = memoire.boitiers();
        int autres = 0;
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null || o.optBoolean("moi") || o.optLong("id") == 0) continue;
            autres++;
            option(c, o.optString("nom"), "suit-" + o.optLong("id"), true, () -> {
                if (pret[0]) appliquer();
            });
        }
        c.addView(note(autres > 0 ? "Éteint : ce téléphone ignore ses alertes, sauf l'alarme."
                : relie ? "Aucun pour l'instant. On les ajoute depuis la page de gestion." : "Il faut un serveur pour utiliser un boîtier, ou d'autres téléphones."));
        if (!relie) c.addView(pilule("Relier à un serveur", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, RelierActivity.class))), large(8));
        pret[0] = true;
    }

    private void appliquer() {
        if (memoire.utile()) EcouteService.lancer(this, null);
        else stopService(new Intent(this, EcouteService.class));
    }

    @Override
    protected void onResume() {
        super.onResume();
        EcouteService.lancer(this, null); // le micro vient peut-être d'être autorisé
    }
}
