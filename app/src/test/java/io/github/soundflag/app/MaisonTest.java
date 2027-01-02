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
    private Process boitier, relais;
    private int port;
    private boolean wifi;
    private java.util.Map<String, String> plus = java.util.Map.of();
    private File base;

    @Before
    public void demarrer() throws Exception {
        String d = System.getenv("SOUNDFLAG_BOITIER");
        Assume.assumeTrue("programme du boîtier absent", d != null && new File(d, "serveur/main.go").exists());
        base = File.createTempFile("maison", ".db");
        m.option("accord-1", true);
        if (programme == null) {
            File p = File.createTempFile("soundflag", ".exe"); // le boîtier est en Go : GO, ou « go »
            p.deleteOnExit();
            construire(p, "serveur");
            programme = p;
        }
        lancer(programme);
    }

    private static File programme;

    private static void construire(File p, String dossier) throws Exception {
        String go = System.getenv("GO");
        assertEquals(0, new ProcessBuilder(go == null ? "go" : go, "build", "-o", p.getPath(), ".").directory(new File(System.getenv("SOUNDFLAG_BOITIER"), dossier)).inheritIO().start().waitFor());
    }

    private void lancer(File quoi) throws Exception {
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) { port = s.getLocalPort(); }
        ProcessBuilder p = new ProcessBuilder(quoi.getPath()).redirectErrorStream(true).redirectOutput(new File(base.getPath() + ".log"));
        p.environment().putAll(java.util.Map.of("MAISON", "1", "HOTE", "127.0.0.1", "PORT", "" + port, "FICHIER", base.getPath(), "WIFI", wifi ? "1" : "", "NMCLI", new File(System.getenv("SOUNDFLAG_BOITIER"), "serveur/faux-nmcli.mjs").getPath(), "FAUX_NMCLI", base.getPath() + ".nm"));
        p.environment().putAll(plus);
        boitier = p.start();
        attendre(() -> { try { return ((java.net.HttpURLConnection) new java.net.URL(hote() + "/sante").openConnection()).getResponseCode() == 200; } catch (java.io.IOException e) { return false; } });
    }

    @After
    public void arreter() throws Exception {
        if (relais != null) { relais.destroy(); relais.waitFor(); }
        if (boitier != null) { boitier.destroy(); boitier.waitFor(); }
        for (String s : new String[] {"", "-wal", "-shm", ".log", ".nm", ".relais"}) if (base != null) new File(base.getPath() + s).delete();
    }

    private static void ecrire(File f, String t) throws java.io.IOException { java.nio.file.Files.write(f.toPath(), t.getBytes("UTF-8")); }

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

    private static java.util.List<Button> boutons(View v, String t) {
        java.util.List<Button> l = new java.util.ArrayList<>();
        if (v instanceof Button && t.contentEquals(((Button) v).getText())) l.add((Button) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(boutons(((ViewGroup) v).getChildAt(i), t));
        return l;
    }

    private static void toucher(Activity a, String t) {
        Button b = trouver(a.getWindow().getDecorView(), Button.class, t);
        assertNotNull(t + " dans :\n" + textes(a), b);
        b.performClick();
    }

    private void relier() throws Exception {
        Activity a = relierSansFinir();
        attendre(a::isFinishing);
    }

    private Activity relierSansFinir() throws Exception {
        Activity a = Robolectric.buildActivity(MaisonActivity.class).setup().get();
        EditText h = trouver(a.getWindow().getDecorView(), EditText.class, "192.168.1.20:8080");
        h.setText("8.8.8.8:80");
        toucher(a, "Essayer cette adresse");
        assertNotNull("jamais hors de la maison", h.getError());
        h.setText("127.0.0.1:" + port);
        toucher(a, "Essayer cette adresse");
        attendre(() -> textes(a).contains("Relier ce boîtier"));
        String avant = m.adresse();
        toucher(a, "Relier ce boîtier");
        attendre(() -> m.adresse() != null && !m.adresse().equals(avant));
        assertTrue(m.maison() && m.jeton() != null && m.adresse().startsWith("maison://"));
        return a;
    }

    /** Le boîtier demande une appli plus récente : ce téléphone l'apprend, et celui qui gère voit lequel est en retard. */
    @Test(timeout = 60000)
    public void appliTropAncienne() throws Exception {
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat));
        NotificationManager n = c.getSystemService(NotificationManager.class);
        java.lang.reflect.Method recevoir = EcouteService.class.getDeclaredMethod("recevoir", JSONObject.class);
        recevoir.setAccessible(true);
        recevoir.invoke(service.get(), new JSONObject("{\"type\":\"appli\",\"voulue\":" + BuildConfig.VERSION_CODE + "}"));
        assertFalse(MiseAJour.tropAncienne(m));
        recevoir.invoke(service.get(), new JSONObject("{\"type\":\"appli\",\"voulue\":9999}"));
        assertNotNull(shadowOf(n).getNotification(10));
        Activity a = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(a).contains("Appli trop ancienne"));
        recevoir.invoke(service.get(), new JSONObject("{\"type\":\"appli\",\"voulue\":0}"));
        assertNull(shadowOf(n).getNotification(10));
        assertFalse(textes(a).contains("Appli trop ancienne"));
        JSONObject moi = Serveur.demander(m.adresse(), m.jeton(), "GET", "/api/maison", null).getJSONArray("appareils").getJSONObject(0);
        assertEquals("le boîtier sait quelle appli il a en face", BuildConfig.VERSION_CODE, moi.getInt("appli"));
        service.destroy();
    }

    /** Remis à zéro, un boîtier garde son numéro : le téléphone qui le connaissait doit pouvoir le relier à nouveau. */
    @Test(timeout = 60000)
    public void remisAZero() throws Exception {
        m.relier(Maison.saluer(hote()).adresse, "ancien");
        Activity r = Robolectric.buildActivity(ReglagesActivity.class, ReglagesActivity.page(c, ReglagesActivity.Partie.APPAREILS)).setup().get();
        toucher(r, "Relier à nouveau");
        Activity a = Robolectric.buildActivity(MaisonActivity.class).setup().get();
        trouver(a.getWindow().getDecorView(), EditText.class, "192.168.1.20:8080").setText("127.0.0.1:" + port);
        toucher(a, "Essayer cette adresse");
        attendre(() -> textes(a).contains("Il a été remis à zéro"));
        toucher(a, "Relier ce boîtier");
        attendre(a::isFinishing);
        assertNotEquals("ancien", m.jeton());
        Serveur.demander(m.adresse(), m.jeton(), "GET", "/api/maison", null);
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
        assertTrue(textes(g.get()).contains("Ce téléphone · Gère la maison · Reçoit les alertes"));
        toucher(g.get(), "Accepter");
        attendre(() -> !textes(g.get()).contains("demande à rejoindre") && textes(g.get()).contains("Zoé"));
        assertTrue(textes(g.get()), textes(g.get()).contains("Ce téléphone · Gère la maison") && textes(g.get()).contains("Un seul téléphone gère la maison"));
        java.util.List<Button> modifier = boutons(g.get().getWindow().getDecorView(), "Modifier");
        for (Button x : modifier) { // celui de Zoé : le seul qui propose les droits
            x.performClick();
            Button droits = trouver(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView(), Button.class, "Le laisser gérer la maison");
            if (droits == null) { org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss(); continue; }
            droits.performClick();
            confirmer("Donner les droits");
            break;
        }
        attendre(() -> !textes(g.get()).contains("Un seul téléphone gère") && textes(g.get()).replace("Ce téléphone · Gère", "").contains("Gère la maison · Reçoit"));
        g.stop();
        attendre(() -> r.get().isFinishing());
        assertNotEquals("le deuxième téléphone a son propre jeton", jeton, m.jeton());
        service.startCommand(0, 4);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant()); // le deuxième téléphone gère aussi
        JSONObject maison = Serveur.demander(m.adresse(), m.jeton(), "GET", "/api/maison", null);
        Serveur.demander(moi, jeton, "POST", "/api/maison/gerant", new JSONObject().put("id", maison.getLong("moi")).put("oui", false));
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && !m.gerant());
        assertTrue(textes(Robolectric.buildActivity(AjouterActivity.class).setup().get()).contains("Un téléphone qui gère la maison doit l'accepter"));
        assertFalse(textes(Robolectric.buildActivity(ReglagesActivity.class, ReglagesActivity.page(RuntimeEnvironment.getApplication(), ReglagesActivity.Partie.APPAREILS)).setup().get()).contains("Gérer la maison"));

        // Boîtier débranché : on le dit. Rebranché ailleurs sur le réseau : il est reconnu.
        boitier.destroy();
        boitier.waitFor();
        attendre(() -> Fil.HORS.equals(EcouteService.etat));
        accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("Pas relié à la maison") && textes(accueil).contains("Tu ne recevras pas d'alerte."));
        assertTrue(shadowOf(n).getNotification(1).extras.getCharSequence("android.title").toString().contains("SoundFlag : pas relié à la maison"));
        lancer(programme);
        assertTrue("reconnu à sa nouvelle adresse", Maison.estA(hote(), m.adresse(), m.jeton()));
        Maison.hote(m.adresse(), hote());
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat));
        attendre(() -> hote().equals(c.getSharedPreferences("alerte", 0).getString("hote", null)));
        service.destroy();
    }

    /** Le boîtier télécharge lui-même. Sans internet, il le dit, et le téléphone peut le faire à sa place. */
    @Test(timeout = 120000)
    public void mettreAJourLeBoitier() throws Exception { mettreAJour(programme); }

    /** La 0.3 ne sait pas télécharger : le téléphone le fait pour elle. SOUNDFLAG_ANCIEN : son programme. */
    @Test(timeout = 120000)
    public void mettreAJourUnAncienBoitier() throws Exception {
        Assume.assumeTrue("programme 0.3 absent", System.getenv("SOUNDFLAG_ANCIEN") != null);
        mettreAJour(new File(System.getenv("SOUNDFLAG_ANCIEN")));
    }

    /** Première mise en route : l'appli demande quand installer les mises à jour. */
    private void choisirLeCreneau() throws Exception {
        Activity a = relierSansFinir();
        attendre(() -> dialogue() != null && textes(dialogue().getWindow().getDecorView()).contains("environ 5 minutes"));
        assertFalse(a.isFinishing());
        android.app.Dialog question = dialogue();
        View v = question.getWindow().getDecorView();
        assertEquals("rien de choisi avant", false, maison().getJSONObject("creneau").getBoolean("choisi"));
        trouver(v, Button.class, "De 2 h à 4 h").performClick();
        android.app.AlertDialog heures = (android.app.AlertDialog) dialogue();
        assertNotSame(question, heures);
        shadowOf(heures).clickOnItem(23);
        assertNotNull(textes(v), trouver(v, Button.class, "De 23 h à 1 h"));
        ((android.app.AlertDialog) question).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        attendre(a::isFinishing);
        JSONObject o = maison().getJSONObject("creneau");
        assertTrue(o.toString(), o.getBoolean("auto") && o.getBoolean("choisi") && o.getInt("debut") == 1380 && o.getInt("fin") == 60);
    }

    /** À la main : rien ne s'installe seul, et le téléphone qui gère est prévenu, une fois par version. */
    private void aLaMain(GererActivity g) throws Exception {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        assertNull("automatique : le téléphone ne demande rien à GitHub", MajBoitier.aInstaller(m));
        toucher(g, "Choisir quand");
        android.app.AlertDialog d = (android.app.AlertDialog) dialogue();
        trouver(d.getWindow().getDecorView(), android.widget.RadioButton.class, "À la main").performClick();
        assertTrue(textes(d.getWindow().getDecorView()).contains("corrections de sécurité attendent aussi ton geste"));
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        attendre(() -> textes(g).contains("Rien ne s'installe tout seul"));
        assertEquals("0.4", MajBoitier.aInstaller(m));
        service.get().suivreBoitier();
        attendre(() -> shadowOf(n).getNotification(11) != null);
        assertEquals("Boîtier : mise à jour 0.4", String.valueOf(shadowOf(n).getNotification(11).extras.get("android.title")));
        n.cancel(11);
        service.get().suivreBoitier();
        for (int i = 0; i < 20; i++) { Thread.sleep(25); shadowOf(Looper.getMainLooper()).idle(); }
        assertNull("une seule fois", shadowOf(n).getNotification(11));
        service.destroy();
    }

    /** Le boîtier bloque un téléphone qui a 32 connexions ouvertes : chaque demande ferme la sienne. */
    @Test(timeout = 60000)
    public void connexionsFermees() throws Exception {
        StringBuilder lu = new StringBuilder();
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress())) {
            Thread t = new Thread(() -> {
                try (java.net.Socket k = s.accept()) {
                    java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(k.getInputStream()));
                    for (String l = r.readLine(); l != null && !l.isEmpty(); l = r.readLine()) lu.append(l.toLowerCase(java.util.Locale.ROOT)).append('\n');
                } catch (java.io.IOException e) { /* fini */ }
            });
            t.start();
            Maison.hote("maison:essai", "http://127.0.0.1:" + s.getLocalPort());
            try {
                Maison.demander("maison:essai", "secret", "GET", "/api/maison", null, true);
                fail("personne n'a répondu");
            } catch (java.io.IOException e) { /* attendu */ }
            t.join();
        }
        assertTrue(lu.toString(), lu.toString().contains("\nconnection: close\n"));
    }

    /** Passe tout au boîtier, sauf une connexion sur sept. */
    private java.net.ServerSocket mauvaisWifi(java.util.concurrent.atomic.AtomicInteger coupures) throws Exception {
        java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        int vers = port;
        Thread t = new Thread(() -> {
            for (int n = 1; !s.isClosed(); n++) try {
                java.net.Socket k = s.accept();
                int i = n;
                Thread x = new Thread(() -> {
                    try (k; java.net.Socket b = new java.net.Socket("127.0.0.1", vers)) {
                        if (i % 14 == 7) { coupures.incrementAndGet(); return; }
                        Thread aller = new Thread(() -> { try { k.getInputStream().transferTo(b.getOutputStream()); } catch (java.io.IOException e) { /* fini */ } });
                        aller.setDaemon(true);
                        aller.start();
                        if (i % 14 == 0) { b.getInputStream().read(); coupures.incrementAndGet(); return; }
                        b.getInputStream().transferTo(k.getOutputStream());
                    } catch (java.io.IOException e) { /* fini */ }
                });
                x.setDaemon(true);
                x.start();
            } catch (java.io.IOException e) { return; }
        });
        t.setDaemon(true);
        t.start();
        return s;
    }

    /** Donne le fichier s'il existe, comme le ferait GitHub. */
    private static java.net.ServerSocket publier(File f) throws Exception {
        java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            while (!s.isClosed()) try (java.net.Socket k = s.accept()) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(k.getInputStream()));
                for (String l = r.readLine(); l != null && !l.isEmpty(); ) l = r.readLine();
                byte[] b = f.exists() ? java.nio.file.Files.readAllBytes(f.toPath()) : new byte[0];
                k.getOutputStream().write(("HTTP/1.1 " + (f.exists() ? "200 OK" : "404 Non") + "\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes());
                k.getOutputStream().write(b);
            } catch (java.io.IOException e) { /* il n'a voulu que le début */ }
        });
        t.setDaemon(true);
        t.start();
        return s;
    }

    private void mettreAJour(File version03) throws Exception {
        boitier.destroy();
        boitier.waitFor();
        File d = java.nio.file.Files.createTempDirectory("sf").toFile(), v = new File(d, "versions/0.3"), etat = new File(d, "etat.json"), cle = new File(d, "cle.pem"), maj = new File(d, "boitier.maj"), recu = new File(d, "maj/paquet");
        java.net.ServerSocket pour = publier(maj), pourBoitier = publier(new File(d, "boitier-voit.maj"));
        String vraie = MajBoitier.source;
        boolean ancien = version03 != programme;
        try {
            MajBoitier.source = "http://127.0.0.1:" + pour.getLocalPort() + "/";
            File p = new File(v, "serveur/soundflag.exe"), voit = new File(d, "boitier-voit.maj");
            p.getParentFile().mkdirs();
            java.nio.file.Files.copy(version03.toPath(), p.toPath());
            ecrire(new File(v, "version"), "0.3\n");
            ecrire(new File(d, "socle"), "1\n");
            String secrete = "MC4CAQAwBQYDK2VwBCIEIHNvdW5kZmxhZyBlc3NhaSwgcGFzIHVuIHNlY3JldCAh"; // clé d'essai, écrite pour ce fichier
            ecrire(cle, "-----BEGIN PRIVATE KEY-----\n" + secrete + "\n-----END PRIVATE KEY-----\n");
            plus = java.util.Map.of("MAJ", new File(d, "maj").getPath(), "MAJ_ETAT", etat.getPath(), "MAJ_SOURCE", "http://127.0.0.1:" + pourBoitier.getLocalPort() + "/", "MAJ_CLE", "MCowBQYDK2VwAyEAaijMhiB5QxmhOr4F4/UASHYFTyBuS27IAeHqHF9tJhc=");
            lancer(p);
            if (ancien) relier(); // il ne demande rien
            else choisirLeCreneau();
            ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
            attendre(() -> textes(g.get()).contains("Impossible de chercher"));
            assertEquals(!ancien, textes(g.get()).contains("tout seul, entre 23 h et 1 h."));
            assertEquals(!ancien, textes(g.get()).contains("Choisir quand"));
            g.stop();

            assertEquals(0, new ProcessBuilder(programme.getPath(), "emballer", "0.4", cle.getPath(), System.getenv("SOUNDFLAG_BOITIER"), programme.getPath(), maj.getPath()).inheritIO().start().waitFor());
            byte[] bon = java.nio.file.Files.readAllBytes(maj.toPath()), faux = bon.clone();
            faux[10] ^= 1; // dans la signature : le reste doit rester lisible
            java.nio.file.Files.write(maj.toPath(), faux);
            java.nio.file.Files.write(voit.toPath(), faux);
            g.start();
            attendre(() -> textes(g.get()).contains("Mise à jour 0.4 prête"));
            if (!ancien) aLaMain(g.get());
            android.app.Dialog avant = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            toucher(g.get(), "Mettre à jour le boîtier");
            android.app.Dialog question = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotSame(avant, question);
            confirmer("Mettre à jour");
            attendre(() -> { // l'ancien le dit tout de suite, le nouveau après avoir téléchargé
                android.app.Dialog x = org.robolectric.shadows.ShadowDialog.getLatestDialog();
                return textes(g.get()).contains("pas authentique") || x != question && textes(x.getWindow().getDecorView()).contains("pas authentique");
            });
            assertFalse(recu.exists());

            java.nio.file.Files.write(maj.toPath(), bon);
            if (!ancien) { // le boîtier n'a plus internet : il le dit, puis le téléphone le fait pour lui
                assertTrue(voit.delete());
                toucher(g.get(), "Mettre à jour le boîtier");
                confirmer("Mettre à jour");
                attendre(() -> textes(g.get()).contains("Ce téléphone peut le faire à sa place"));
                assertFalse(recu.exists());
            }
            attendre(() -> boutons(g.get().getWindow().getDecorView(), "Mettre à jour le boîtier").size() == 1);
            // Mauvais Wi-Fi : une connexion sur sept tombe, tantôt avant le boîtier, tantôt en perdant sa réponse.
            java.util.concurrent.atomic.AtomicInteger coupures = new java.util.concurrent.atomic.AtomicInteger();
            MajBoitier.attente = 10;
            try (java.net.ServerSocket mauvais = mauvaisWifi(coupures)) {
                Maison.hote(m.adresse(), "http://127.0.0.1:" + mauvais.getLocalPort());
                toucher(g.get(), "Mettre à jour le boîtier");
                confirmer("Mettre à jour");
                attendre(() -> {
                    String t = textes(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView());
                    return recu.exists() || t.contains("Rien n'a changé") || t.contains("interrompu");
                });
            } finally {
                Maison.hote(m.adresse(), hote());
            }
            assertTrue("il y a eu des coupures : " + coupures, coupures.get() > 5);
            assertTrue(textes(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView()), recu.exists());
            assertArrayEquals(bon, java.nio.file.Files.readAllBytes(recu.toPath()));
            ecrire(etat, "{\"etape\":\"essai\",\"version\":\"0.4\"}");
            attendre(() -> textes(g.get()).contains("Le boîtier vérifie"));
            ecrire(etat, "{\"etape\":\"rate\",\"version\":\"0.4\"}");
            attendre(() -> textes(g.get()).contains("remis tout seul la version d'avant"));
            g.stop();
        } finally {
            MajBoitier.source = vraie;
            pour.close();
            pourBoitier.close();
            boitier.destroy();
            boitier.waitFor();
            try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.walk(d.toPath())) { s.sorted(java.util.Comparator.reverseOrder()).forEach(x -> x.toFile().delete()); }
        }
    }

    /** Boîtier neuf : Wi-Fi du boîtier, mauvais mot de passe, puis le bon. Seule la connexion d'Android au Wi-Fi est sautée. */
    @Test(timeout = 90000)
    public void miseEnRoute() throws Exception {
        boitier.destroy();
        boitier.waitFor();
        wifi = true;
        lancer(programme);
        Maison.portail = hote();
        MiseEnRouteActivity a = Robolectric.buildActivity(MiseEnRouteActivity.class).setup().get();
        toucher(a, "Trouver le boîtier");
        assertTrue(textes(a), textes(a).contains("Recherche du boîtier"));
        attendre(() -> new File(base.getPath() + ".nm").exists() && lire().contains("\"actif\":\"soundflag-ici\""));
        a.connecte();
        attendre(() -> textes(a).contains("Maison:Léa"));
        assertFalse("pas pris en charge", textes(a).contains("Bureau"));
        assertTrue(m.maison() && m.jeton() != null);
        toucher(a, "Maison:Léa");
        EditText p = champ(a);
        toucher(a, "Relier le boîtier");
        assertNotNull(p.getError());
        p.setText("mauvais mot");
        toucher(a, "Relier le boîtier");
        attendre(() -> textes(a).contains("Le boîtier rejoint"));
        attendre(() -> lire().contains("connection delete soundflag-essai") && lire().contains("\"actif\":\"soundflag-ici\"") && lire().split("connection up soundflag-ici").length == 3);
        a.connecte(); // « Recommencer »
        attendre(() -> textes(a).contains("Mot de passe refusé."));
        toucher(a, "Maison:Léa");
        champ(a).setText("bon mot de passe");
        toucher(a, "Relier le boîtier");
        attendre(() -> lire().contains("\"actif\":\"soundflag-maison\""));
        Maison.portail = "http://10.42.0.1:8080";
        a.essayer(hote());
        attendre(() -> textes(a).contains("C'est prêt"));
        assertEquals(hote(), c.getSharedPreferences("alerte", 0).getString("hote", null));
        for (Object v : c.getSharedPreferences("alerte", 0).getAll().values()) assertFalse("mot de passe jamais gardé", v.toString().contains("bon mot"));
    }

    /** Un autre boîtier, tout neuf. L'ancien reste rangé dans « base » d'avant. */
    private File autreBoitier() throws Exception {
        File avant = base;
        boitier.destroy();
        boitier.waitFor();
        base = File.createTempFile("maison", ".db");
        lancer(programme);
        return avant;
    }

    private static android.app.Dialog dialogue() { return org.robolectric.shadows.ShadowDialog.getLatestDialog(); }

    private JSONObject maison() throws Exception { return Serveur.demander(m.adresse(), m.jeton(), "GET", "/api/maison", null); }

    /** La sauvegarde se garde et se refait toute seule, puis se remet sur un boîtier neuf. L'ancien, rebranché, ne trompe plus. */
    @Test(timeout = 90000)
    public void sauvegarde() throws Exception {
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class).create().startCommand(0, 1);
        attendre(() -> Sauvegarde.actuelle(m) != null);
        String adresse = m.adresse(), jeton = m.jeton(), etat = Sauvegarde.actuelle(m).etat;
        Serveur.demander(adresse, jeton, "POST", "/api/maison/renommer", new JSONObject().put("id", maison().getLong("moi")).put("nom", "Cuisine"));
        attendre(() -> !Sauvegarde.actuelle(m).etat.equals(etat));
        ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
        attendre(() -> textes(g.get()).contains("Faite le "));
        long date = Sauvegarde.actuelle(m).date;
        toucher(g.get(), "Sauvegarder");
        attendre(() -> Sauvegarde.actuelle(m).date > date);
        toucher(g.get(), "Remettre une sauvegarde");
        assertTrue(textes(dialogue().getWindow().getDecorView()).contains("Débranche l'ancien"));
        dialogue().dismiss();
        g.stop();
        for (Object v : c.getSharedPreferences("alerte", 0).getAll().values()) assertFalse("fermée", v.toString().contains("Cuisine") && v.toString().contains(adresse));

        File ancien = autreBoitier();
        android.app.Dialog avant = dialogue();
        Activity a = relierSansFinir();
        attendre(() -> dialogue() != avant);
        assertNotEquals(adresse, m.adresse());
        assertEquals(1, Sauvegarde.autres(m).size());
        confirmer("Remettre");
        attendre(a::isFinishing);
        assertEquals(adresse, m.adresse());
        assertEquals(jeton, m.jeton());
        service.startCommand(0, 2);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        assertTrue(maison().toString().contains("Cuisine"));
        assertEquals(1, Maison.generation(adresse, jeton));
        attendre(() -> c.getSharedPreferences("alerte", 0).getLong("generation", 0) == 1);
        attendre(() -> Sauvegarde.actuelle(m) != null && Sauvegarde.actuelle(m).generation == 1 && Sauvegarde.autres(m).isEmpty());
        // Remis, il fait encore entendre les alertes, même à un téléphone qui en avait déjà reçu de l'ancien.
        service.withIntent(new Intent().setAction(EcouteService.ESSAI).putExtra("cle", "sonnette")).startCommand(0, 3);
        attendre(() -> EcouteService.actives.size() == 1);
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 4);

        boitier.destroy();
        boitier.waitFor();
        base = ancien;
        lancer(programme);
        assertFalse("l'ancien boîtier n'est plus le bon", Maison.estA(hote(), adresse, jeton));
        // Retiré par un autre : il ne garde pas la sauvegarde.
        java.lang.reflect.Method recevoir = EcouteService.class.getDeclaredMethod("recevoir", JSONObject.class);
        recevoir.setAccessible(true);
        recevoir.invoke(service.get(), new JSONObject("{\"type\":\"sauvegarde\",\"etat\":\"\"}"));
        assertNull(Sauvegarde.actuelle(m));
        service.destroy();
    }

    /** Une activité de mise en route, arrivée au choix du Wi-Fi du boîtier. */
    private MiseEnRouteActivity jusquAuWifi(Intent i) throws Exception {
        Maison.portail = hote();
        MiseEnRouteActivity a = Robolectric.buildActivity(MiseEnRouteActivity.class, i).setup().get();
        toucher(a, "Trouver le boîtier");
        attendre(() -> textes(a).contains("Recherche du boîtier"));
        a.connecte();
        attendre(() -> textes(a).contains("Maison:Léa"));
        return a;
    }

    /** Un boîtier de plus, puis un autre déjà sur le Wi-Fi ; l'un perd son Wi-Fi ; et le principal tombe en panne. */
    @Test(timeout = 180000)
    public void plusieursBoitiers() throws Exception {
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        String adresse = m.adresse(), jeton = m.jeton();
        java.util.List<Process> tous = new java.util.ArrayList<>(java.util.List.of(boitier));
        Serveur.demander(hote(), null, "POST", "/api/boitier", new JSONObject().put("nom", "Salon")); // son programme d'écoute
        try {
            ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
            attendre(() -> textes(g.get()).contains("Ajouter un autre boîtier"));
            assertFalse(textes(g.get()).contains("Boîtier principal"));
            toucher(g.get(), "Ajouter un autre boîtier");
            trouver(dialogue().getWindow().getDecorView(), EditText.class, "Chambre").setText("Atelier");
            confirmer("Continuer");
            Intent i = shadowOf(g.get()).getNextStartedActivity();
            assertEquals("Atelier", i.getStringExtra(MiseEnRouteActivity.NOM));

            wifi = true;
            base = File.createTempFile("maison", ".db");
            lancer(programme);
            tous.add(boitier);
            String atelier = hote();
            MiseEnRouteActivity a = jusquAuWifi(i);
            toucher(a, "Maison:Léa");
            champ(a).setText("bon mot de passe");
            toucher(a, "Relier le boîtier");
            attendre(() -> lire().contains("\"actif\":\"soundflag-maison\""));
            Maison.portail = "http://10.42.0.1:8080";
            a.essayer(atelier);
            attendre(() -> textes(a).contains("« Atelier » fait partie de la maison"));
            assertEquals("ce téléphone garde son boîtier", adresse + jeton, m.adresse() + m.jeton());

            // Le même, qui a perdu son Wi-Fi : reconnu grâce à la sauvegarde.
            attendre(() -> { try { return Sauvegarde.actuelle(m) != null && Maison.ouvrirSauvegarde(jeton, Sauvegarde.actuelle(m).contenu).toString().contains("Atelier"); } catch (java.io.IOException e) { return false; } });
            jusquAuWifi(new Intent()).finish();
            assertEquals(adresse + jeton, m.adresse() + m.jeton());

            base = File.createTempFile("maison", ".db");
            lancer(programme);
            tous.add(boitier);
            Maison.portail = "http://10.42.0.1:8080";
            MiseEnRouteActivity b = Robolectric.buildActivity(MiseEnRouteActivity.class, new Intent().putExtra(MiseEnRouteActivity.NOM, "Bureau")).setup().get();
            toucher(b, "Il est déjà sur mon Wi-Fi");
            attendre(() -> textes(b).contains("Recherche du boîtier"));
            b.dejaLa(hote());
            attendre(() -> textes(b).contains("« Bureau » fait partie de la maison"));
            g.pause().stop().start().resume();
            attendre(() -> textes(g.get()).contains("Atelier") && textes(g.get()).contains("Bureau") && textes(g.get()).contains("Boîtier principal"));
            g.pause().stop();

            attendre(() -> { try { return Maison.ouvrirSauvegarde(jeton, Sauvegarde.actuelle(m).contenu).toString().contains("Bureau"); } catch (java.io.IOException e) { return false; } });
            Activity x = Robolectric.buildActivity(MaisonActivity.class).setup().get();
            EditText h = trouver(x.getWindow().getDecorView(), EditText.class, "192.168.1.20:8080");
            h.setText(atelier.substring(7));
            toucher(x, "Essayer cette adresse");
            attendre(() -> textes(x).contains("prévient le boîtier principal"));
            assertFalse("le principal répond", textes(x).contains("En faire le boîtier principal"));
            tous.get(0).destroy();
            tous.get(0).waitFor();
            toucher(x, "Essayer cette adresse");
            attendre(() -> textes(x).contains("En faire le boîtier principal"));
            toucher(x, "En faire le boîtier principal");
            confirmer("Continuer");
            attendre(x::isFinishing);
            service.startCommand(0, 2);
            attendre(() -> EcouteService.BIEN.equals(EcouteService.etat));
            assertEquals(adresse + jeton, m.adresse() + m.jeton());
            assertEquals(1, Maison.generation(adresse, jeton));
            String l = maison().getJSONArray("appareils").toString();
            assertTrue(l, l.contains("Atelier") && l.contains("Bureau") && !l.contains("Salon"));
        } finally {
            Maison.portail = "http://10.42.0.1:8080";
            service.destroy();
            for (Process p : tous) { p.destroy(); p.waitFor(); }
        }
    }

    /** Un boîtier qui n'est pas neuf refuse, et ce téléphone garde le sien. */
    @Test(timeout = 60000)
    public void sauvegardeRefusee() throws Exception {
        relier();
        Sauvegarde.prendre(m, m.adresse(), m.jeton());
        Sauvegarde s = Sauvegarde.actuelle(m);
        autreBoitier();
        relierSansFinir();
        String neuve = m.adresse();
        attendre(() -> dialogue() != null);
        JSONObject i = Serveur.demander(m.adresse(), m.jeton(), "POST", "/api/invitation", new JSONObject());
        Serveur.demander(m.adresse(), Uri.parse(i.getString("lien")).getQueryParameter("invitation"), "POST", "/api/demandes", new JSONObject().put("nom", "B"));
        Serveur.demander(m.adresse(), m.jeton(), "POST", "/api/maison/accepter", new JSONObject().put("id", maison().getJSONArray("demandes").getJSONObject(0).getLong("id")));
        try { s.remettre(m); fail(); } catch (Serveur.Refus e) { assertEquals(409, e.code); }
        assertEquals(neuve, m.adresse());
        android.app.Dialog avant = dialogue();
        confirmer("Remettre");
        attendre(() -> dialogue() != avant && textes(dialogue().getWindow().getDecorView()).contains("d'autres appareils"));
        assertEquals("elle reste pour plus tard", 1, Sauvegarde.autres(m).size());
    }

    /** Ancien boîtier : rien ne casse, l'appli le dit. SOUNDFLAG_04 : son programme. */
    @Test(timeout = 60000)
    public void boitierSansSauvegarde() throws Exception {
        Assume.assumeTrue("programme 0.4 absent", System.getenv("SOUNDFLAG_04") != null);
        boitier.destroy();
        boitier.waitFor();
        File d = java.nio.file.Files.createTempDirectory("sf").toFile(), p = new File(d, "versions/0.4/serveur/soundflag.exe");
        p.getParentFile().mkdirs();
        java.nio.file.Files.copy(new File(System.getenv("SOUNDFLAG_04")).toPath(), p.toPath());
        ecrire(new File(d, "versions/0.4/version"), "0.4\n");
        ecrire(new File(d, "socle"), "1\n");
        plus = java.util.Map.of("MAJ", new File(d, "maj").getPath(), "MAJ_ETAT", new File(d, "etat.json").getPath());
        lancer(p);
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
        attendre(() -> textes(g.get()).contains("ne sait pas encore faire de sauvegarde"));
        assertTrue(textes(g.get()).contains("tout seul, la nuit"));
        assertNull(Sauvegarde.actuelle(m));
        g.stop();
        service.destroy();
        boitier.destroy();
        boitier.waitFor();
        try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.walk(d.toPath())) { s.sorted(java.util.Comparator.reverseOrder()).forEach(x -> x.toFile().delete()); }
    }

    /** Boîtier neuf encore sans Wi-Fi : la sauvegarde d'abord, puis le Wi-Fi, redemandé. */
    @Test(timeout = 90000)
    public void sauvegardeALaMiseEnRoute() throws Exception {
        relier();
        String adresse = m.adresse();
        Sauvegarde.prendre(m, adresse, m.jeton());
        wifi = true;
        autreBoitier();
        Maison.portail = hote();
        try {
            MiseEnRouteActivity a = Robolectric.buildActivity(MiseEnRouteActivity.class).setup().get();
            attendre(() -> new File(base.getPath() + ".nm").exists() && lire().contains("\"actif\":\"soundflag-ici\""));
            a.connecte();
            attendre(() -> dialogue() != null);
            confirmer("Remettre");
            attendre(() -> textes(a).contains("Maison:Léa"));
            assertEquals(adresse, m.adresse());
            toucher(a, "Maison:Léa");
            champ(a).setText("bon mot de passe");
            toucher(a, "Relier le boîtier");
            attendre(() -> lire().contains("\"actif\":\"soundflag-maison\""));
        } finally {
            Maison.portail = "http://10.42.0.1:8080";
        }
    }

    private static final String CODE = "code-du-relais-pour-essais";

    /** Le QR code que le relais dessine dans le terminal, lu comme le ferait l'appareil photo. */
    @Test(timeout = 60000)
    public void qrDuRelais() throws Exception {
        File programme = new File(base.getPath() + ".relais.exe");
        programme.deleteOnExit();
        construire(programme, "relais");
        for (int n : new int[] {1, 10, 20, 35, 50, 63}) for (int k : new int[] {20, 48, 90}) { // de petits et de grands QR codes, jusqu'à la limite
            String hote = "r".repeat(n) + ".exemple.org", code = CODE.repeat(9).substring(0, k);
            ProcessBuilder b = new ProcessBuilder(programme.getPath(), "qr");
            b.environment().putAll(java.util.Map.of("ADRESSE", hote, "ACCES", code));
            Process x = b.start();
            java.util.List<String> l = new java.util.ArrayList<>();
            for (String s : new String(x.getInputStream().readAllBytes(), "UTF-8").split("\n")) if (s.startsWith("\u001b[38")) l.add(s.replaceAll("\u001b\\[[0-9;]*m", ""));
            int z = 4, cote = l.get(0).length() * z, haut = l.size() * 2 * z;
            byte[] gris = new byte[cote * haut];
            for (int y = 0; y < haut; y++) for (int i = 0; i < cote; i++) {
                char s = l.get(y / z / 2).charAt(i / z);
                gris[y * cote + i] = (byte) (s == '█' || s == (y / z % 2 == 0 ? '▀' : '▄') ? 20 : 235);
            }
            assertEquals("https://" + hote + "/#" + code, ScannerActivity.decoder(gris, cote, cote, haut, new com.google.zxing.qrcode.QRCodeReader()));
        }
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.CAMERA);
        ScannerActivity a = Robolectric.buildActivity(ScannerActivity.class, new Intent().putExtra(ScannerActivity.RELAIS, true)).setup().get();
        a.recu("soundflag://rejoindre?serveur=https%3A%2F%2Fa.test&invitation=" + "a".repeat(32));
        assertTrue(textes(a).contains("pas le QR code d'un relais") && !a.isFinishing());
        a.recu("https://relais.exemple.org/#" + CODE);
        assertTrue(a.isFinishing());
        assertEquals("https://relais.exemple.org/#" + CODE, shadowOf(a).getResultIntent().getStringExtra(ScannerActivity.RELAIS));
    }

    private void lancerRelais(int p) throws Exception {
        File programme = new File(base.getPath() + ".relais.exe"); // le relais est en Go : GO, ou « go »
        programme.deleteOnExit();
        construire(programme, "relais");
        ProcessBuilder b = new ProcessBuilder(programme.getPath()).redirectErrorStream(true).redirectOutput(new File(base.getPath() + ".relais"));
        b.environment().putAll(java.util.Map.of("HOTE", "127.0.0.1", "PORT", "" + p, "ACCES", CODE));
        relais = b.start();
        attendre(() -> { try (java.net.Socket s = new java.net.Socket("127.0.0.1", p)) { return true; } catch (java.io.IOException e) { return false; } });
    }

    private void reseauChange() throws Exception {
        reveiller();
        debloquer();
    }

    /** Sans rien demander au boîtier : il peut être débranché. */
    private void reveiller() {
        new Thread(() -> { for (android.net.ConnectivityManager.NetworkCallback r : shadowOf(c.getSystemService(android.net.ConnectivityManager.class)).getNetworkCallbacks()) r.onAvailable(null); }).start();
    }

    /** Ici, contrairement à Android, Java attend le prochain message avant de couper une connexion : on en provoque un. */
    private void debloquer() throws Exception {
        Thread.sleep(500);
        long moi = Serveur.demander(m.adresse(), m.jeton(), "GET", "/api/maison", null).getLong("moi");
        Serveur.demander(m.adresse(), m.jeton(), "POST", "/api/maison/renommer", new JSONObject().put("id", moi).put("nom", "Léa"));
    }

    private static void confirmer(String bouton) {
        android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        for (int i : new int[] {-1, -2, -3}) if (d.getButton(i) != null && bouton.contentEquals(d.getButton(i).getText())) { d.getButton(i).performClick(); shadowOf(Looper.getMainLooper()).idle(); return; }
        fail(bouton);
    }

    /** Un téléphone qui gère sans être prévenu : même une alarme n'y sonne pas, et les autres le savent. */
    @Test(timeout = 60000)
    public void gererSansRecevoir() throws Exception {
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        service.withIntent(new Intent().setAction(EcouteService.ESSAI).putExtra("cle", "sonnette")).startCommand(0, 2);
        attendre(() -> EcouteService.actives.size() == 1);
        while (shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService() != null) { /* déjà traités */ }
        ActivityController<ReglagesActivity> r = Robolectric.buildActivity(ReglagesActivity.class).setup();
        assertTrue(textes(r.get()).contains("Ce téléphone reçoit les alertes"));
        toucher(r.get(), "Ne plus recevoir d'alerte");
        assertTrue("pas sans confirmer", m.recoit());
        confirmer("Couper");
        assertFalse(m.recoit());
        assertTrue(textes(r.get()).contains("Ce téléphone ne reçoit aucune alerte"));
        service.withIntent(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService()).startCommand(0, 3);
        assertTrue("l'alerte en cours s'arrête ici", EcouteService.actives.isEmpty());
        attendre(() -> { try { return maison().getJSONArray("appareils").toString().contains("\"muet\":1"); } catch (Exception e) { return false; } });
        int n = m.historique().size();
        for (String cle : new String[] {"alarme", "sonnette"}) Serveur.demander(m.adresse(), m.jeton(), "POST", "/api/essai", new JSONObject().put("cle", cle));
        attendre(() -> m.historique().size() == n + 2);
        assertTrue("dans l'historique seulement", EcouteService.actives.isEmpty());
        assertNull(shadowOf(c.getSystemService(NotificationManager.class)).getNotification(2));
        assertTrue(String.valueOf(shadowOf(c.getSystemService(NotificationManager.class)).getNotification(1).extras.getCharSequence("android.text")).contains("Ce téléphone ne reçoit aucune alerte"));
        assertTrue("il gère toujours", m.gerant());
        ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
        attendre(() -> textes(g.get()).contains("Ne reçoit pas les alertes") && textes(g.get()).contains("Aucun téléphone ne reçoit les alertes"));
        Activity accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("Alertes coupées sur ce téléphone") && !textes(accueil).contains("te sera signalé"));
        toucher(accueil, "Recevoir à nouveau");
        assertTrue(m.recoit());
        service.withIntent(new Intent().setAction(EcouteService.RECEVOIR)).startCommand(0, 4);
        attendre(() -> !textes(g.get()).contains("Ne reçoit pas les alertes"));
        Serveur.demander(m.adresse(), m.jeton(), "POST", "/api/essai", new JSONObject().put("cle", "alarme"));
        attendre(() -> EcouteService.actives.size() == 1);
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 5);
        m.option("recevoir", false);
        m.oublier();
        assertTrue("seul, il prévient toujours", m.recoit());
        g.stop();
        service.destroy();
    }

    /** Le micro du boîtier : demandé à l'installation, puis réglable dans « Gérer la maison ». */
    @Test(timeout = 60000)
    public void microDuBoitier() throws Exception {
        String ecoute = Serveur.demander(hote(), null, "POST", "/api/boitier", new JSONObject().put("nom", "Salon")).getString("jeton");
        java.util.function.Consumer<Boolean> vivre = ouvert -> {
            try {
                Serveur.demander(hote(), ecoute, "POST", "/api/vivant", new JSONObject().put("micro", ouvert).put("passif", !ouvert).put("muni", true));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        vivre.accept(true);
        Activity a = relierSansFinir();
        attendre(() -> dialogue() != null && dialogue().isShowing() && textes(dialogue().getWindow().getDecorView()).contains("Il peut écouter la maison"));
        assertFalse(a.isFinishing());
        confirmer("Couper le micro");
        attendre(() -> { try { return maison().getJSONArray("appareils").toString().contains("\"oreille\":2"); } catch (Exception e) { return false; } });
        attendre(a::isFinishing);
        ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
        attendre(() -> textes(g.get()).contains("Coupure du micro…"));
        vivre.accept(false);
        attendre(() -> textes(g.get()).contains("Micro coupé"));
        toucher(g.get(), "Modifier");
        trouver(dialogue().getWindow().getDecorView(), Button.class, "Rallumer le micro").performClick();
        attendre(() -> textes(g.get()).contains("Le micro redémarre…"));
        vivre.accept(true);
        attendre(() -> !textes(g.get()).contains("Le micro redémarre…"));
        g.stop();
    }

    private final java.util.concurrent.atomic.AtomicInteger vus = new java.util.concurrent.atomic.AtomicInteger();

    /** Ce qu'Android pense de son accès à internet. */
    private void connecte(boolean internet) {
        android.net.ConnectivityManager r = c.getSystemService(android.net.ConnectivityManager.class);
        android.net.NetworkCapabilities k = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance();
        if (internet) shadowOf(k).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        shadowOf(r).setNetworkCapabilities(r.getActiveNetwork(), k);
    }

    /** Relais ajouté après coup, départ de la maison, panne du relais, retour à la maison. */
    @Test(timeout = 120000)
    public void relais() throws Exception {
        relier();
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat) && m.gerant());
        String a = m.adresse();
        assertNull("aucun relais par défaut", Maison.relais(a));
        int p;
        try (java.net.ServerSocket s = new java.net.ServerSocket(0)) { p = s.getLocalPort(); }
        lancerRelais(p);
        ActivityController<GererActivity> g = Robolectric.buildActivity(GererActivity.class).setup();
        attendre(() -> textes(g.get()).contains("Pas de relais"));
        for (String code : new String[] {"mauvais-code-de-vingt-lettres", CODE}) {
            toucher(g.get(), "Ajouter un relais");
            premier(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView()).setText("http://127.0.0.1:" + p + "/#" + code);
            confirmer("Enregistrer");
            attendre(() -> textes(g.get()).contains(code.equals(CODE) ? "Relais branché" : "Code du relais refusé."));
        }
        g.stop();
        attendre(() -> Maison.relais(a) != null);
        assertFalse("à la maison, toujours en direct", Maison.parRelais(a));
        for (Object v : c.getSharedPreferences("alerte", 0).getAll().values()) assertFalse("le code du relais ne reste pas ici", v.toString().contains(CODE));

        // Parti de la maison : le boîtier ne répond plus en direct.
        Maison.hote(a, "http://127.0.0.1:1");
        reseauChange();
        attendre(() -> Maison.parRelais(a) && EcouteService.BIEN.equals(EcouteService.etat));
        attendre(() -> m.ou().equals("?"));
        Activity accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("Je suis dehors") && !textes(accueil).contains("Pas relié"));
        service.withIntent(new Intent().setAction(EcouteService.ESSAI).putExtra("cle", "sonnette")).startCommand(0, 2);
        attendre(() -> EcouteService.actives.size() == 1);
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 3);
        service.withIntent(new Intent().setAction(EcouteService.LIEU)).startCommand(0, 4);
        attendre(m::dehors);

        // Relais en panne : on le dit. Il revient : tout repart.
        relais.destroy();
        relais.waitFor();
        connecte(true);
        attendre(() -> Fil.RELAIS.equals(EcouteService.etat));
        accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("Tu ne recevras pas d'alerte.") && textes(accueil).contains("Le relais ne répond pas"));
        connecte(false);
        attendre(() -> Fil.INTERNET.equals(EcouteService.etat));
        connecte(true);

        // Un tunnel encore debout devant un relais arrêté : c'est bien le relais, pas le boîtier.
        try (java.net.ServerSocket tunnel = new java.net.ServerSocket(p)) {
            Thread t = new Thread(() -> {
                while (!tunnel.isClosed()) try (java.net.Socket x = tunnel.accept()) {
                    x.getInputStream().read(new byte[8192]);
                    x.getOutputStream().write("HTTP/1.1 503 Non\r\nContent-Type: text/html\r\nContent-Length: 2\r\nConnection: close\r\n\r\nno".getBytes());
                    vus.incrementAndGet();
                } catch (java.io.IOException e) { /* fini */ }
            });
            t.start();
            reveiller();
            attendre(() -> vus.get() > 0 && Fil.RELAIS.equals(EcouteService.etat));
        }
        lancerRelais(p);
        for (int i = 0; i < 40 && !EcouteService.BIEN.equals(EcouteService.etat); i++) { // le boîtier espace ses essais
            reveiller();
            for (int k = 0; k < 20; k++) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle(); }
        }
        assertEquals(EcouteService.BIEN, EcouteService.etat);

        // Le relais marche, le boîtier est débranché : on le dit aussi, puis par une notification si ça dure.
        boitier.destroy();
        boitier.waitFor();
        attendre(() -> Fil.BOITIER.equals(EcouteService.etat));
        accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil), textes(accueil).contains("Le boîtier ne répond pas") && textes(accueil).contains("Vérifie qu'il est branché"));
        shadowOf(Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.MINUTES);
        assertTrue(shadowOf(c.getSystemService(NotificationManager.class)).getAllNotifications().stream().anyMatch(x -> String.valueOf(x.extras.get("android.title")).equals("⚠️ SoundFlag : le boîtier ne répond pas") && String.valueOf(x.extras.get("android.text")).contains("Les alertes n'arrivent plus ici")));
        lancer(programme);
        Thread.sleep(1500); // le temps qu'il rejoigne le relais
        reveiller();
        attendre(() -> EcouteService.BIEN.equals(EcouteService.etat));

        // De retour, sans que le réseau change : en direct, tout seul. « Je suis dehors » s'éteint.
        Maison.hote(a, hote());
        shadowOf(Looper.getMainLooper()).idleFor(61, java.util.concurrent.TimeUnit.SECONDS);
        debloquer();
        attendre(() -> !Maison.parRelais(a) && EcouteService.BIEN.equals(EcouteService.etat));
        attendre(() -> m.ou().equals("maison") && !m.dehors());

        // À la maison, un relais en panne ne change rien : même après une coupure du Wi-Fi, l'alerte passe.
        relais.destroy();
        relais.waitFor();
        reseauChange();
        Thread.sleep(1000);
        attendre(() -> !Maison.parRelais(a) && EcouteService.BIEN.equals(EcouteService.etat));
        service.withIntent(new Intent().setAction(EcouteService.ESSAI).putExtra("cle", "sonnette")).startCommand(0, 5);
        attendre(() -> EcouteService.actives.size() == 1);
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 6);
        attendre(() -> EcouteService.actives.isEmpty());
        lancerRelais(p);
        for (int i = 0; i < 60 && !Serveur.demander(a, m.jeton(), "GET", "/api/maison", null).getJSONObject("relais").getBoolean("relie"); i++) Thread.sleep(500); // le boîtier espace ses essais

        // Un autre appareil a pris l'adresse du boîtier : il ne trompe pas, on passe par le relais.
        java.net.ServerSocket faux = new java.net.ServerSocket(0);
        new Thread(() -> {
            while (true) try (java.net.Socket x = faux.accept()) {
                x.getInputStream().read(new byte[8192]);
                x.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 12\r\nConnection: close\r\n\r\n{\"m\":\"faux\"}".getBytes());
            } catch (java.io.IOException e) {
                if (faux.isClosed()) return;
            }
        }).start();
        Maison.hote(a, "http://127.0.0.1:" + faux.getLocalPort());
        assertNotNull("même avant que le fil s'en rende compte", Serveur.demander(a, m.jeton(), "GET", "/api/maison", null));
        reseauChange();
        attendre(() -> Maison.parRelais(a) && EcouteService.BIEN.equals(EcouteService.etat));
        faux.close();

        // Relais enlevé : ce téléphone l'apprend aussi.
        Maison.hote(a, hote());
        reseauChange();
        attendre(() -> !Maison.parRelais(a) && EcouteService.BIEN.equals(EcouteService.etat));
        Serveur.demander(a, m.jeton(), "POST", "/api/maison/relais", new JSONObject().put("lien", ""));
        attendre(() -> Maison.relais(a) == null);
        service.destroy();
        for (String s : new String[] {"ftp://x/b/" + "0".repeat(32), "http://8.8.8.8/b/" + "0".repeat(32), "https://x.org/b/zz", "https://x.org"}) assertNull(s, Maison.verifierRelais(s));
        assertNotNull(Maison.verifierRelais("https://x.org/b/" + "0".repeat(32)));
    }

    private String lire() {
        try {
            return new String(java.nio.file.Files.readAllBytes(new File(base.getPath() + ".nm").toPath()), "UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private static EditText champ(Activity a) { return premier(a.getWindow().getDecorView()); }

    private static EditText premier(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText x = premier(((ViewGroup) v).getChildAt(i)); if (x != null) return x; }
        return null;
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
            fail("il ne doit rien répondre");
        } catch (java.io.IOException e) {
            // voulu
        }
        // Le boîtier a son téléphone : il ne dit plus rien aux autres, et l'écran l'explique.
        try {
            Maison.saluer(hote());
            fail();
        } catch (Maison.Muet e) {
            // voulu
        }
        try {
            Maison.reclamer(new Maison.Trouve(m.adresse(), hote(), "neuf"), "x");
            fail();
        } catch (Serveur.Refus e) {
            fail("il ne doit rien répondre");
        } catch (java.io.IOException e) {
            // voulu
        }
        assertFalse(Maison.estA(hote(), m.adresse(), "faux"));
        Activity a = Robolectric.buildActivity(MaisonActivity.class).setup().get();
        trouver(a.getWindow().getDecorView(), EditText.class, "192.168.1.20:8080").setText("127.0.0.1:" + port);
        toucher(a, "Essayer cette adresse");
        attendre(() -> textes(a).contains("il a déjà un téléphone"));
    }
}
