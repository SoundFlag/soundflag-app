package io.github.soundflag.app;

import android.content.Context;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Mise à jour du boîtier, livrée avec l'appli et envoyée par le téléphone qui gère la maison : le boîtier n'a pas besoin d'internet.
 * C'est lui qui vérifie la signature, garde l'ancienne version et la remet si la nouvelle ne marche pas.
 */
final class MajBoitier {
    /** Le boîtier refuse les demandes de plus de 128 Ko, une fois chiffrées. */
    private static final int MORCEAU = 60_000;
    /** Fichier donné par les essais. */
    static byte[] essai;

    final byte[] paquet;
    final String version;

    private MajBoitier(byte[] paquet, String version) {
        this.paquet = paquet;
        this.version = version;
    }

    /** null si cette version de l'appli n'en contient pas. */
    static MajBoitier livree(Context c) {
        try {
            byte[] b = essai;
            if (b == null) try (InputStream i = c.getAssets().open("boitier.maj")) {
                b = lire(i);
            }
            // 64 octets de signature, puis, compressés, une ligne de description et les fichiers.
            String v;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(b, 64, b.length - 64)), "UTF-8"))) {
                v = new JSONObject(r.readLine()).getString("version");
            }
            return new MajBoitier(b, v);
        } catch (IOException | JSONException | RuntimeException e) {
            return null;
        }
    }

    private static byte[] lire(InputStream i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }

    /** À appeler hors du fil principal. Le boîtier commence dès qu'il a tout reçu. */
    void envoyer(String adresse, String jeton) throws IOException {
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
