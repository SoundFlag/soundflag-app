package io.github.soundflag.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONException;
import org.json.JSONObject;

/** Demande à GitHub le numéro de la dernière version publiée. Rien n'est installé tout seul. */
final class MiseAJour {
    private static final String PROJET = "soundflag/soundflag-app";
    private static final int JOUR = 24 * 60; // minutes
    static String source = "https://api.github.com/repos/" + PROJET + "/releases/latest";

    private MiseAJour() { }

    static String installee(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /** La version à proposer, ou null. */
    static String disponible(Context c, Memoire m) {
        String v = m.lireTexte("maj-version");
        return m.lireOption("maj", true) && plusRecente(v, installee(c)) ? v : null;
    }

    /** Une fois par jour, sauf si on a coupé. */
    static boolean aVerifier(Memoire m) {
        int ecart = minutes() - m.lireMinute("maj-vue", 0);
        return m.lireOption("maj", true) && (ecart < 0 || ecart >= JOUR);
    }

    /** À appeler hors du fil principal. */
    static void verifier(Memoire m) throws IOException {
        HttpURLConnection k = (HttpURLConnection) new URL(source).openConnection();
        try {
            k.setConnectTimeout(15_000);
            k.setReadTimeout(15_000);
            k.setRequestProperty("User-Agent", "soundflag-app");
            k.setRequestProperty("Accept", "application/vnd.github+json");
            if (k.getResponseCode() != 200) throw new IOException("GitHub : " + k.getResponseCode());
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            InputStream i = k.getInputStream();
            byte[] b = new byte[4096];
            for (int n; (n = i.read(b)) > 0; ) {
                o.write(b, 0, n);
                if (o.size() > 300_000) throw new IOException("Réponse trop longue");
            }
            JSONObject r = new JSONObject(o.toString("UTF-8"));
            String v = r.getString("tag_name").replaceFirst("^v", "");
            if (!v.matches("\\d{1,4}(\\.\\d{1,4}){1,3}")) throw new IOException("Version illisible");
            m.texte("maj-texte", lisible(r.optString("body")));
            m.texte("maj-version", v);
            m.minute("maj-vue", minutes());
        } catch (JSONException e) {
            throw new IOException("Réponse illisible", e);
        } finally {
            k.disconnect();
        }
    }

    /** Ce qui change, et le téléchargement. */
    static void montrer(Activity a, Memoire m) {
        String v = disponible(a, m);
        if (v == null) return;
        new AlertDialog.Builder(a).setTitle("SoundFlag " + v)
                .setMessage(m.lireTexte("maj-texte") + "\n\nTu as la version " + installee(a) + ". Tu peux aussi passer par ton magasin d'applis.")
                .setPositiveButton("Télécharger", (d, i) -> {
                    try {
                        a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + PROJET + "/releases/download/v" + v + "/soundflag-" + v + ".apk")));
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(a, "Aucun navigateur sur ce téléphone", Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton("Plus tard", null).show();
    }

    static boolean plusRecente(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = nombre(x, i) - nombre(y, i);
            if (d != 0) return d > 0;
        }
        return false;
    }

    private static int nombre(String[] t, int i) {
        try {
            return i < t.length ? Integer.parseInt(t[i].replaceFirst("\\D.*", "")) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Le texte de la page de version, sans sa mise en forme. */
    static String lisible(String t) {
        String s = t.replace("\r", "").replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1").replaceAll("(?m)^#+ *", "").replace("**", "").replaceAll("(?m)^[-*] ", "• ").trim();
        return s.length() > 2000 ? s.substring(0, 2000) + "…" : s;
    }

    private static int minutes() {
        return (int) (System.currentTimeMillis() / 60_000);
    }
}
