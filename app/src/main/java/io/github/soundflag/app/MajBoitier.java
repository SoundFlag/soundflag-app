package io.github.soundflag.app;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Mise à jour du boîtier. Il la cherche tout seul, aux heures choisies ; on peut aussi la demander, ou la télécharger pour lui s'il n'a pas internet.
 * C'est lui qui vérifie la signature, garde l'ancienne version et la remet si la nouvelle ne marche pas.
 */
final class MajBoitier {
    static String source = "https://github.com/SoundFlag/soundflag-box/releases/latest/download/boitier.maj";
    /** Le boîtier refuse les demandes de plus de 128 Ko, une fois chiffrées. */
    private static final int MORCEAU = 60_000, MAX = 12 << 20, TETE = 64 << 10, ESSAIS = 8;
    static long attente = 1500; // entre deux essais, un peu plus à chaque fois

    final String version;
    /** La plus ancienne appli qui marche avec cette version du boîtier. */
    final int appli;

    private MajBoitier(String version, int appli) {
        this.version = version;
        this.appli = appli;
    }

    /** La version à installer à la main, ou null. Si le boîtier s'en charge, rien n'est demandé à GitHub. Hors du fil principal. */
    static String aInstaller(Memoire m) throws IOException {
        JSONObject o = Serveur.demander(m.adresse(), m.jeton(), "GET", "/api/maison", null), c = o.optJSONObject("creneau"), b = o.optJSONObject("boitier");
        if (c == null || b == null || c.optBoolean("auto", true)) return null;
        String v = publiee().version;
        return MiseAJour.plusRecente(v, b.optString("version")) ? v : null;
    }

    /** Ce qui est publié. À appeler hors du fil principal. */
    static MajBoitier publiee() throws IOException {
        byte[] b = telecharger(TETE);
        // 64 octets de signature, puis, compressés, une ligne de description et les fichiers.
        if (b.length < 100) throw new IOException("Mise à jour illisible");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(b, 64, b.length - 64)), "UTF-8"))) {
            JSONObject o = new JSONObject(String.valueOf(r.readLine()));
            String v = o.getString("version");
            if (!v.matches("\\d{1,4}(\\.\\d{1,4}){1,2}")) throw new IOException("Version illisible");
            return new MajBoitier(v, o.optInt("appli"));
        } catch (JSONException e) {
            throw new IOException("Mise à jour illisible", e);
        }
    }

    private static byte[] telecharger(int max) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(source).openConnection();
        try {
            c.setConnectTimeout(15_000);
            c.setReadTimeout(20_000);
            c.setRequestProperty("User-Agent", "soundflag-app");
            if (max < MAX) c.setRequestProperty("Range", "bytes=0-" + (max - 1));
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("GitHub : " + code);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            InputStream i = c.getInputStream();
            byte[] b = new byte[8192];
            for (int n; o.size() < max && (n = i.read(b, 0, Math.min(b.length, max - o.size()))) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    /** seul : le boîtier télécharge lui-même. Sinon, ce téléphone le fait pour lui. À appeler hors du fil principal. */
    static void lancer(String adresse, String jeton, boolean seul, java.util.function.Consumer<String> dire) throws IOException {
        if (seul) {
            Serveur.demander(adresse, jeton, "POST", "/api/maison/telecharger", new JSONObject());
            return;
        }
        dire.accept("Ce téléphone télécharge la mise à jour… Reste sur cette page.");
        byte[] paquet;
        try {
            paquet = telecharger(MAX);
        } catch (IOException e) {
            throw new Serveur.Refus(0, "Ce téléphone n'a pas pu télécharger la mise à jour. Rien n'a changé. Vérifie son internet, puis recommence." + cause(e));
        }
        boolean doublon = false; // le morceau d'avant a été refusé comme un doublon
        for (int a = 0; a < paquet.length; a += MORCEAU) {
            byte[] m = Arrays.copyOfRange(paquet, a, Math.min(paquet.length, a + MORCEAU));
            int fait = (int) (100L * a / paquet.length);
            dire.accept("Envoi au boîtier : " + fait + " %. Reste sur cette page.");
            try {
                envoyer(adresse, jeton, new JSONObject().put("a", a).put("total", paquet.length).put("m", Base64.getEncoder().encodeToString(m)));
                doublon = false;
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            } catch (Serveur.Refus e) {
                // Déjà reçu : sa réponse s'était perdue, et il a été renvoyé, par nous ou par Android. S'il manquait vraiment, le suivant est refusé aussi.
                if (a == 0 || doublon || !String.valueOf(e.getMessage()).startsWith("Envoi interrompu")) throw e;
                doublon = true;
            } catch (IOException e) {
                throw new Serveur.Refus(0, (a == 0 ? "Ce téléphone n'arrive pas à parler au boîtier en direct. Vérifie qu'il est sur le Wi-Fi de la maison, sans VPN." : "L'envoi au boîtier s'est coupé à " + fait + " %. Rapproche ce téléphone et le boîtier de la box.") + " Rien n'a changé, tu peux recommencer." + cause(e));
            }
        }
    }

    /** Une petite coupure du Wi-Fi ne doit pas tout arrêter. */
    private static void envoyer(String adresse, String jeton, JSONObject morceau) throws IOException {
        for (int essai = 1; ; essai++) try {
            Maison.demander(adresse, jeton, "POST", "/api/maison/maj", morceau, true);
            return;
        } catch (Serveur.Refus e) {
            throw e;
        } catch (IOException e) {
            if (essai == ESSAIS) throw e;
            try {
                Thread.sleep(attente * essai);
            } catch (InterruptedException x) {
                throw e;
            }
        }
    }

    /** Pour comprendre une capture d'écran. Jamais d'adresse. */
    private static String cause(IOException e) {
        return "\n\n(" + e.getClass().getSimpleName() + ")";
    }
}
