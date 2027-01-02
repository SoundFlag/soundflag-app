package io.github.soundflag.app;

import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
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

    /** Pour dire au serveur si on est en Wi-Fi ou non. Sert aussi à trouver le Wi-Fi de la maison. */
    static volatile ConnectivityManager reseaux;

    private Serveur() {}

    /** wifi (ou câble), mobile, vpn, ou vide si on ne sait pas. Aucune position, aucun nom de Wi-Fi. */
    static String reseau() {
        ConnectivityManager r = reseaux;
        NetworkCapabilities n = r == null ? null : r.getNetworkCapabilities(r.getActiveNetwork());
        if (n == null) return "";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "vpn";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "mobile";
        return n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "wifi" : "";
    }

    /** Les messages qui arrivent un par un, tant que la connexion tient. */
    interface Flux {
        int code() throws IOException;

        /** null à la fin. */
        String ligne() throws IOException;

        /** Peut être appelé depuis un autre fil, pour couper. */
        void fermer();
    }

    static Flux fil(String adresse, String jeton, long depuis, int silence) throws IOException {
        String chemin = "/api/fil" + (depuis < 0 ? "" : "?depuis=" + depuis);
        if (Maison.est(adresse)) return new Maison.Flux(adresse, jeton, "GET " + chemin, new JSONObject(), silence);
        HttpURLConnection c = ouvrir(adresse, jeton, "GET", chemin, silence);
        return new Flux() {
            private BufferedReader r;

            @Override
            public int code() throws IOException {
                return c.getResponseCode();
            }

            @Override
            public String ligne() throws IOException {
                if (r == null) r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                return r.readLine();
            }

            @Override
            public void fermer() {
                c.disconnect();
            }
        };
    }

    private static HttpURLConnection ouvrir(String adresse, String jeton, String methode, String chemin, int silence) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(adresse + chemin).openConnection();
        c.setRequestMethod(methode);
        c.setInstanceFollowRedirects(false); // le jeton ne part jamais ailleurs
        c.setConnectTimeout(15_000);
        c.setReadTimeout(silence);
        c.setRequestProperty("User-Agent", "soundflag-app");
        c.setRequestProperty("X-Reseau", reseau());
        if (jeton != null) c.setRequestProperty("Authorization", "Bearer " + jeton);
        return c;
    }

    static JSONObject demander(String adresse, String jeton, String methode, String chemin, JSONObject corps) throws IOException {
        if (Maison.est(adresse)) return Maison.demander(adresse, jeton, methode, chemin, corps);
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

    /** Ce téléphone a-t-il internet, d'après Android ? Dans le doute, oui. */
    static boolean internet() {
        android.net.ConnectivityManager r = reseaux;
        if (r == null) return true;
        android.net.Network n = r.getActiveNetwork();
        android.net.NetworkCapabilities c = n == null ? null : r.getNetworkCapabilities(n);
        return n != null && (c == null || c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED));
    }

    /** Plusieurs essais en cas de coupure. null si tout va bien, sinon le problème. */
    static String envoyer(String adresse, String jeton, String chemin, JSONObject corps, Consumer<JSONObject> reussi) {
        for (int essai = 0; ; essai++) {
            try {
                JSONObject r = demander(adresse, jeton, "POST", chemin, corps);
                if (reussi != null) reussi.accept(r);
                return null;
            } catch (Refus e) {
                if (e.code < 500 || essai == 3) return e.getMessage();
            } catch (IOException | RuntimeException e) {
                if (essai == 3) return Maison.est(adresse) ? "Pas relié à la maison" : "Serveur injoignable";
            }
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                return "Arrêté";
            }
        }
    }
}
