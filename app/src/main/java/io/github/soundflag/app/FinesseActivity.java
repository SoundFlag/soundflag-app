package io.github.soundflag.app;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Réglages avancés : une barre par son, pour ce téléphone et pour chaque appareil qui écoute. */
public class FinesseActivity extends Ecran {
    private static final String[] CRANS = {"Ne rien rater", "Normal", "Un peu plus strict", "Strict", "Très strict"};

    /** Ce que le serveur dit d'un autre appareil qui écoute, ou null. */
    static JSONObject appareil(Memoire m, long id) {
        JSONArray l = m.boitiers();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o != null && id != 0 && o.optLong("id") == id && !o.optBoolean("moi")) return o;
        }
        return null;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Détection", true);
        LinearLayout c = carte();
        c.addView(note("Vers la gauche : ne rien rater, mais plus de fausses alertes.\nVers la droite : moins de fausses alertes, mais un son faible ou lointain peut être manqué."));
        TextView t = note("L'alarme n'est jamais écartée : elle doit seulement durer plus longtemps, de 6 secondes (normal) à 20 (très strict). Si elle ressemble à un réveil, c'est le double, 30 au plus.");
        t.setPadding(0, dp(8), 0, 0);
        c.addView(t);

        appareil("Ce téléphone", 0, null);
        JSONArray l = memoire.boitiers();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null || o.optBoolean("moi") || o.optLong("id") == 0) continue;
            if (o.optJSONObject("finesse") != null) appareil(o.optString("nom"), o.optLong("id"), o.optJSONObject("finesse"));
            else {
                section(o.optString("nom"));
                carte().addView(note("À mettre à jour pour pouvoir le régler d'ici."));
            }
        }
    }

    /** id 0 : ce téléphone. */
    private void appareil(String nom, long id, JSONObject finesse) {
        section(nom);
        LinearLayout c = carte();
        List<Runnable> normal = new ArrayList<>(), ancienne = new ArrayList<>();
        for (Son s : Son.values()) {
            if (!Detecteur.connait(s)) continue;
            int n = finesse == null ? memoire.finesse(s) : Math.max(0, Math.min(Detecteur.STRICT, finesse.optInt(s.cle(), Detecteur.NORMAL)));
            TextView t = texte("", 16, R.color.encre, false);
            t.setPadding(0, dp(8), 0, 0);
            c.addView(t);
            SeekBar v = new SeekBar(this);
            v.setMax(Detecteur.STRICT);
            v.setProgress(n);
            v.setContentDescription(s.nom);
            v.setProgressTintList(ColorStateList.valueOf(getColor(R.color.marque)));
            v.setThumbTintList(ColorStateList.valueOf(getColor(R.color.marque)));
            v.setMinimumHeight(dp(44));
            t.setText(s.nom + " : " + CRANS[n].toLowerCase(java.util.Locale.ROOT));
            int[] dit = {n}; // ce que l'appareil sait déjà
            Runnable envoyer = () -> {
                int x = v.getProgress();
                if (x == dit[0]) return;
                dit[0] = x;
                if (id != 0) EcouteService.regler(this, id, s, x, 0);
                else {
                    memoire.finesse(s, x);
                    EcouteService.lancer(this, null);
                }
            };
            v.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                private boolean doigt;

                @Override
                public void onProgressChanged(SeekBar x, int cran, boolean personne) {
                    t.setText(s.nom + " : " + CRANS[cran].toLowerCase(java.util.Locale.ROOT));
                    if (android.os.Build.VERSION.SDK_INT >= 30) x.setStateDescription(CRANS[cran]);
                    if (!doigt) envoyer.run(); // clavier, lecteur d'écran, ou « Tout remettre »
                }

                @Override
                public void onStartTrackingTouch(SeekBar x) {
                    doigt = true;
                }

                @Override
                public void onStopTrackingTouch(SeekBar x) {
                    doigt = false;
                    envoyer.run();
                }
            });
            c.addView(v, large(0));
            normal.add(() -> v.setProgress(Detecteur.NORMAL));
            ancienne.add(() -> v.setProgress(s == Son.ALARME ? 0 : Detecteur.NORMAL)); // seule l'alarme a changé
        }
        c.addView(pilule("Tout remettre sur normal", R.color.creux, R.color.encre, 15, () -> normal.forEach(Runnable::run)), large(10));
        c.addView(pilule("Revenir à l'ancienne détection", R.color.creux, R.color.encre, 15, () -> ancienne.forEach(Runnable::run)), large(8));
        TextView t = note("Ancienne détection : l'alarme prévient dès le premier bip, même celui d'un micro-ondes.");
        t.setPadding(0, dp(8), 0, 0);
        c.addView(t);
    }
}
