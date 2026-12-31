package io.github.soundflag.app;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

/** Première ouverture : adresse du serveur et code donné par sa page de gestion. */
public class RelierActivity extends Ecran {
    private EditText adresse, code, nom;
    private Button relier;
    private TextView probleme;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Relier ce téléphone", false);
        TextView aide = texte("L'adresse et le code sont sur la page de gestion de ton serveur, bouton « Ajouter un téléphone ».", 15, R.color.discret, false);
        aide.setPadding(0, 0, 0, dp(4));
        page.addView(aide);
        LinearLayout c = carte();
        adresse = champ(c, "Adresse du serveur", "https://…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        code = champ(c, "Code", "ABCD-EFGH",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        nom = champ(c, "Nom de ce téléphone", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (b == null) nom.setText(Build.MODEL);
        probleme = texte("", 17, R.color.danger, true);
        probleme.setPadding(dp(4), dp(12), 0, 0);
        page.addView(probleme);
        montrer(probleme, false);
        relier = bouton("Relier", this::relier);
    }

    private void relier() {
        String a = Adresse.verifier(adresse.getText().toString()), n = nom.getText().toString().trim();
        if (a == null) {
            adresse.setError("Adresse incorrecte. Elle commence par https://");
            return;
        }
        JSONObject corps;
        try {
            corps = new JSONObject().put("genre", "telephone").put("code", code.getText().toString()).put("nom", n.isEmpty() ? "Téléphone" : n);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        relier.setEnabled(false);
        probleme.setText("Connexion…");
        montrer(probleme, true);
        new Thread(() -> {
            String erreur = null;
            try {
                memoire.relier(a, Serveur.demander(a, null, "POST", "/api/jumeler", corps).getString("jeton"));
            } catch (Serveur.Refus e) {
                erreur = e.getMessage();
            } catch (IOException | JSONException | RuntimeException e) {
                erreur = "Serveur injoignable. Vérifie l'adresse.";
            }
            String fin = erreur;
            runOnUiThread(() -> {
                relier.setEnabled(true);
                if (fin != null) probleme.setText(fin);
                else {
                    startActivity(new Intent(this, AccueilActivity.class));
                    finish();
                }
            });
        }).start();
    }
}
