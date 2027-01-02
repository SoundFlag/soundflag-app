package io.github.soundflag.app;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public class ReglagesActivity extends Ecran {
    private static final String[] MODES = {"Insiste", "Discret", "Rien"}; // ordre de Son.Mode
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<Partie, TextView> resumes = new EnumMap<>(Partie.class);
    private LinearLayout reception;
    private Toast message;
    private Sirene apercu;

    /** Une page courte, puis une page par sujet. */
    enum Partie {
        SON("Son, flash et volume", R.drawable.ic_son), SONS("Reconnaissance des sons", R.drawable.oreille), NUIT("Mode nuit", R.drawable.ic_nuit),
        APPAREILS("Appareils de la maison", R.drawable.ic_maison), PROPOS("À propos", R.drawable.ic_info);

        final String nom;
        final int icone;

        Partie(String nom, int icone) {
            this.nom = nom;
            this.icone = icone;
        }
    }

    static Intent page(Context c, Partie p) {
        return new Intent(c, ReglagesActivity.class).putExtra("partie", p.name());
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        apercu = new Sirene(this, memoire, true);
        Partie p = null;
        for (Partie x : Partie.values()) if (x.name().equals(getIntent().getStringExtra("partie"))) p = x;
        entete(p == null ? "Réglages" : p.nom, true);
        if (p == null) {
            for (Partie x : Partie.values()) sujet(x);
            if (memoire.jeton() != null) page.addView(reception = colonne());
            return;
        }
        switch (p) {
            case SON -> son();
            case SONS -> sons();
            case NUIT -> nuit();
            case APPAREILS -> appareils();
            case PROPOS -> propos();
        }
    }

    /** Le résumé suit ce qui vient d'être changé dans la page du sujet. */
    @Override
    protected void onResume() {
        super.onResume();
        resumes.forEach((p, t) -> t.setText(resume(p)));
        if (reception != null) reception();
    }

    /** Un téléphone peut gérer la maison, ou écouter, sans prévenir lui-même. Jamais d'un seul geste. */
    private void reception() {
        reception.removeAllViews();
        LinearLayout c = colonne();
        c.setBackground(forme(this, getColor(R.color.carte), 22));
        c.setPadding(dp(16), dp(12), dp(16), dp(14));
        boolean oui = memoire.recoit();
        c.addView(texte(oui ? "Ce téléphone reçoit les alertes" : "Ce téléphone ne reçoit aucune alerte", 17, R.color.encre, true));
        c.addView(note(oui ? "Coupe-les s'il sert seulement à gérer la maison ou à écouter." : "Même une alarme ne préviendra pas ici. Les autres téléphones préviennent toujours."));
        c.addView(oui ? pilule("Ne plus recevoir d'alerte", R.color.creux, R.color.danger, 17, () -> new AlertDialog.Builder(this).setTitle("Couper les alertes ici ?")
                .setMessage("Ce téléphone ne préviendra plus de rien, à la maison comme dehors, même d'une alarme incendie.\n\nVérifie qu'un autre téléphone prévient bien. Rien ne change pour lui.")
                .setNegativeButton("Annuler", null).setPositiveButton("Couper", (d, i) -> recevoir(false)).show())
                : pilule("Recevoir à nouveau", R.color.marque, R.color.surMarque, 17, () -> recevoir(true)), large(8));
        reception.addView(c, large(8));
    }

    private void recevoir(boolean oui) {
        memoire.option("recevoir", oui);
        EcouteService.lancer(this, EcouteService.RECEVOIR);
        reception();
    }

    private void sujet(Partie p) {
        LinearLayout l = ligne(), mots = colonne();
        l.setBackground(touche(getColor(R.color.carte), 22));
        l.setPadding(dp(14), dp(12), dp(10), dp(12));
        l.setMinimumHeight(dp(72));
        l.addView(pastille(p.icone, 0xFF4338CA));
        mots.addView(texte(p.nom, 17, R.color.encre, true));
        TextView t = note("");
        resumes.put(p, t);
        mots.addView(t);
        l.addView(mots, reste());
        ImageView suite = new ImageView(this);
        suite.setImageResource(R.drawable.ic_suite);
        suite.setImageTintList(ColorStateList.valueOf(getColor(R.color.discret)));
        l.addView(suite, dp(24), dp(24));
        l.setOnClickListener(x -> startActivity(page(this, p)));
        page.addView(l, large(8));
    }

    private String resume(Partie p) {
        return switch (p) {
            case SON -> {
                boolean flash = memoire.lireOption("flash", true);
                if (!memoire.lireOption("sonnerie", true)) yield flash ? "Flash, sonnerie coupée" : "Flash et sonnerie coupés";
                int v = memoire.lireMinute("volume", 100);
                yield (flash ? "Flash et sonnerie " : "Flash coupé, sonnerie ") + (v <= Sirene.VOLUMES[0] ? "faible" : v <= Sirene.VOLUMES[1] ? "moyenne" : "forte")
                        + (memoire.lireOption("silencieux", false) ? ", sauf en silencieux" : "");
            }
            case SONS -> {
                int n = 0;
                for (Son s : Son.values()) if (s.reglable() && memoire.mode(s) == Son.Mode.RIEN) n++;
                yield n == 0 ? "Tous les sons préviennent" : n == 1 ? "1 son ne prévient pas" : n + " sons ne préviennent pas";
            }
            case NUIT -> !memoire.lireOption("nuit", false) ? "Désactivé"
                    : "De " + heure(memoire.lireMinute("nuit-debut", Memoire.NUIT_DEBUT)) + " à " + heure(memoire.lireMinute("nuit-fin", Memoire.NUIT_FIN));
            case APPAREILS -> memoire.jeton() == null ? "Ce téléphone seul" : memoire.maison() ? "Boîtier " + Maison.nom(memoire.adresse()) : "Relié à un serveur";
            case PROPOS -> "Version " + MiseAJour.installee(this) + (MiseAJour.disponible(this, memoire) == null ? "" : ", mise à jour disponible");
        };
    }

    private static String heure(int m) {
        return m / 60 + " h" + (m % 60 == 0 ? "" : String.format(Locale.FRENCH, " %02d", m % 60));
    }

    private void son() {
        LinearLayout c = carte();
        c.addView(note("Le téléphone vibre et l'écran clignote toujours."));
        option(c, "Flash du téléphone", "flash", true, null);
        LinearLayout son = colonne();
        son.addView(note("Volume de l'alerte. Le son monte petit à petit, très vite pour l'alarme. Ton réglage du téléphone revient après."));
        int v = memoire.lireMinute("volume", 100), n = 0;
        while (n < 2 && Sirene.VOLUMES[n] < v) n++;
        son.addView(choix("Volume de l'alerte", new String[] {"Faible", "Moyen", "Fort"}, n, i -> memoire.minute("volume", Sirene.VOLUMES[i])), large(6));
        option(son, "Suivre le silencieux du téléphone", "silencieux", false, null);
        son.addView(note("Éteint : ça sonne même en silencieux. Allumé : vibration et flash seulement, même pour l'alarme."));
        option(c, "Sonnerie", "sonnerie", true, () -> {
            montrer(son, memoire.lireOption("sonnerie", true));
        });
        c.addView(note("Sonnerie éteinte : SoundFlag ne fait plus aucun bruit. Flash et sonnerie se coupent aussi son par son, dans « Reconnaissance des sons »."));
        c.addView(son);
    }

    private void sons() {
        TextView aide = note("Insiste : jusqu'à « J'ai vu ».\nDiscret : une simple notification.\nTouche le flash ou le haut-parleur pour l'activer ou le couper.");
        aide.setPadding(dp(4), dp(2), 0, 0);
        page.addView(aide);
        for (Son s : Son.values()) if (s == Son.ALARME || s.reglable()) son(s);
        page.addView(pilule("Réglages avancés de la détection", R.color.carte, R.color.encre, 17, () -> startActivity(new Intent(this, FinesseActivity.class))), large(8));
    }

    private void nuit() {
        LinearLayout c = carte();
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
    }

    private void appareils() {
        LinearLayout c = carte();
        c.addView(note("Boîtiers, ou micro de ce téléphone."));
        c.addView(pilule("Qui écoute ?", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, OreillesActivity.class))), large(6));
        boolean maison = memoire.maison();
        c = carte();
        if (memoire.jeton() == null) {
            c.addView(note("Ce téléphone marche seul. Un boîtier ou un serveur permet de prévenir aussi d'autres téléphones."));
            c.addView(pilule("Scanner un QR code", R.color.marque, R.color.surMarque, 17, () -> startActivity(new Intent(this, ScannerActivity.class))), large(8));
            c.addView(pilule("Ajouter un boîtier", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, MaisonActivity.class))), large(8));
            c.addView(pilule("Relier à un serveur", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, RelierActivity.class))), large(8));
        } else {
            c.addView(texte(maison ? "Boîtier " + Maison.nom(memoire.adresse()) : memoire.adresse(), 17, R.color.encre, false));
            if (maison) c.addView(note((Maison.relais(memoire.adresse()) == null ? "Sur le Wi-Fi de la maison seulement." : "En direct à la maison, par le relais ailleurs.") + " Les messages sont chiffrés."));
            if (memoire.gerant()) c.addView(pilule("Gérer la maison", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, GererActivity.class))), large(8));
            if (memoire.serveurRecent()) c.addView(pilule("Ajouter un téléphone", R.color.marque, R.color.surMarque, 17, () -> startActivity(new Intent(this, AjouterActivity.class))), large(8));
            if (maison && !EcouteService.BIEN.equals(EcouteService.etat)) {
                c.addView(note("Le boîtier est en panne, remplacé ou remis à zéro ? Branche le nouveau, puis touche ce bouton. Ta sauvegarde te sera proposée."), large(12));
                c.addView(pilule("Relier à nouveau", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, MaisonActivity.class))), large(6));
            }
            c.addView(pilule("Déconnecter ce téléphone", R.color.creux, R.color.danger, 17, () -> new AlertDialog.Builder(this).setMessage((memoire.ecouteIci() ? "Ce téléphone ne recevra plus les alertes des autres. Il continuera d'écouter seul." : "Ce téléphone ne recevra plus aucune alerte.") + (memoire.gerant() ? "\n\nIl oubliera aussi la sauvegarde de ce boîtier. Pour passer à un autre boîtier, ne déconnecte pas : débranche l'ancien, puis reviens ici." : ""))
                .setPositiveButton("Déconnecter", (d, i) -> deconnecter()).setNegativeButton("Annuler", null).show()), large(12));
        }
    }

    private void propos() {
        LinearLayout c = carte();
        LinearLayout nouvelle = colonne();
        nouvelle.addView(note("Une fois par jour, l'appli demande à GitHub le numéro de la dernière version. GitHub voit l'adresse internet du téléphone, rien d'autre sur toi. Rien ne s'installe tout seul."));
        Button[] chercher = new Button[1];
        chercher[0] = pilule("Chercher maintenant", R.color.creux, R.color.encre, 17, () -> chercherMaj(chercher[0]));
        nouvelle.addView(chercher[0], large(8));
        option(c, "Prévenir d'une mise à jour", "maj", true, () -> {
            montrer(nouvelle, memoire.lireOption("maj", true));
            EcouteService.annoncerMaj(this);
        });
        c.addView(nouvelle);

        c = carte();
        c.addView(note("SoundFlag " + MiseAJour.installee(this) + "\nCode ouvert, usage non commercial (licence PolyForm Noncommercial 1.0.0)."
                + "\nCopyright 2026 SoundFlag, https://github.com/soundflag"
                + "\n\nReconnaissance des sons : YAMNet et LiteRT, de Google (licence Apache 2.0). SoundFlag n'est pas un produit Google."
                + "\n\nSoundFlag n'est pas un dispositif médical et ne remplace pas un détecteur de fumée."));
        c.addView(pilule("Avertissement", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, AvantActivity.class))), large(8));
        c.addView(pilule("Licences", R.color.creux, R.color.encre, 17, () -> startActivity(new Intent(this, LicencesActivity.class))), large(8));
    }

    /** Tout de suite, à la demande. */
    private void chercherMaj(Button b) {
        b.setEnabled(false);
        b.setText("Un instant…");
        new Thread(() -> {
            boolean vu;
            try {
                MiseAJour.verifier(memoire);
                vu = true;
            } catch (IOException | RuntimeException e) {
                vu = false;
            }
            boolean bien = vu;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                b.setEnabled(true);
                b.setText(!bien ? "GitHub ne répond pas. Réessayer" : MiseAJour.disponible(this, memoire) == null ? "Tu as la dernière version" : "Voir la mise à jour");
                if (bien) MiseAJour.montrer(this, memoire);
            });
        }).start();
    }

    private void son(Son s) {
        LinearLayout c = carte(), l = ligne(), bas = ligne();
        l.setMinimumHeight(dp(52));
        l.addView(pastille(s.icone, s.couleur));
        l.addView(texte(s.nom, 16, R.color.encre, true), reste());
        View flash = bascule(l, s, "Flash", "flash-", R.drawable.ic_flash, R.drawable.ic_flash_non), son = bascule(l, s, "Sonnerie", "sonne-", R.drawable.ic_son, R.drawable.ic_son_non);
        c.addView(l);
        Runnable trier = () -> { // une simple notification n'a pas de flash
            Son.Mode m = s.mode(memoire.mode(s), false);
            montrer(flash, m == Son.Mode.CONTINU && memoire.lireOption("flash", true));
            montrer(son, m != Son.Mode.RIEN && memoire.lireOption("sonnerie", true));
        };
        trier.run();
        if (s.reglable()) bas.addView(choix(s.nom, MODES, memoire.mode(s).ordinal(), n -> {
            memoire.mode(s, Son.Mode.values()[n]);
            trier.run();
        }), reste());
        else bas.addView(note("Insiste toujours"), reste());
        Button essayer = pilule("Essayer", R.color.creux, R.color.encre, 15, () -> essayer(s));
        essayer.setContentDescription("Essayer : " + s.nom);
        essayer.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMarginStart(dp(8));
        if (s.reglable() && getResources().getConfiguration().fontScale > 1.2f) { // gros caractères : chacun sa ligne, sinon les mots sont coupés
            bas.setOrientation(LinearLayout.VERTICAL);
            bas.getChildAt(0).setLayoutParams(large(0));
            p = large(8);
        }
        bas.addView(essayer, p);
        c.addView(bas, large(4));
    }

    private void essayer(Son s) {
        if (!EcouteService.actives.isEmpty()) return; // ne jamais couper une vraie alerte
        apercu.demarrer(s);
        h.removeCallbacksAndMessages(null);
        h.postDelayed(this::finApercu, 4000);
    }

    /** Un bouton rond, comme les jours du réveil : plein quand c'est activé, vide et barré sinon. */
    private View bascule(LinearLayout ou, Son s, String nom, String prefixe, int oui, int non) {
        CheckBox v = new CheckBox(this);
        String cle = prefixe + s.cle();
        v.setButtonDrawable(null);
        v.setPadding(0, 0, 0, 0);
        v.setSaveEnabled(false);
        v.setContentDescription(nom + " : " + s.nom);
        v.setForegroundGravity(Gravity.CENTER);
        v.setChecked(memoire.lireOption(cle, true));
        Runnable dessiner = () -> {
            boolean actif = v.isChecked();
            GradientDrawable fond = forme(this, actif ? getColor(R.color.marque) : 0, 24);
            if (!actif) fond.setStroke(dp(2), getColor(R.color.discret));
            v.setBackground(new InsetDrawable(fond, dp(3)));
            Drawable d = getDrawable(actif ? oui : non).mutate();
            d.setTint(getColor(actif ? R.color.surMarque : R.color.discret));
            v.setForeground(d);
        };
        dessiner.run();
        v.setOnCheckedChangeListener((x, actif) -> {
            memoire.option(cle, actif);
            dessiner.run();
            if (message != null) message.cancel();
            message = Toast.makeText(this, s.nom + " : " + nom.toLowerCase(Locale.ROOT) + (nom.equals("Flash") ? actif ? " activé" : " désactivé" : actif ? " activée" : " désactivée"), Toast.LENGTH_SHORT);
            message.show();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(48), dp(48));
        p.setMarginStart(dp(4));
        ou.addView(v, p);
        return v;
    }

    private void finApercu() {
        if (EcouteService.actives.isEmpty()) apercu.arreter();
        else apercu.ceder();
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
                Sauvegarde.oublier(memoire, a, j);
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
