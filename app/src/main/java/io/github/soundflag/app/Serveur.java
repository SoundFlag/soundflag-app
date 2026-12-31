package io.github.soundflag.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

/** Demandes au serveur. */
final class Serveur {
    /** Réponse négative du serveur, avec un message à montrer. */
    static final class Refus extends IOException {
        final int code;

        Refus(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    private Serveur() {}

    static HttpURLConnection ouvrir(String adresse, String jeton, String methode, String chemin, int silence) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(adresse + chemin).openConnection();
        c.setRequestMethod(methode);
        c.setInstanceFollowRedirects(false); // le jeton ne part jamais ailleurs
        c.setConnectTimeout(15_000);
        c.setReadTimeout(silence);
        c.setRequestProperty("User-Agent", "soundflag-app");
        if (jeton != null) c.setRequestProperty("Authorization", "Bearer " + jeton);
        return c;
    }

    static JSONObject demander(String adresse, String jeton, String methode, String chemin, JSONObject corps) throws IOException {
        HttpURLConnection c = ouvrir(adresse, jeton, methode, chemin, 15_000);
        try {
            if (corps != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.getOutputStream().write(corps.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream i = code == 200 ? c.getInputStream() : c.getErrorStream();
            String t = "";
            if (i != null) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                for (int n; o.size() < 100_000 && (n = i.read(b)) > 0; ) o.write(b, 0, n);
                t = o.toString("UTF-8");
            }
            JSONObject r;
            try {
                r = new JSONObject(t);
            } catch (JSONException e) {
                throw new Refus(code, "Ce n'est pas un serveur SoundFlag");
            }
            if (code != 200) throw new Refus(code, r.optString("erreur", "Erreur du serveur (" + code + ")"));
            return r;
        } finally {
            c.disconnect();
        }
    }

    /** Plusieurs essais en cas de coupure. null si tout va bien, sinon le problème. */
    static String envoyer(String adresse, String jeton, String chemin, JSONObject corps) {
        for (int essai = 0; ; essai++) {
            try {
                demander(adresse, jeton, "POST", chemin, corps);
                return null;
            } catch (Refus e) {
                if (e.code < 500 || essai == 3) return e.getMessage();
            } catch (IOException | RuntimeException e) {
                if (essai == 3) return "Serveur injoignable";
            }
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                return "Arrêté";
            }
        }
    }
}
