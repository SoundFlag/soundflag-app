package io.github.soundflag.app;

import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

/** Ouverte par le QR code d'un téléphone déjà relié : demande à rejoindre, puis attend l'accord. */
public class RejoindreActivity extends Ecran {
    private static final long ATTENTE = 3000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String adresse, invitation, jeton;
    private EditText nom;
    private Button demander;
    private TextView etat;
    private boolean visible;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!AvantActivity.accepte(memoire)) {
            startActivity(new Intent(this, AvantActivity.class).setData(getIntent().getData()));
            finish();
            return;
        }
        if (PrevenirActivity.aDemander(memoire)) {
            startActivity(new Intent(this, PrevenirActivity.class).setData(getIntent().getData()));
            finish();
            return;
        }
        entete("Rejoindre un foyer", true);
        // Ce lien peut venir de n'importe où : on montre l'adresse, et rien ne part sans un appui.
        Uri u = getIntent().getData();
        boolean lisible = u != null && u.isHierarchical();
        String s = lisible ? u.getQueryParameter("serveur") : null, hote = lisible ? Maison.verifierHote(u.getQueryParameter("hote")) : null;
        adresse = s != null ? Adresse.verifier(s) : hote != null ? Maison.adresse(u.getQueryParameter("maison")) : null;
        boolean maison = Maison.est(adresse);
        invitation = adresse == null ? null : u.getQueryParameter("invitation");
        if (invitation == null || !invitation.matches("[\\w-]{32}")) {
            page.addView(texte("Ce lien est incomplet. Scanne de nouveau le QR code.", 17, R.color.danger, true));
            return;
        }
        LinearLayout c = carte();
        if (maison) {
            Serveur.reseaux = getSystemService(ConnectivityManager.class);
            if (!adresse.equals(memoire.adresse())) Maison.hote(adresse, hote);
        }
        c.addView(note(maison ? "Boîtier de la maison" : "Serveur"));
        c.addView(texte(maison ? Maison.nom(adresse) : adresse, 17, R.color.encre, true));
        nom = champ(c, "Nom de ce téléphone", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (b == null) nom.setText(memoire.nom());
        etat = texte(memoire.jeton() == null ? maison ? "Ce téléphone doit être sur le Wi-Fi de la maison." : "Continue seulement si tu connais ce serveur." : maison ? "Ce téléphone est déjà relié. Ce boîtier remplacera l'ancien. Tes réglages restent." : "Ce téléphone est déjà relié à un serveur. Le nouveau le remplacera. Tes réglages restent.", 16, R.color.discret, false);
        page.addView(etat, large(12));
        demander = bouton("Demander à rejoindre", this::demander);
        if (b != null) jeton = b.getString("jeton");
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("jeton", jeton);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (jeton != null) attendre();
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        h.removeCallbacksAndMessages(null);
    }

    private void demander() {
        String n = nom.getText().toString().trim();
        memoire.texte("nom-ici", n);
        demander.setEnabled(false);
        etat.setText("Connexion…");
        new Thread(() -> {
            try {
                String j = Serveur.demander(adresse, Maison.est(adresse) ? invitation : null, "POST", "/api/demandes", new JSONObject().put("invitation", invitation).put("nom", n.isEmpty() ? "Téléphone" : n)).getString("jeton");
                h.post(() -> {
                    jeton = j;
                    if (visible) attendre();
                });
            } catch (Serveur.Refus e) {
                h.post(() -> echec(e.getMessage()));
            } catch (IOException | JSONException | RuntimeException e) {
                h.post(() -> echec(Maison.est(adresse) ? "Boîtier introuvable. Ce téléphone est-il sur le Wi-Fi de la maison ?" : "Serveur injoignable."));
            }
        }).start();
    }

    private void echec(String t) {
        jeton = null;
        etat.setText(t);
        demander.setEnabled(true);
    }

    private void attendre() {
        demander.setEnabled(false);
        etat.setText(Maison.est(adresse) ? "Demande envoyée. Il faut maintenant l'accepter sur le téléphone qui gère la maison." : "Demande envoyée. Il faut maintenant l'accepter sur la page de gestion du serveur.");
        String j = jeton;
        new Thread(() -> {
            try {
                boolean oui = "acceptee".equals(Serveur.demander(adresse, j, "GET", "/api/demande", null).optString("etat"));
                h.post(() -> {
                    if (!visible) return;
                    if (!oui) {
                        h.postDelayed(this::attendre, ATTENTE);
                        return;
                    }
                    visible = false;
                    memoire.relier(adresse, j);
                    commencer();
                });
            } catch (Serveur.Refus e) {
                if (e.code == 401) h.post(() -> echec("Demande refusée ou expirée."));
                else if (e.code == 403) h.post(() -> echec(e.getMessage()));
                else reessayer();
            } catch (IOException | RuntimeException e) {
                reessayer();
            }
        }).start();
    }

    private void reessayer() {
        h.post(() -> {
            if (visible) h.postDelayed(this::attendre, ATTENTE);
        });
    }
}
