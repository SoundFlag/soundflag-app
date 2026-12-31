package io.github.soundflag.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

/** Reste branché sur le serveur et se rebranche tout seul. */
final class Fil implements Runnable {
    interface Suivi {
        /** Numéro du dernier message reçu, ou -1 la première fois. */
        long depuis();

        void ligne(JSONObject o);

        /** probleme : null si tout va bien. */
        void etat(String probleme);
    }

    static final String RETIRE = "Ce téléphone a été retiré du serveur";
    /** Le serveur donne un signe de vie toutes les 30 s. */
    static final int SILENCE_MAX = 75_000;
    private static final long[] ATTENTES = {1000, 3000, 10_000, 30_000};

    private final String adresse, jeton;
    private final Suivi suivi;
    private volatile boolean arrete;
    private volatile HttpURLConnection connexion;
    private final Object reveil = new Object();
    private boolean secoue;

    Fil(String adresse, String jeton, Suivi suivi) {
        this.adresse = adresse;
        this.jeton = jeton;
        this.suivi = suivi;
    }

    @Override
    public void run() {
        int echecs = 0;
        while (!arrete) {
            String probleme = "Connexion coupée";
            try {
                long depuis = suivi.depuis();
                HttpURLConnection c = Serveur.ouvrir(adresse, jeton, "GET", "/api/fil" + (depuis < 0 ? "" : "?depuis=" + depuis), SILENCE_MAX);
                connexion = c;
                int code = c.getResponseCode();
                if (code == 200) {
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                        for (String ligne; !arrete && (ligne = r.readLine()) != null; ) {
                            JSONObject o = lire(ligne);
                            if (o == null) continue; // une ligne illisible ne coupe pas l'écoute
                            echecs = 0;
                            suivi.etat(null);
                            suivi.ligne(o);
                        }
                    }
                } else if (code == 401) {
                    probleme = RETIRE;
                    echecs = ATTENTES.length;
                } else {
                    probleme = "Erreur du serveur (" + code + ")";
                }
            } catch (IOException | RuntimeException e) { // une coupure en plein échange ne doit jamais arrêter l’écoute
                probleme = "Serveur injoignable";
            } finally {
                HttpURLConnection c = connexion;
                if (c != null) c.disconnect();
            }
            if (arrete) return;
            suivi.etat(probleme);
            attendre(ATTENTES[Math.min(echecs++, ATTENTES.length - 1)]);
        }
    }

    private static JSONObject lire(String ligne) {
        try {
            return new JSONObject(ligne);
        } catch (JSONException e) {
            return null;
        }
    }

    private void attendre(long ms) {
        synchronized (reveil) {
            try {
                if (!secoue) reveil.wait(ms);
            } catch (InterruptedException e) {
                arrete = true;
            }
            secoue = false;
        }
    }

    /** Le réseau vient de changer : se rebrancher tout de suite. Ne pas appeler depuis le fil principal. */
    void rebrancher() {
        synchronized (reveil) {
            secoue = true;
            reveil.notifyAll();
        }
        HttpURLConnection c = connexion;
        if (c != null) c.disconnect();
    }

    void arreter() {
        arrete = true;
        rebrancher();
    }
}
