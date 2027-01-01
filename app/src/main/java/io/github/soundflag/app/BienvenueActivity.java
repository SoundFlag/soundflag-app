package io.github.soundflag.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

/** Première ouverture : téléphone seul, boîtier de la maison, ou serveur. On peut changer plus tard. */
public class BienvenueActivity extends Ecran {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Bienvenue", false);
        page.addView(texte("SoundFlag te prévient quand un son important est entendu : sonnette, alarme, bébé…", 16, R.color.discret, false));
        choix("Ce téléphone seul", "Il écoute avec son micro et te prévient. Rien d'autre à installer. Le son n'est ni enregistré, ni envoyé.",
                "Utiliser ce téléphone", () -> avertirBatterie(() -> {
                    memoire.option("ecoute-ici", true);
                    if (EcouteService.micPermis(this)) commencer();
                    else autoriserMicro();
                }, () -> { }));
        choix("Avec un boîtier", "Il relie tes téléphones sur le Wi-Fi, et peut écouter aussi avec un micro. Ni compte, ni internet. Hors de la maison, il faut ajouter un relais.",
                "Ajouter un boîtier", () -> startActivity(new Intent(this, MaisonActivity.class)));
        choix("Avec un serveur", "Pour être prévenu aussi hors de la maison. Il faut un serveur déjà installé.",
                "Relier à un serveur", () -> startActivity(new Intent(this, RelierActivity.class)));
        choix("Un téléphone est déjà relié ?", "Il affiche un QR code : Réglages, Appareils de la maison, «\u00a0Ajouter un téléphone\u00a0».",
                "Scanner un QR code", () -> startActivity(new Intent(this, ScannerActivity.class)));
        page.addView(note("Tu pourras tout changer dans « Qui écoute ? »."), large(4));
    }

    private void choix(String titre, String t, String bouton, Runnable action) {
        LinearLayout c = carte();
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(texte(titre, 19, R.color.encre, true));
        c.addView(note(t));
        c.addView(pilule(bouton, R.color.marque, R.color.surMarque, 17, action), large(12));
    }

    /** Même refusé : l'accueil explique alors ce qui manque. */
    @Override
    public void onRequestPermissionsResult(int n, String[] noms, int[] reponses) {
        if (n == MICRO) commencer();
    }
}
