package io.github.soundflag.app;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.Date;

/** Tous les sons gardés, jour par jour, avec l'appareil qui a entendu. */
public class HistoriqueActivity extends Ecran {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Derniers sons", true);
        String jour = "";
        LinearLayout c = null;
        for (Message m : memoire.historique()) {
            Date d = new Date(m.heure * 1000);
            String j = DateFormat.getDateInstance(DateFormat.FULL).format(d);
            if (!j.equals(jour)) {
                section(j);
                c = carte();
                jour = j;
            }
            LinearLayout l = ligne(), mots = colonne();
            l.setPadding(0, dp(6), 0, dp(6));
            l.addView(pastille(m.son.icone, m.son.couleur));
            mots.addView(texte(m.titre, 16, R.color.encre, true));
            String detail = (m.de.isEmpty() ? "" : "Entendu par " + m.de) + (m.loin ? "\nTu n'étais pas là" : "");
            if (m.essai) detail = "Essai" + (m.de.isEmpty() ? "" : " lancé par " + m.de);
            if (!detail.isEmpty()) mots.addView(note(detail));
            l.addView(mots, reste());
            TextView t = texte(DateFormat.getTimeInstance(DateFormat.SHORT).format(d), 14, R.color.discret, false);
            t.setGravity(Gravity.END);
            t.setPadding(dp(8), 0, 0, 0);
            l.addView(t);
            c.addView(l);
        }
        if (c == null) carte().addView(texte("Rien pour l'instant", 16, R.color.discret, false));
        else page.addView(note("Ce téléphone garde les 100 derniers sons."), large(8));
    }
}
