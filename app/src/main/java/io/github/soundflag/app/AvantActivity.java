package io.github.soundflag.app;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Html;
import android.widget.Button;
import android.widget.CheckBox;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ce que SoundFlag n'est pas. À accepter une fois, puis à relire depuis les réglages. */
public class AvantActivity extends Ecran {
    /** À changer si le texte change vraiment : il sera alors montré de nouveau. */
    private static final String ACCORD = "accord-1";
    private static final String[] POINTS = {
        "Ce n'est <b>pas un dispositif médical</b>, ni reconnu comme tel. Il ne remplace ni un appareil auditif, ni un implant, ni un avis médical.",
        "Il ne remplace <b>pas un détecteur de fumée</b>, une alarme ou la surveillance d'un enfant.",
        "Il <b>peut se tromper</b> ou manquer un son. Ne compte jamais sur lui seul pour ta sécurité.",
        "Il est gratuit et fourni <b>sans garantie</b>. Ses auteurs ne sont pas responsables des dommages, dans les limites de la loi.",
    };

    static boolean accepte(Memoire m) {
        return m.lireOption(ACCORD, false);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        boolean relire = accepte(memoire);
        entete(relire ? "Avertissement" : "Avant de commencer", relire);
        ImageView panneau = new ImageView(this);
        panneau.setImageResource(R.drawable.panneau);
        panneau.setContentDescription("Attention");
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(72), dp(72));
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.topMargin = dp(8);
        page.addView(panneau, relire ? 1 : 0, p); // sous la flèche de retour quand on relit
        page.addView(texte("SoundFlag peut t'aider à remarquer les sons de la maison. C'est une aide en plus, si tu le souhaites.", 17, R.color.encre, false));
        LinearLayout c = carte();
        for (String point : POINTS) {
            TextView t = texte("", 16, R.color.encre, false);
            t.setText(Html.fromHtml(point, Html.FROM_HTML_MODE_COMPACT));
            t.setPadding(0, dp(8), 0, dp(8));
            c.addView(t);
        }
        if (relire) return;
        CheckBox lu = new CheckBox(this);
        lu.setText("J'ai lu et compris");
        lu.setTextSize(17);
        lu.setTextColor(getColor(R.color.encre));
        lu.setButtonTintList(ColorStateList.valueOf(getColor(R.color.marque)));
        lu.setMinHeight(dp(52));
        page.addView(lu, large(8));
        Button continuer = bouton("Continuer", this::continuer);
        Runnable regler = () -> {
            continuer.setEnabled(lu.isChecked());
            continuer.setAlpha(lu.isChecked() ? 1 : 0.4f);
        };
        lu.setOnCheckedChangeListener((v, oui) -> regler.run());
        regler.run();
    }

    private void continuer() {
        memoire.option(ACCORD, true);
        PrevenirActivity.prevoir(memoire);
        // Arrivé par un QR code : on reprend où on en était.
        if (getIntent().getData() != null) startActivity(new Intent(this, RejoindreActivity.class).setData(getIntent().getData()));
        else startActivity(new Intent(this, AccueilActivity.class));
        finish();
    }
}
