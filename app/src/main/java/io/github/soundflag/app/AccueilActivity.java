package io.github.soundflag.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Dialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** État, autorisations manquantes, essai et derniers sons. */
public class AccueilActivity extends Ecran {
    private static final Son[] ESSAIS = {Son.ALARME, Son.SONNETTE, Son.PORTE, Son.BEBE, Son.VERRE, Son.TELEPHONE, Son.CHIEN};
    private final Runnable maj = this::afficher;
    private LinearLayout etat, pieces, historique;
    private ImageView signe;
    private TextView titre, detail;
    private View vu, notifications, batterie, pleinEcran;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("SoundFlag", false).addView(rond(R.drawable.ic_reglages, "Réglages", () -> startActivity(new Intent(this, ReglagesActivity.class))));

        etat = carte();
        etat.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout haut = ligne(), mots = colonne();
        signe = new ImageView(this);
        signe.setBackground(forme(this, 0x33FFFFFF, 22));
        signe.setPadding(dp(10), dp(10), dp(10), dp(10));
        haut.addView(signe, dp(44), dp(44));
        mots.setPadding(dp(12), 0, 0, 0);
        haut.addView(mots, reste());
        etat.addView(haut);
        titre = texte("", 20, R.color.encre, true);
        titre.setTextColor(0xFFFFFFFF);
        mots.addView(titre);
        detail = texte("", 15, R.color.encre, false);
        detail.setTextColor(0xFFFFFFFF);
        mots.addView(detail);
        pieces = colonne();
        etat.addView(pieces, large(4));

        vu = bouton("J'ai vu", () -> EcouteService.lancer(this, EcouteService.VU));
        notifications = manque("Autoriser les notifications", this::autoriserNotifications);
        batterie = manque("Autoriser l'écoute en veille", this::autoriserVeille);
        pleinEcran = manque("Autoriser le plein écran", () -> {
            if (Build.VERSION.SDK_INT >= 34) startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, moi()));
        });
        bouton("Faire un essai", this::essayer);
        section("Derniers sons");
        historique = carte();
    }

    /** Autorisation manquante : une carte orange à toucher. */
    private View manque(String t, Runnable action) {
        LinearLayout l = ligne();
        l.setBackground(touche(getColor(R.color.alerteFond), 20));
        l.setPadding(dp(16), dp(6), dp(16), dp(6));
        l.setMinimumHeight(dp(52));
        l.addView(icone(R.drawable.ic_attention, getColor(R.color.alerteEncre)));
        TextView v = texte(t, 16, R.color.alerteEncre, true);
        v.setPadding(dp(14), 0, dp(8), 0);
        l.addView(v, reste());
        l.addView(icone(R.drawable.ic_suite, getColor(R.color.alerteEncre)));
        l.setOnClickListener(x -> action.run());
        page.addView(l, large(8));
        return l;
    }

    private ImageView icone(int dessin, int couleur) {
        ImageView v = new ImageView(this);
        v.setImageResource(dessin);
        v.setImageTintList(ColorStateList.valueOf(couleur));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
        return v;
    }

    private LinearLayout rangee(Son s, String nom) {
        LinearLayout l = ligne();
        l.setMinimumHeight(dp(50));
        l.addView(pastille(s.icone, s.couleur));
        l.addView(texte(nom, 16, R.color.encre, true), reste());
        return l;
    }

    /** Choix du son, dans un panneau en bas de l'écran. */
    private void essayer() {
        Dialog d = new Dialog(this);
        LinearLayout l = colonne();
        l.setBackground(forme(this, getColor(R.color.carte), 26));
        l.setPadding(dp(18), dp(18), dp(18), dp(10));
        l.addView(texte("Essayer quel son ?", 20, R.color.encre, true));
        TextView t = texte("Tous les appareils vont sonner.", 15, R.color.discret, false);
        t.setPadding(0, dp(2), 0, dp(6));
        l.addView(t);
        for (Son s : ESSAIS) {
            LinearLayout r = rangee(s, s.nom);
            r.setBackground(touche(getColor(R.color.carte), 20));
            r.setOnClickListener(x -> {
                d.dismiss();
                EcouteService.lancer(this, EcouteService.ESSAI, s);
            });
            l.addView(r, large(0));
        }
        ScrollView defile = new ScrollView(this);
        defile.addView(l);
        d.setContentView(defile);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new InsetDrawable(new ColorDrawable(0), dp(12)));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private boolean notificationsPermises() {
        return getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    private void autoriserNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !memoire.lireOption("demande", false)) {
            memoire.option("demande", true);
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 0);
        } else {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    @SuppressLint("BatteryLife") // une alerte de sécurité doit arriver même en veille
    private void autoriserVeille() {
        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, moi()));
    }

    private Uri moi() {
        return Uri.parse("package:" + getPackageName());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (memoire.jeton() == null) {
            startActivity(new Intent(this, RelierActivity.class));
            finish();
            return;
        }
        EcouteService.ecrans.add(maj);
        EcouteService.lancer(this, null);
        if (Build.VERSION.SDK_INT >= 33 && !notificationsPermises() && !memoire.lireOption("demande", false)) autoriserNotifications();
        afficher();
    }

    @Override
    protected void onPause() {
        super.onPause();
        EcouteService.ecrans.remove(maj);
    }

    private void afficher() {
        boolean relie = EcouteService.BIEN.equals(EcouteService.etat), aucun = EcouteService.boitiers.isEmpty();
        String[] liste = relie && !aucun ? EcouteService.boitiers.split("\n") : new String[0];
        int sourds = 0;
        pieces.removeAllViews();
        for (String b : liste) {
            boolean entend = b.startsWith("🟢");
            if (!entend) sourds++;
            LinearLayout l = ligne();
            l.addView(icone(entend ? R.drawable.ic_boitier : R.drawable.ic_attention, 0xFFFFFFFF));
            TextView t = texte(b.substring(b.indexOf(' ') + 1), 15, R.color.encre, true);
            t.setTextColor(0xFFFFFFFF);
            t.setPadding(dp(10), 0, 0, 0);
            l.addView(t, reste());
            l.setBackground(forme(this, 0x26FFFFFF, 14));
            l.setPadding(dp(10), dp(7), dp(10), dp(7));
            pieces.addView(l, large(6));
        }
        boolean bien = relie && !aucun && sourds == 0;
        titre.setText(bien ? "La maison est écoutée" : !relie ? EcouteService.etat : aucun ? "Aucun boîtier" : sourds == 1 ? "Un boîtier en panne" : sourds + " boîtiers en panne");
        detail.setText(bien ? "Chaque son important te sera signalé." : !relie ? "Pas d'alerte tant que le serveur n'est pas relié." : aucun ? "Ajoute-le depuis la page de gestion." : "Vérifie le branchement.");
        signe.setImageResource(bien ? R.drawable.ic_bien : R.drawable.ic_attention);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                bien ? new int[] {0xFF5B4BE8, 0xFF3323A8} : new int[] {0xFFB3261E, 0xFF7A1020});
        g.setCornerRadius(dp(24));
        etat.setBackground(g);

        montrer(vu, !EcouteService.actives.isEmpty());
        montrer(notifications, !notificationsPermises());
        montrer(batterie, !getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()));
        montrer(pleinEcran, Build.VERSION.SDK_INT >= 34 && !getSystemService(NotificationManager.class).canUseFullScreenIntent());

        historique.removeAllViews();
        for (Message m : memoire.historique()) {
            LinearLayout l = rangee(m.son, m.titre + (m.essai ? " (essai)" : ""));
            TextView t = texte(quand(m.heure * 1000), 14, R.color.discret, false);
            t.setGravity(Gravity.END);
            t.setPadding(dp(8), 0, 0, 0);
            l.addView(t);
            historique.addView(l);
        }
        if (historique.getChildCount() == 0) historique.addView(texte("Rien pour l'instant", 16, R.color.discret, false));
    }

    /** L'heure, avec le jour au-dessous s'il n'est pas d'aujourd'hui. */
    private static String quand(long t) {
        Date d = new Date(t);
        String heure = DateFormat.getTimeInstance(DateFormat.SHORT).format(d);
        return DateUtils.isToday(t) ? heure : heure + "\n" + new SimpleDateFormat("d MMM", Locale.getDefault()).format(d);
    }
}
