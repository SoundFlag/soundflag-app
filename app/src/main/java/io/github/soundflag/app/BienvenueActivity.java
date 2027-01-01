package io.github.soundflag.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

/** Première ouverture : téléphone seul, ou relié à un serveur. On peut changer plus tard. */
public class BienvenueActivity extends Ecran {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Bienvenue", false);
        page.addView(texte("SoundFlag te prévient quand un son important est entendu : sonnette, alarme, bébé…", 16, R.color.discret, false));
        choix("Ce téléphone seul", "Il écoute avec son micro et te prévient. Rien d'autre à installer. Le son n'est ni enregistré, ni envoyé.",
                "Utiliser ce téléphone", () -> avertirBatterie(() -> {
                    memoire.option("ecoute-ici", true);
                    if (EcouteService.micPermis(this)) suite();
                    else autoriserMicro();
                }, () -> { }));
        choix("Avec un serveur", "Pour recevoir les alertes d'un boîtier ou des autres téléphones de la maison.",
                "Relier à un serveur", () -> startActivity(new Intent(this, RelierActivity.class)));
        page.addView(note("Tu pourras tout changer dans « Qui écoute ? »."), large(14));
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
        if (n == MICRO) suite();
    }

    private void suite() {
        Intent accueil = new Intent(this, AccueilActivity.class);
        startActivities(sansLimite() ? new Intent[] {accueil} : new Intent[] {accueil, demandeVeille()});
        finish();
    }
}
