package io.github.soundflag.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

/** L'appli face au vrai programme du boîtier. Sauté s'il n'est pas à côté (dossier dans SOUNDFLAG_BOITIER). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class MaisonTest {
    private final Context c = RuntimeEnvironment.getApplication();
    private final Memoire m = new Memoire(c);
    private Process boitier;
    private int port;
    private File base;

    @Before
    public void demarrer() throws Exception {
        String d = System.getenv("SOUNDFLAG_BOITIER");
        Assume.assumeTrue("programme du boîtier absent", d != null && new File(d, "serveur/serveur.mjs").exists());
        base = File.createTempFile("maison", ".db");
        m.option("accord-1", true);
        lancer(d);
    }

    private void lancer(String d) throws Exception {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) { port = s.getLocalPort(); }
        ProcessBuilder p = new ProcessBuilder("node", "--no-warnings", "serveur.mjs").directory(new File(d, "serveur")).redirectErrorStream(true).redirectOutput(new File(base.getPath() + ".log"));
        p.environment().putAll(java.util.Map.of("MAISON", "1", "PORT", "" + port, "FICHIER", base.getPath()));
        boitier = p.start();
        attendre(() -> { try { return Maison.saluer(hote()) != null; } catch (java.io.IOException e) { return false; } });
    }

    @After
    public void arreter() throws Exception {
        if (boitier != null) { boitier.destroy(); boitier.waitFor(); }
        for (String s : new String[] {"", "-wal", "-shm", ".log"}) if (base != null) new File(base.getPath() + s).delete();
    }

    private String hote() { return "http://127.0.0.1:" + port; }

    private void attendre(BooleanSupplier quoi) throws Exception {
        for (int i = 0; i < 400 && !quoi.getAsBoolean(); i++) { Thread.sleep(25); shadowOf(Looper.getMainLooper()).idleFor(25, java.util.concurrent.TimeUnit.MILLISECONDS); }
        assertTrue(quoi.getAsBoolean());
    }

    private static String textes(View v) {
        StringBuilder s = new StringBuilder();
        if (v.getVisibility() != View.VISIBLE) return "";
        if (v instanceof TextView) s.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) s.append(textes(((ViewGroup) v).getChildAt(i)));
        return s.toString();
    }

    private static String textes(Activity a) { return textes(a.getWindow().getDecorView()); }

    private static <T extends TextView> T trouver(View v, Class<T> genre, String t) {
        if (genre.isInstance(v) && (t.contentEquals(((TextView) v).getText()) || v instanceof EditText && t.contentEquals(String.valueOf(((EditText) v).getHint())))) return genre.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T x = trouver(((ViewGroup) v).getChildAt(i), genre, t); if (x != null) return x; }
        return null;
    }

    private static void toucher(Activity a, String t) {
        Button b = trouver(a.getWindow().getDecorView(), Button.class, t);
        assertNotNull(t + " dans :\n" + textes(a), b);
        b.performClick();
    }

    private void relier() throws Exception {
        Activity a = Robolectric.buildActivity(MaisonActivity.class).setup().get();
        EditText h = trouver(a.getWindow().getDecorView(), EditText.class, "192.168.1.20:8080");
        h.setText("8.8.8.8:80");
        toucher(a, "Essayer cette adresse");
        assertNotNull("jamais hors de la maison", h.getError());
        h.setText("127.0.0.1:" + port);
        toucher(a, "Essayer cette adresse");
        attendre(() -> textes(a).contains("Relier ce boîtier"));
        toucher(a, "Relier ce boîtier");
        attendre(a::isFinishing);
        assertTrue(m.maison() && m.jeton() != null && m.adresse().startsWith("maison://"));
    }

    @Test(timeout = 90000)
    public void toutLeParcours() throws Exception {
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        Activity accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("À la maison") && !textes(accueil).contains("Je suis dehors"));
        NotificationManager n = c.getSystemService(NotificationManager.class);
        assertEquals(R.drawable.ic_maison, shadowOf(n).getNotification(1).getSmallIcon().getResId());

        // Un essai fait tout le tour : demande chiffrée, puis alerte par le fil.
        service.withIntent(new Intent().setAction(EcouteService.ESSAI).putExtra("cle", "sonnette")).startCommand(0, 2);
        attendre(() -> EcouteService.actives.size() == 1);
        assertTrue(Math.abs(EcouteService.actives.get(0).heure - System.currentTimeMillis() / 1000) < 5);
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 3);

        // QR code, puis demande d'un deuxième téléphone.
        String moi = m.adresse(), jeton = m.jeton();
        Uri lien = Uri.parse(Serveur.demander(moi, jeton, "POST", "/api/invitation", new JSONObject()).getString("lien"));
        ActivityController<RejoindreActivity> r = Robolectric.buildActivity(RejoindreActivity.class, new Intent(Intent.ACTION_VIEW, lien)).setup();
        assertTrue(textes(r.get()), textes(r.get()).contains("SoundFlag-") && textes(r.get()).contains("Boîtier de la maison"));
        trouver(r.get().getWindow().getDecorView(), EditText.class, trouverNom(r.get())).setText("Zoé");
        toucher(r.get(), "Demander à rejoindre");
        attendre(() -> textes(r.get()).contains("Demande envoyée"));
        attendre(() -> shadowOf(n).getNotification(7) != null);
        assertTrue(shadowOf(n).getNotification(7).extras.getCharSequence("android.title").toString().contains("Zoé"));
        ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
        attendre(() -> textes(g.get()).contains("« Zoé » demande"));
        assertTrue(textes(g.get()).contains("Ce téléphone · Reçoit les alertes"));
        toucher(g.get(), "Accepter");
        attendre(() -> !textes(g.get()).contains("demande à rejoindre") && textes(g.get()).contains("Zoé"));
        g.stop();
        attendre(() -> r.get().isFinishing());
        assertNotEquals("le deuxième téléphone a son propre jeton", jeton, m.jeton());
        service.startCommand(0, 4);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && !m.gerant());
        assertTrue(textes(Robolectric.buildActivity(AjouterActivity.class).setup().get()).contains("qui gère la maison doit l'accepter"));
        assertFalse(textes(Robolectric.buildActivity(ReglagesActivity.class).setup().get()).contains("Gérer la maison"));

        // Boîtier débranché : on le dit. Rebranché ailleurs sur le réseau : il est reconnu.
        boitier.destroy();
        boitier.waitFor();
        attendre(() -> Fil.HORS.equals(EcouteService.etat));
        accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("Pas relié à la maison") && textes(accueil).contains("Tu ne recevras pas d'alerte."));
        assertTrue(shadowOf(n).getNotification(1).extras.getCharSequence("android.title").toString().contains("Pas relié à la maison"));
        lancer(System.getenv("SOUNDFLAG_BOITIER"));
        assertEquals(m.adresse(), Maison.saluer(hote()).adresse);
        Maison.hote(m.adresse(), hote());
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat));
        attendre(() -> hote().equals(c.getSharedPreferences("alerte", 0).getString("hote", null)));
        service.destroy();
    }

    private static String trouverNom(Activity a) { return android.os.Build.MODEL; }

    @Test(timeout = 30000)
    public void refus() throws Exception {
        for (String s : new String[] {"maison=x&hote=127.0.0.1:1", "maison=0123456789abcdef&hote=8.8.8.8:80", "maison=0123456789abcdef&hote=https://127.0.0.1", "maison=0123456789abcdef"}) {
            Activity a = Robolectric.buildActivity(RejoindreActivity.class, new Intent(Intent.ACTION_VIEW, Uri.parse("soundflag://rejoindre?" + s + "&invitation=" + "a".repeat(32)))).setup().get();
            assertTrue(s, textes(a).contains("incomplet"));
        }
        relier();
        try {
            Serveur.demander(m.adresse(), "faux", "GET", "/api/maison", null);
            fail();
        } catch (Serveur.Refus e) {
            assertEquals(401, e.code);
        }
        Maison.Trouve t = Maison.saluer(hote());
        assertEquals("pris", t.etat);
        try {
            Maison.reclamer(t, "x");
            fail();
        } catch (Serveur.Refus e) {
            assertEquals(403, e.code);
        }
    }
}
