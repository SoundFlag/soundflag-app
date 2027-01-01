package io.github.soundflag.app;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

/** QR code pour inviter un autre téléphone. Il permet de demander, pas d'entrer : on accepte ensuite, sur la page de gestion ou dans « Gérer la maison ». */
public class AjouterActivity extends Ecran {
    private ImageView image;
    private TextView etat;
    private Button partager;
    private String lien;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Ajouter un téléphone", true);
        page.addView(texte("1. Sur l'autre téléphone, ouvre SoundFlag et touche « Scanner un QR code ». Le bouton est aussi dans ses Réglages, Appareils de la maison.", 17, R.color.encre, false));
        LinearLayout c = carte();
        c.setBackground(forme(this, 0xFFFFFFFF, 22)); // toujours noir sur blanc, même en thème sombre
        c.setGravity(Gravity.CENTER);
        image = new ImageView(this);
        image.setContentDescription("QR code d'invitation");
        c.addView(image, dp(264), dp(264));
        etat = note("");
        etat.setGravity(Gravity.CENTER);
        page.addView(etat, large(6));
        boolean maison = memoire.maison(), gerant = memoire.gerant();
        page.addView(note(maison ? "Il doit être sur le même Wi-Fi." : "Pas encore SoundFlag ? Son appareil photo ouvre une page pour l'installer."), large(4));
        page.addView(texte(!maison ? "2. Accepte-le sur la page de gestion." : gerant ? "2. Accepte-le dans « Gérer la maison »." : "2. Un téléphone qui gère la maison doit l'accepter.", 17, R.color.encre, false), large(10));
        if (gerant) bouton("Gérer la maison", () -> startActivity(new Intent(this, GererActivity.class)));
        else if (!maison) bouton("Ouvrir la page de gestion", () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(memoire.adresse()))));
        partager = pilule("Envoyer le lien", R.color.carte, R.color.encre, 17, () -> startActivity(Intent.createChooser(
                new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, lien), null)));
        page.addView(partager, large(8));
        page.addView(pilule("Nouveau QR code", R.color.carte, R.color.encre, 17, this::demander), large(8));
        demander();
    }

    private void demander() {
        String a = memoire.adresse(), j = memoire.jeton();
        boolean maison = memoire.maison();
        montrer("Un instant…", null);
        if (j == null) {
            finish();
            return;
        }
        new Thread(() -> {
            String recu = null, probleme = "Valable 10 minutes.";
            try {
                recu = Serveur.demander(a, j, "POST", "/api/invitation", new JSONObject()).getString("lien");
            } catch (Serveur.Refus e) {
                probleme = e.getMessage();
            } catch (IOException | JSONException | RuntimeException e) {
                probleme = maison ? "Pas relié à la maison" : "Serveur injoignable";
            }
            String l = recu, p = probleme;
            runOnUiThread(() -> montrer(p, l));
        }).start();
    }

    private void montrer(String mot, String l) {
        lien = l;
        etat.setText(mot);
        partager.setEnabled(l != null);
        if (l == null) {
            image.setImageDrawable(null);
            return;
        }
        BitmapDrawable d = new BitmapDrawable(getResources(), dessiner(l));
        d.setFilterBitmap(false); // carrés nets
        image.setImageDrawable(d);
    }

    /** Un point par carré, agrandi à l'affichage. Fait sur le téléphone : le lien ne part nulle part. */
    static Bitmap dessiner(String t) {
        try {
            BitMatrix m = new QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, 0, 0);
            int n = m.getWidth();
            int[] points = new int[n * n];
            for (int i = 0; i < points.length; i++) points[i] = m.get(i % n, i / n) ? 0xFF000000 : 0xFFFFFFFF;
            return Bitmap.createBitmap(points, n, n, Bitmap.Config.ARGB_8888);
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
