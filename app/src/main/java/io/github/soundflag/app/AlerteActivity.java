package io.github.soundflag.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** L'alerte en grand, même téléphone verrouillé. Elle reste jusqu'à « J'ai vu ». */
public class AlerteActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable maj = this::afficher;
    private LinearLayout fond, zone;
    private ImageView image;
    private TextView titre, detail;
    private Button fausse;
    private boolean clair;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = 1;
        getWindow().setAttributes(p);
        getWindow().getDecorView().setSystemUiVisibility(0); // icônes claires dans les barres

        fond = new LinearLayout(this);
        fond.setOrientation(LinearLayout.VERTICAL);
        fond.setFitsSystemWindows(true);
        int marge = Ecran.dp(this, 24);
        fond.setPadding(marge, marge, marge, marge);

        zone = new LinearLayout(this);
        zone.setOrientation(LinearLayout.VERTICAL);
        zone.setGravity(Gravity.CENTER);
        boolean bas = getResources().getConfiguration().screenHeightDp < 480;
        int rond = Ecran.dp(this, bas ? 88 : 184);
        image = new ImageView(this);
        image.setBackground(Ecran.forme(this, 0xFFFFFFFF, 92));
        image.setPadding(rond / 4, rond / 4, rond / 4, rond / 4);
        zone.addView(image, rond, rond);
        titre = texte(bas ? 32 : 46, true);
        titre.setPadding(0, marge, 0, marge / 3);
        detail = texte(22, false);
        ScrollView defile = new ScrollView(this); // très gros textes : le bouton reste visible
        defile.setFillViewport(true);
        defile.addView(zone);
        fond.addView(defile, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        Button vu = new Button(this);
        vu.setText("J'ai vu");
        vu.setTextSize(32);
        vu.setTextColor(0xFF15151F);
        vu.setTypeface(Typeface.create(Typeface.DEFAULT, 700, false));
        vu.setAllCaps(false);
        vu.setStateListAnimator(null);
        vu.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), Ecran.forme(this, 0xFFFFFFFF, 44), null));
        vu.setOnClickListener(v -> EcouteService.lancer(this, EcouteService.VU));
        fond.addView(vu, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ecran.dp(this, bas ? 72 : 112)));
        fausse = new Button(this);
        fausse.setText("Fausse alerte ou pause");
        fausse.setTextSize(18);
        fausse.setTextColor(0xFFFFFFFF);
        fausse.setAllCaps(false);
        fausse.setStateListAnimator(null);
        fausse.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), Ecran.forme(this, 0x33000000, 28), null));
        fausse.setOnClickListener(v -> {
            List<Message> l = EcouteService.actives;
            if (l.isEmpty()) return;
            startActivity(FausseActivity.pour(this, l.get(0)));
            EcouteService.lancer(this, EcouteService.VU); // la personne a vu : l'alerte s'arrête, puis elle dit pourquoi
        });
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ecran.dp(this, 56));
        p2.topMargin = Ecran.dp(this, 12);
        fond.addView(fausse, p2);
        setContentView(fond);
    }

    private TextView texte(int taille, boolean gras) {
        TextView t = new TextView(this);
        t.setTextSize(taille);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        if (gras) t.setTypeface(Typeface.create(Typeface.DEFAULT, 800, false));
        zone.addView(t);
        return t;
    }

    @Override
    protected void onStart() {
        super.onStart();
        EcouteService.ecrans.add(maj);
        afficher();
        clignoter.run();
    }

    @Override
    protected void onStop() {
        super.onStop();
        EcouteService.ecrans.remove(maj);
        h.removeCallbacks(clignoter);
    }

    private void afficher() {
        List<Message> l = EcouteService.actives;
        if (l.isEmpty()) {
            finish();
            return;
        }
        Message m = l.get(0);
        image.setImageResource(m.son.icone);
        image.setImageTintList(ColorStateList.valueOf(m.son.couleur));
        titre.setText(m.titre);
        StringBuilder s = new StringBuilder(EcouteService.detail(m));
        for (Message autre : l.subList(1, Math.min(l.size(), 4))) s.append("\n\n").append(autre.titre).append("\n").append(EcouteService.detail(autre));
        detail.setText(s);
        Ecran.montrer(fausse, m.corrigeable());
        colorer();
    }

    private void colorer() {
        if (EcouteService.actives.isEmpty()) return;
        int c = EcouteService.actives.get(0).son.couleur;
        if (!clair) c = 0xFF000000;
        fond.setBackgroundColor(c);
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(c);
    }

    /** Un changement toutes les 0,5 s : un éclair par seconde. */
    private final Runnable clignoter = new Runnable() {
        @Override
        public void run() {
            clair = !clair;
            colorer();
            h.postDelayed(this, 500);
        }
    };
}
