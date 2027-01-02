package io.github.soundflag.app;

import android.Manifest;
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
import android.provider.Settings;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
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
    private static final int RECENTS = 5;
    private final Runnable maj = this::afficher;
    private LinearLayout etat, pieces, historique, pauses;
    private ImageView signe;
    private TextView titre, detail;
    private LinearLayout panneau;
    private ImageView scene;
    private TextView ou, effet;
    private Button lieu;
    private View vu, micro, notifications, batterie, pleinEcran, silence, nouvelle, vieille;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("SoundFlag", false).addView(rond(R.drawable.ic_reglages, "Réglages", () -> startActivity(new Intent(this, ReglagesActivity.class))));

        // À la maison ou dehors : un dessin, une couleur et un mot, visibles d'un coup d'œil.
        panneau = carte();
        panneau.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout image = ligne(), cote = colonne();
        scene = new ImageView(this);
        scene.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.addView(scene, dp(110), dp(88));
        cote.setPadding(dp(14), 0, 0, 0);
        ou = texte("", 24, R.color.encre, true);
        ou.setTextColor(0xFFFFFFFF);
        cote.addView(ou);
        effet = texte("", 15, R.color.encre, false);
        effet.setTextColor(0xFFFFFFFF);
        cote.addView(effet);
        image.addView(cote, reste());
        panneau.addView(image);
        lieu = pilule("", R.color.carte, R.color.encre, 16, () -> EcouteService.lancer(this, EcouteService.LIEU));
        panneau.addView(lieu, large(10));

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
        micro = manque("Autoriser le micro", this::autoriserMicro);
        notifications = manque("Autoriser les notifications", this::autoriserNotifications);
        batterie = manque("Retirer la limite de batterie", () -> startActivity(demandeVeille()));
        pleinEcran = manque("Autoriser le plein écran", () -> {
            if (Build.VERSION.SDK_INT >= 34) startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, moi()));
        });
        silence = manque("« Ne pas déranger » peut couper l'alerte", () -> startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS)));
        vieille = manque("⚠️ Appli trop ancienne pour le boîtier : mets-la à jour", () -> MiseAJour.page(this));
        nouvelle = manque("Mise à jour disponible", () -> MiseAJour.montrer(this, memoire));
        pauses = colonne();
        page.addView(pauses);
        bouton("Faire un essai", this::essayer);
        page.addView(pilule("Qui écoute ?", R.color.carte, R.color.encre, 17, () -> startActivity(new Intent(this, OreillesActivity.class))), large(8));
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

    private LinearLayout rangee(Son s, String nom, String detail) {
        LinearLayout l = ligne();
        l.setMinimumHeight(dp(50));
        l.setPadding(0, dp(4), 0, dp(4));
        l.addView(pastille(s.icone, s.couleur));
        LinearLayout mots = colonne();
        mots.addView(texte(nom, 16, R.color.encre, true));
        if (!detail.isEmpty()) mots.addView(note(detail));
        l.addView(mots, reste());
        return l;
    }

    /** Choix du son, dans un panneau en bas de l'écran. */
    private void essayer() {
        Dialog d = new Dialog(this);
        LinearLayout l = colonne();
        l.setBackground(forme(this, getColor(R.color.carte), 26));
        l.setPadding(dp(18), dp(18), dp(18), dp(10));
        l.addView(texte("Essayer quel son ?", 20, R.color.encre, true));
        TextView t = texte(memoire.jeton() == null ? "Ce téléphone va sonner." : "Tous les appareils vont sonner.", 15, R.color.discret, false);
        t.setPadding(0, dp(2), 0, dp(6));
        l.addView(t);
        for (Son s : ESSAIS) {
            LinearLayout r = rangee(s, s.nom, "");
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

    private Uri moi() {
        return Uri.parse("package:" + getPackageName());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!AvantActivity.accepte(memoire)) {
            EcouteService.lancer(this, null); // après une mise à jour, l'écoute reprend sans attendre
            startActivity(new Intent(this, AvantActivity.class));
            finish();
            return;
        }
        if (!memoire.utile()) {
            EcouteService.signalerEtat(this);
            startActivity(new Intent(this, PrevenirActivity.aDemander(memoire) ? PrevenirActivity.class : BienvenueActivity.class));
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
        String oreilles = EcouteService.oreilles(), ici = EcouteService.ici;
        boolean seul = EcouteService.SEUL.equals(EcouteService.etat), relie = seul || EcouteService.BIEN.equals(EcouteService.etat), aucun = oreilles.isEmpty();
        boolean local = memoire.maison();
        boolean entendIci = EcouteService.ENTEND.equals(ici), demarre = EcouteService.DEBUT.equals(ici);
        String[] liste = aucun ? new String[0] : oreilles.split("\n");
        int sourds = 0;
        pieces.removeAllViews();
        for (String b : liste) {
            boolean entend = !b.startsWith("🔴");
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
        boolean moiSourd = ici != null && !entendIci && !demarre;
        titre.setText(bien && demarre ? "Un instant…" : bien ? (seul ? "La pièce est écoutée" : "La maison est écoutée") : !relie ? EcouteService.etat : aucun ? "Personne n'écoute" : sourds > 1 ? sourds + " appareils n'entendent plus" : moiSourd ? "Ce téléphone n'écoute plus" : "Un appareil n'entend plus");
        detail.setText(bien && seul ? "Laisse ce téléphone dans la pièce, pas dans une poche." : bien ? (memoire.recoit() ? "Chaque son important te sera signalé." : "Mais ce téléphone ne te préviendra pas.") : !relie ? (entendIci ? "Ce téléphone continue d'écouter seul." : local ? Fil.conseil(EcouteService.etat) : "Pas d'alerte tant que le serveur n'est pas relié.") : aucun ? "Touche « Qui écoute ? » pour choisir." : moiSourd ? "Le micro est bloqué, ou pris par une autre appli." : "Vérifie qu'il est bien allumé.");
        signe.setImageResource(bien ? R.drawable.ic_bien : R.drawable.ic_attention);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                bien ? new int[] {0xFF5B4BE8, 0xFF3323A8} : new int[] {0xFFB3261E, 0xFF7A1020});
        g.setCornerRadius(dp(24));
        etat.setBackground(g);

        String o = memoire.ou();
        // Avec un boîtier sans serveur en ligne : sans liaison, ni en direct ni par le relais, rien n'arrivera.
        boolean hors = local && !EcouteService.BIEN.equals(EcouteService.etat);
        boolean dehors = o.equals("dehors") && !hors, maison = o.equals("maison") && !hors;
        montrer(panneau, memoire.serveurRecent() || local);
        montrer(lieu, (!local || Maison.parRelais(memoire.adresse()) && !hors) && (!dehors || memoire.dehors())); // dehors reconnu tout seul : rien à toucher
        panneau.setBackground(forme(this, dehors ? 0xFFB3470B : maison ? 0xFF1A7346 : 0xFF555A70, 24));
        scene.setImageResource(dehors ? R.drawable.scene_dehors : maison ? R.drawable.scene_maison : R.drawable.scene_inconnu);
        ou.setText(dehors ? "Dehors" : maison ? "À la maison" : hors ? "Pas relié à la maison" : "Lieu pas sûr");
        effet.setText(!memoire.recoit() ? "Ce téléphone ne reçoit aucune alerte." : dehors ? "Simple notification. L'alarme sonne toujours." : hors ? "Tu ne recevras pas d'alerte." : "Alertes complètes.");
        lieu.setText(memoire.dehors() ? "Je suis rentré" : "Je suis dehors");
        montrer(vu, !EcouteService.actives.isEmpty());
        pauses.removeAllViews();
        if (!memoire.recoit()) {
            LinearLayout l = colonne();
            l.setBackground(forme(this, getColor(R.color.carte), 20));
            l.setPadding(dp(14), dp(10), dp(14), dp(12));
            l.addView(texte("Alertes coupées sur ce téléphone", 18, R.color.encre, true));
            l.addView(note("Il ne prévient plus de rien, même d'une alarme."));
            l.addView(pilule("Recevoir à nouveau", R.color.marque, R.color.surMarque, 17, () -> {
                memoire.option("recevoir", true);
                EcouteService.lancer(this, EcouteService.RECEVOIR);
                afficher();
            }), large(8));
            pauses.addView(l, large(8));
        }
        long fin = memoire.ecouteEnPause();
        if (fin > 0) {
            LinearLayout l = colonne();
            l.setBackground(forme(this, getColor(R.color.carte), 20));
            l.setPadding(dp(14), dp(10), dp(14), dp(12));
            l.addView(texte("Écoute en pause jusqu'à " + EcouteService.heure(fin), 18, R.color.encre, true));
            l.addView(note("Ce téléphone ne détecte plus rien, même une alarme."));
            l.addView(pilule("Reprendre l'écoute", R.color.marque, R.color.surMarque, 17, () -> EcouteService.lancer(this, EcouteService.REPRENDRE)), large(8));
            pauses.addView(l, large(8));
        }
        for (Son s : Son.values()) if (memoire.pause(s) > 0) {
            LinearLayout l = rangee(s, s.nom, "En pause jusqu'à " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(memoire.pause(s))));
            l.setBackground(forme(this, getColor(R.color.carte), 20));
            l.setPadding(dp(14), dp(6), dp(10), dp(6));
            l.addView(pilule("Reprendre", R.color.creux, R.color.encre, 15, () -> {
                memoire.pause(s, 0);
                EcouteService.lancer(this, null);
                afficher();
            }));
            pauses.addView(l, large(8));
        }
        montrer(micro, memoire.ecouteIci() && !EcouteService.micPermis(this));
        montrer(notifications, !notificationsPermises());
        montrer(batterie, !sansLimite());
        boolean ancienne = MiseAJour.tropAncienne(memoire);
        montrer(vieille, ancienne);
        montrer(nouvelle, !ancienne && MiseAJour.disponible(this, memoire) != null);
        montrer(silence, getSystemService(android.app.NotificationManager.class).getCurrentInterruptionFilter() == android.app.NotificationManager.INTERRUPTION_FILTER_NONE);
        boolean cache = EcouteService.sansPleinEcran(this);
        montrer(pleinEcran, cache);
        if (!cache) EcouteService.rappelerPleinEcran(this, false);

        historique.removeAllViews();
        java.util.List<Message> sons = memoire.historique();
        for (Message m : sons.subList(0, Math.min(RECENTS, sons.size()))) {
            LinearLayout l = rangee(m.son, m.titre, m.origine());
            TextView t = texte(quand(m.heure * 1000), 14, R.color.discret, false);
            t.setGravity(Gravity.END);
            t.setPadding(dp(8), 0, 0, 0);
            l.addView(t);
            historique.addView(l);
        }
        if (sons.size() > 0) historique.addView(pilule("Voir les détails", R.color.creux, R.color.encre, 15, () -> startActivity(new Intent(this, HistoriqueActivity.class))), large(8));
        if (historique.getChildCount() == 0) historique.addView(texte("Rien pour l'instant", 16, R.color.discret, false));
    }

    /** L'heure, avec le jour au-dessous s'il n'est pas d'aujourd'hui. */
    private static String quand(long t) {
        Date d = new Date(t);
        String heure = DateFormat.getTimeInstance(DateFormat.SHORT).format(d);
        return DateUtils.isToday(t) ? heure : heure + "\n" + new SimpleDateFormat("d MMM", Locale.getDefault()).format(d);
    }
}
