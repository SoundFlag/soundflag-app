package io.github.soundflag.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;

/** Première ouverture : avec ou sans sonnerie. On demande ce que la personne veut, jamais si elle entend. */
public class PrevenirActivity extends Ecran {
    /** Posé à l'accord d'une appli toute neuve : une appli déjà réglée ne pose pas la question. */
    private static final String A_DEMANDER = "prevenir-a-demander";
    private final Handler h = new Handler(Looper.getMainLooper());
    private Sirene apercu;

    static void prevoir(Memoire m) {
        if (!m.utile()) m.option(A_DEMANDER, true);
    }

    static boolean aDemander(Memoire m) {
        return m.lireOption(A_DEMANDER, false);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        apercu = new Sirene(this, memoire, true);
        entete("Comment veux-tu être prévenu ?", false);
        page.addView(texte("L'écran clignote et le téléphone vibre toujours.", 17, R.color.encre, false));
        proposer("Sans son", "Écran, vibration et flash. SoundFlag ne fait aucun bruit.", R.drawable.ic_son_non, false);
        proposer("Avec le son", "Écran, vibration et flash, plus une sonnerie forte.", R.drawable.ic_son, true);
        page.addView(note("Tu peux changer à tout moment : Réglages, « Son, flash et volume »."), large(12));
    }

    private void proposer(String titre, String t, int icone, boolean sonne) {
        LinearLayout c = carte(), l = ligne(), deux = ligne();
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        l.addView(pastille(icone, 0xFF4338CA));
        l.addView(texte(titre, 19, R.color.encre, true), reste());
        c.addView(l);
        c.addView(note(t), large(6));
        android.widget.Button essayer = pilule("Essayer", R.color.creux, R.color.encre, 17, () -> essayer(sonne)),
                choisir = pilule("Choisir", R.color.marque, R.color.surMarque, 17, () -> choisir(sonne));
        essayer.setContentDescription("Essayer : " + titre);
        choisir.setContentDescription("Choisir : " + titre);
        deux.addView(essayer, reste());
        deux.addView(new android.view.View(this), dp(10), 1);
        deux.addView(choisir, reste());
        c.addView(deux, large(12));
    }

    private void essayer(boolean sonne) {
        if (!EcouteService.actives.isEmpty()) return; // ne jamais couper une vraie alerte
        h.removeCallbacksAndMessages(null);
        apercu.arreter();
        memoire.option("sonnerie", sonne); // le vrai choix vient après
        apercu.demarrer(Son.SONNETTE);
        h.postDelayed(this::finApercu, 4000);
    }

    private void choisir(boolean sonne) {
        memoire.option("sonnerie", sonne);
        memoire.option(A_DEMANDER, false);
        // Arrivé par un QR code : on reprend où on en était.
        if (getIntent().getData() != null) startActivity(new Intent(this, RejoindreActivity.class).setData(getIntent().getData()));
        else startActivity(new Intent(this, AccueilActivity.class));
        finish();
    }

    private void finApercu() {
        if (EcouteService.actives.isEmpty()) apercu.arreter();
        else apercu.ceder();
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacksAndMessages(null);
        finApercu();
    }
}
