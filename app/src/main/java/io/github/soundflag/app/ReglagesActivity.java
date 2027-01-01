package io.github.soundflag.app;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import java.io.IOException;
import java.util.Locale;

public class ReglagesActivity extends Ecran {
    private static final String[] MODES = {"Insiste", "Discret", "Rien"}; // ordre de Son.Mode
    private final Handler h = new Handler(Looper.getMainLooper());
    private Sirene apercu;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        apercu = new Sirene(this, memoire);
        entete("Réglages", true);
        section("Pendant une alerte");
        LinearLayout c = carte();
        c.addView(note("Le téléphone vibre et l'écran clignote toujours."));
        option(c, "Flash du téléphone", "flash", true, null);
        option(c, "Sonnerie SoundFlag", "sonnerie", true, null);

        section("Pour chaque son");
        TextView aide = note("Insiste : jusqu'à « J'ai vu ».\nDiscret : une simple notification.");
        aide.setPadding(dp(4), dp(2), 0, 0);
        page.addView(aide);
        for (Son s : Son.values()) if (s == Son.ALARME || s.reglable()) son(s);

        section("La nuit");
        c = carte();
        LinearLayout heures = ligne();
        heures.addView(heure("Début", "nuit-debut", Memoire.NUIT_DEBUT), reste());
        heures.addView(new View(this), dp(10), 1);
        heures.addView(heure("Fin", "nuit-fin", Memoire.NUIT_FIN), reste());
        LinearLayout nuit = colonne();
        nuit.addView(heures, large(4));
        TextView t = note("Sons qui préviennent aussi la nuit. L'alarme prévient toujours.");
        t.setPadding(0, dp(12), 0, dp(2));
        nuit.addView(t);
        for (Son s : Son.values()) if (s.reglable()) option(nuit, s.nom, "nuit-" + s.cle(), s.laNuit, null);
        option(c, "Moins d'alertes la nuit", "nuit", false, () -> montrer(nuit, memoire.lireOption("nuit", false)));
        c.addView(nuit);

        section("Serveur");
        c = carte();
        c.addView(texte(String.valueOf(memoire.adresse()), 17, R.color.encre, false));
        c.addView(pilule("Déconnecter ce téléphone", R.color.creux, R.color.danger, 17, () -> new AlertDialog.Builder(this).setMessage("Ce téléphone ne recevra plus aucune alerte.")
                .setPositiveButton("Déconnecter", (d, i) -> deconnecter()).setNegativeButton("Annuler", null).show()), large(12));

        section("À propos");
        carte().addView(note("SoundFlag " + version() + "\nCode ouvert, usage non commercial (licence PolyForm Noncommercial 1.0.0)."
                + "\nCopyright 2026 SoundFlag, https://github.com/soundflag"
                + "\n\nCette appli ne remplace pas un détecteur de fumée certifié."));
    }

    private TextView note(String t) {
        return texte(t, 15, R.color.discret, false);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    @SuppressWarnings("UseSwitchCompatOrMaterialCode")
    private void option(LinearLayout ou, String t, String nom, boolean defaut, Runnable suite) {
        Switch c = new Switch(this);
        c.setText(t);
        c.setTextSize(16);
        c.setTextColor(getColor(R.color.encre));
        c.setTrackDrawable(getDrawable(R.drawable.piste));
        c.setThumbDrawable(getDrawable(R.drawable.pouce));
        c.setTrackTintList(null);
        c.setThumbTintList(null);
        c.setBackground(null);
        c.setSwitchMinWidth(dp(54));
        c.setSwitchPadding(dp(12));
        c.setMinHeight(dp(48));
        c.setChecked(memoire.lireOption(nom, defaut));
        c.setOnCheckedChangeListener((x, oui) -> {
            memoire.option(nom, oui);
            if (suite != null) suite.run();
        });
        ou.addView(c, large(0));
        if (suite != null) suite.run();
    }

    private void son(Son s) {
        LinearLayout c = carte(), l = ligne();
        l.addView(pastille(s.icone, s.couleur));
        LinearLayout mots = colonne();
        mots.addView(texte(s.nom, 16, R.color.encre, true));
        if (!s.reglable()) mots.addView(note("Insiste toujours"));
        l.addView(mots, reste());
        Button essayer = pilule("Essayer", R.color.creux, R.color.encre, 15, () -> {
            if (!EcouteService.actives.isEmpty()) return; // ne jamais couper une vraie alerte
            apercu.demarrer(s);
            h.removeCallbacksAndMessages(null);
            h.postDelayed(this::finApercu, 4000);
        });
        essayer.setContentDescription("Essayer : " + s.nom);
        l.addView(essayer);
        c.addView(l);
        if (!s.reglable()) return;
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setBackground(forme(this, getColor(R.color.creux), 24));
        g.setPadding(dp(3), dp(3), dp(3), dp(3));
        g.setContentDescription(s.nom);
        for (Son.Mode m : Son.Mode.values()) {
            RadioButton r = new RadioButton(this);
            r.setId(View.generateViewId());
            r.setSaveEnabled(false);
            r.setText(MODES[m.ordinal()]);
            r.setTextSize(15);
            r.setTextColor(getColorStateList(R.color.choix_texte));
            r.setButtonDrawable(null);
            r.setBackgroundResource(R.drawable.choix);
            r.setGravity(Gravity.CENTER);
            r.setPadding(0, 0, 0, 0);
            r.setMinHeight(dp(42));
            g.addView(r, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (m == memoire.mode(s)) g.check(r.getId());
            r.setOnClickListener(x -> memoire.mode(s, m));
        }
        c.addView(g, large(6));
    }

    private void finApercu() {
        if (EcouteService.actives.isEmpty()) apercu.arreter();
    }

    private Button heure(String nom, String cle, int defaut) {
        Button[] v = new Button[1];
        v[0] = pilule("", R.color.creux, R.color.encre, 17, () -> {
            int m = memoire.lireMinute(cle, defaut);
            new TimePickerDialog(this, (x, heures, minutes) -> {
                memoire.minute(cle, heures * 60 + minutes);
                v[0].setText(libelle(nom, heures * 60 + minutes));
            }, m / 60, m % 60, true).show();
        });
        v[0].setText(libelle(nom, memoire.lireMinute(cle, defaut)));
        return v[0];
    }

    private static String libelle(String nom, int m) {
        return String.format(Locale.FRENCH, "%s : %02d h %02d", nom, m / 60, m % 60);
    }

    /** Le serveur est prévenu si possible ; de toute façon le téléphone oublie son jeton. */
    private void deconnecter() {
        String a = memoire.adresse(), j = memoire.jeton();
        memoire.oublier();
        stopService(new Intent(this, EcouteService.class));
        new Thread(() -> {
            try {
                Serveur.demander(a, j, "DELETE", "/api/moi", null);
            } catch (IOException | RuntimeException e) {
                // serveur injoignable : à retirer depuis la page de gestion
            }
        }).start();
        startActivity(new Intent(this, AccueilActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacksAndMessages(null);
        finApercu();
    }
}
