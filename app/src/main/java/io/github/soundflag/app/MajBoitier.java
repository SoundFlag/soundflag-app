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
    private static final int MORCEAU = 60_000, MAX = 12 << 20, TETE = 64 << 10;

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
    static void lancer(String adresse, String jeton, boolean seul) throws IOException {
        if (seul) {
            Serveur.demander(adresse, jeton, "POST", "/api/maison/telecharger", new JSONObject());
            return;
        }
        byte[] paquet = telecharger(MAX);
        for (int a = 0; a < paquet.length; a += MORCEAU) {
            byte[] m = Arrays.copyOfRange(paquet, a, Math.min(paquet.length, a + MORCEAU));
            try {
                Serveur.demander(adresse, jeton, "POST", "/api/maison/maj", new JSONObject().put("a", a).put("total", paquet.length).put("m", Base64.getEncoder().encodeToString(m)));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
