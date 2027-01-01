package io.github.soundflag.app;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONException;
import org.json.JSONObject;

/** Deux cas à ne pas confondre : le son a été mal reconnu, ou il a été bien reconnu mais on n'en veut pas maintenant. */
public class FausseActivity extends Ecran {
    private Message m;

    static Intent pour(Context c, Message m) {
        // L'adresse ne sert qu'à distinguer deux notifications.
        return new Intent(c, FausseActivity.class).setData(Uri.parse("son:" + m.id)).putExtra("message", m.toString());
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            m = Message.lire(String.valueOf(getIntent().getStringExtra("message")));
        } catch (JSONException e) {
            m = null;
        }
        if (m == null || !m.corrigeable()) {
            finish();
            return;
        }
        getSystemService(NotificationManager.class).cancel("son", (int) m.id);
        entete("Fausse alerte ou pause", true);
        LinearLayout c = carte(), l = ligne(), mots = colonne();
        l.addView(pastille(m.son.icone, m.son.couleur));
        mots.addView(texte(m.titre, 17, R.color.encre, true));
        mots.addView(note(EcouteService.detail(m)));
        l.addView(mots, reste());
        c.addView(l);

        section("Ce n'était pas ce son");
        c = carte();
        String empeche = empeche();
        if (empeche != null) c.addView(note(empeche));
        else {
            c.addView(note("L'écoute sera un peu plus exigeante avant d'annoncer « " + m.son.nom + " »."
                    + (m.son == Son.ALARME ? " Une vraie alarme préviendra toujours, mais quelques secondes plus tard." : "")));
            TextView t = texte("⚠️ Attention : si c'était vraiment ce son, ne touche pas ce bouton. Il serait ensuite moins bien reconnu.", 15, R.color.alerteEncre, true);
            t.setBackground(forme(this, getColor(R.color.alerteFond), 14));
            t.setPadding(dp(12), dp(10), dp(12), dp(10));
            c.addView(t, large(8));
            c.addView(pilule("C'était une fausse alerte", R.color.marque, R.color.surMarque, 17, this::fausse), large(10));
        }

        section("C'était bien ça, mais pas maintenant");
        c = carte();
        if (!m.son.reglable()) c.addView(note("Une alarme ne se met pas en pause."));
        else {
            c.addView(note("Mets ce son en pause sur ce téléphone. La détection ne change pas, et les autres téléphones sont toujours prévenus."));
            LinearLayout un = ligne(), deux = ligne();
            long t = System.currentTimeMillis();
            pause(un, "30 min", t + 30 * 60_000);
            pause(un, "1 heure", t + 60 * 60_000);
            pause(deux, "3 heures", t + 180 * 60_000);
            pause(deux, "Jusqu'au matin", memoire.demainMatin());
            c.addView(un, large(8));
            c.addView(deux, large(8));
        }
        page.addView(pilule("Réglages avancés de la détection", R.color.carte, R.color.encre, 16, () -> startActivity(new Intent(this, FinesseActivity.class))), large(16));
    }

    /** Pourquoi on ne peut pas régler, ou null. */
    private String empeche() {
        if (memoire.fausse(m)) return "C'est déjà noté.";
        if (m.ici()) return memoire.finesse(m.son) >= Detecteur.STRICT ? PLUS_STRICT : null;
        JSONObject o = m.id > 0 ? FinesseActivity.appareil(memoire, m.appareil) : null;
        if (o == null) return "« " + m.de + " » n'écoute plus : rien à régler.";
        if (!o.has("finesse")) return "« " + m.de + " » doit d'abord être mis à jour.";
        return o.optJSONObject("finesse") != null && o.optJSONObject("finesse").optInt(m.son.cle(), Detecteur.NORMAL) >= Detecteur.STRICT ? PLUS_STRICT : null;
    }

    static final String COMPRIS = "Compris. La détection sera plus exigeante.";
    private static final String PLUS_STRICT = "Ce son est déjà au réglage le plus strict.";

    private void fausse() {
        if (m.ici()) {
            memoire.noterFausse(m);
            memoire.finesse(m.son, memoire.finesse(m.son) + 1);
            EcouteService.lancer(this, null);
            fini(COMPRIS);
        } else { // le service dira si l'autre appareil l'a bien reçu
            EcouteService.regler(this, m.appareil, m.son, -1, m.id);
            finish();
        }
    }

    private void pause(LinearLayout ou, String nom, long fin) {
        LinearLayout.LayoutParams p = reste();
        p.setMargins(dp(3), 0, dp(3), 0);
        ou.addView(pilule(nom, R.color.creux, R.color.encre, 16, () -> {
            memoire.pause(m.son, fin);
            EcouteService.lancer(this, null);
            fini("En pause : " + m.son.nom);
        }), p);
    }

    private void fini(String t) {
        Toast.makeText(this, t, Toast.LENGTH_LONG).show();
        finish();
    }
}
