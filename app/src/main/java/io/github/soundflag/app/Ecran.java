package io.github.soundflag.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** Page qui défile : grand titre, cartes arrondies, gros textes et gros boutons. */
abstract class Ecran extends Activity {
    LinearLayout page;
    Memoire memoire;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        memoire = new Memoire(this);
        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        s.setVerticalScrollBarEnabled(false);
        page = colonne();
        page.setPadding(dp(16), dp(4), dp(16), dp(20));
        s.addView(page);
        setContentView(s);
    }

    int dp(float n) {
        return dp(this, n);
    }

    static int dp(Context c, float n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable forme(Context c, int couleur, float rayon) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(couleur);
        g.setCornerRadius(dp(c, rayon));
        return g;
    }

    /** Fond arrondi qui réagit au doigt. */
    Drawable touche(int couleur, float rayon) {
        return new RippleDrawable(ColorStateList.valueOf(0x33808080), forme(this, couleur, rayon), forme(this, -1, rayon));
    }

    LinearLayout colonne() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout ligne() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout carte() {
        LinearLayout l = colonne();
        l.setBackground(forme(this, getColor(R.color.carte), 22));
        l.setPadding(dp(14), dp(8), dp(14), dp(8));
        page.addView(l, large(8));
        return l;
    }

    /** Toute la largeur, avec un espace au-dessus. */
    LinearLayout.LayoutParams large(int haut) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(haut);
        return p;
    }

    static LinearLayout.LayoutParams reste() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }

    TextView texte(String t, int taille, int couleur, boolean gras) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(taille);
        v.setTextColor(getColor(couleur));
        if (gras) v.setTypeface(Typeface.create(Typeface.DEFAULT, 700, false));
        return v;
    }

    /** Grand titre de la page, avec une flèche ou un bouton à côté. */
    LinearLayout entete(String t, boolean retour) {
        LinearLayout l = ligne();
        l.setMinimumHeight(dp(52));
        if (retour) {
            l.addView(rond(R.drawable.ic_retour, "Retour", this::finish));
            l.addView(new View(this), dp(8), 1);
        }
        TextView v = texte(t, 25, R.color.encre, true);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, Math.min(30, 25 * getResources().getConfiguration().fontScale)); // déjà gros : un long mot doit tenir
        v.setAccessibilityHeading(true);
        l.addView(v, reste());
        page.addView(l);
        return l;
    }

    TextView section(String t) {
        TextView v = texte(t, 17, R.color.encre, true);
        v.setAccessibilityHeading(true);
        v.setPadding(dp(4), dp(18), 0, 0);
        page.addView(v);
        return v;
    }

    ImageView rond(int icone, String description, Runnable action) {
        ImageView v = new ImageView(this);
        v.setImageResource(icone);
        v.setImageTintList(ColorStateList.valueOf(getColor(R.color.encre)));
        v.setContentDescription(description);
        v.setBackground(touche(getColor(R.color.carte), 24));
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        v.setOnClickListener(x -> action.run());
        return v;
    }

    /** Icône blanche dans un carré arrondi de la couleur du son. */
    ImageView pastille(int icone, int couleur) {
        ImageView v = new ImageView(this);
        v.setImageResource(icone);
        v.setBackground(forme(this, couleur, 12));
        v.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(36), dp(36));
        p.setMarginEnd(dp(12));
        v.setLayoutParams(p);
        return v;
    }

    Button pilule(String t, int fond, int encre, int taille, Runnable action) {
        Button v = new Button(this);
        v.setText(t);
        v.setAllCaps(false);
        v.setTextSize(taille);
        v.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        v.setTextColor(getColor(encre));
        v.setBackground(touche(getColor(fond), 32));
        v.setStateListAnimator(null);
        v.setMinWidth(0);
        v.setMinimumWidth(0);
        v.setMinHeight(dp(48));
        v.setPadding(dp(16), 0, dp(16), 0);
        v.setOnClickListener(x -> action.run());
        return v;
    }

    /** Bouton principal, sur toute la largeur. */
    Button bouton(String t, Runnable action) {
        Button v = pilule(t, R.color.marque, R.color.surMarque, 17, action);
        v.setMinHeight(dp(52));
        page.addView(v, large(10));
        return v;
    }

    EditText champ(LinearLayout ou, String nom, String exemple, int genre) {
        TextView t = texte(nom, 15, R.color.discret, false);
        t.setPadding(dp(4), dp(6), 0, dp(4));
        ou.addView(t);
        EditText v = new EditText(this);
        v.setId(View.generateViewId());
        t.setLabelFor(v.getId());
        v.setHint(exemple);
        v.setInputType(genre);
        v.setSingleLine();
        v.setTextSize(17);
        v.setTextColor(getColor(R.color.encre));
        v.setHintTextColor(getColor(R.color.discret));
        v.setBackground(forme(this, getColor(R.color.creux), 14));
        v.setPadding(dp(16), 0, dp(16), 0);
        v.setMinHeight(dp(48));
        ou.addView(v, large(0));
        return v;
    }

    /** Ouvre le mode d'emploi du boîtier au bon titre, dans le navigateur. */
    View guide(String t, String titre) {
        return pilule(t, R.color.creux, R.color.encre, 16, () -> {
            try {
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/SoundFlag/soundflag-box#" + android.net.Uri.encode(titre))));
            } catch (android.content.ActivityNotFoundException e) {
                android.widget.Toast.makeText(this, "Aucun navigateur sur ce téléphone.", android.widget.Toast.LENGTH_LONG).show();
            }
        });
    }

    TextView note(String t) {
        return texte(t, 15, R.color.discret, false);
    }

    @SuppressWarnings("UseSwitchCompatOrMaterialCode")
    Switch option(LinearLayout ou, String t, String nom, boolean defaut, Runnable suite) {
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
        return c;
    }

    /** Un seul choix parmi quelques mots, côte à côte. */
    RadioGroup choix(String nom, String[] mots, int actuel, IntConsumer action) {
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setBackground(forme(this, getColor(R.color.creux), 24));
        g.setPadding(dp(3), dp(3), dp(3), dp(3));
        g.setContentDescription(nom);
        for (int i = 0; i < mots.length; i++) {
            int n = i;
            RadioButton r = new RadioButton(this);
            r.setId(View.generateViewId());
            r.setSaveEnabled(false);
            r.setText(mots[i]);
            r.setTextSize(15);
            r.setTextColor(getColorStateList(R.color.choix_texte));
            r.setButtonDrawable(null);
            r.setBackgroundResource(R.drawable.choix);
            r.setGravity(Gravity.CENTER);
            r.setPadding(0, 0, 0, 0);
            r.setMinHeight(dp(42));
            g.addView(r, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (i == actuel) g.check(r.getId());
            r.setOnClickListener(x -> action.accept(n));
        }
        return g;
    }

    boolean sansLimite() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    @SuppressLint("BatteryLife") // une alerte de sécurité doit arriver même en veille
    Intent demandeVeille() {
        return new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
    }

    /** Avant d'écouter : dire ce que cela coûte. */
    void avertirBatterie(Runnable oui, Runnable non) {
        new AlertDialog.Builder(this).setTitle("L'écoute use la batterie")
                .setMessage("Le micro reste allumé en continu. Laisse le téléphone branché si tu peux."
                        + (sansLimite() ? "" : "\n\nAndroid va ensuite te demander de retirer la limite de batterie. Accepte : sinon, il peut couper l'écoute."))
                .setPositiveButton("Écouter", (d, i) -> oui.run()).setNegativeButton("Annuler", (d, i) -> non.run())
                .setOnCancelListener(d -> non.run()).show();
    }

    /** Tout est prêt : l'accueil, puis la demande d'Android sur la batterie. */
    void commencer() {
        Intent accueil = new Intent(this, AccueilActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivities(sansLimite() ? new Intent[] {accueil} : new Intent[] {accueil, demandeVeille()});
        finish();
    }

    static final int MICRO = 1;

    /** Demande le micro. Si la personne a déjà refusé pour de bon, ouvre les réglages du téléphone. */
    void autoriserMicro() {
        if (memoire.lireOption("demande-micro", false) && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
        memoire.option("demande-micro", true);
        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, MICRO);
    }

    static void montrer(View v, boolean oui) {
        v.setVisibility(oui ? View.VISIBLE : View.GONE);
    }
}
