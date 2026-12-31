package io.github.soundflag.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.Vibrator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

/** L'appli tourne dans un Android simulé : écrans, service, alerte et « J'ai vu ». */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {29, 34})
public class EcransTest {
    private final Context c = RuntimeEnvironment.getApplication();

    private static String textes(View v) {
        if (v instanceof TextView) return ((TextView) v).getText() + "\n";
        StringBuilder s = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) s.append(textes(((ViewGroup) v).getChildAt(i)));
        return s.toString();
    }

    private static String textes(Activity a) {
        return textes(a.findViewById(android.R.id.content));
    }

    private static Button bouton(View v, String nom) {
        if (v instanceof Button && nom.contentEquals(((Button) v).getText())) return (Button) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            Button b = bouton(((ViewGroup) v).getChildAt(i), nom);
            if (b != null) return b;
        }
        return null;
    }

    @Test
    public void premiereOuverture() {
        Activity a = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertEquals(RelierActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        assertTrue(a.isFinishing());
        Activity r = Robolectric.buildActivity(RelierActivity.class).setup().get();
        assertTrue(textes(r).contains("Relier ce téléphone"));
        assertFalse("aucune adresse de serveur par défaut", textes(r).contains("://"));
        bouton(r.findViewById(android.R.id.content), "Relier").performClick();
    }

    @Test
    public void reglages() {
        new Memoire(c).relier("http://127.0.0.1:9", "j");
        Activity a = Robolectric.buildActivity(ReglagesActivity.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(textes(a).contains("Verre cassé") && textes(a).contains("Début : 22 h 00") && textes(a).contains("http://127.0.0.1:9"));
        for (Son s : Son.values()) assertEquals(s.defaut, new Memoire(c).mode(s));
        bouton(a.findViewById(android.R.id.content), "Sentir").performClick();
        assertTrue(shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        assertTrue(textes(Robolectric.buildActivity(AccueilActivity.class).setup().get()).contains("Rien pour l'instant"));
    }

    @Test(timeout = 60000)
    public void alertePuisVu() throws Exception {
        Memoire m = new Memoire(c);
        java.util.concurrent.BlockingQueue<String> demandes = new java.util.concurrent.LinkedBlockingQueue<>();
        long heure = System.currentTimeMillis() / 1000;
        java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            java.util.List<java.net.Socket> ouverts = new java.util.ArrayList<>();
            while (!s.isClosed()) try {
                java.net.Socket k = s.accept();
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(k.getInputStream()));
                String d = r.readLine();
                while (!r.readLine().isEmpty()) { /* en-têtes */ }
                boolean fil = d.startsWith("GET");
                k.getOutputStream().write(("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n" + (!fil ? "{}" : "{\"type\":\"debut\",\"dernier\":4}\n"
                        + "{\"id\":5,\"type\":\"alerte\",\"heure\":" + heure + ",\"de\":\"Salon\",\"cle\":\"chien\",\"titre\":\"Chien\"}\n"
                        + "{\"id\":6,\"type\":\"alerte\",\"heure\":" + heure + ",\"de\":\"Salon\",\"cle\":\"sonnette\",\"titre\":\"Sonnette\"}\n"
                        + "{\"type\":\"boitiers\",\"liste\":[{\"nom\":\"Salon\",\"ok\":true}]}\n")).getBytes());
                k.getOutputStream().flush();
                if (fil) ouverts.add(k); else k.close();
                demandes.add(d);
            } catch (java.io.IOException e) { return; }
        });
        t.setDaemon(true);
        t.start();
        m.relier("http://127.0.0.1:" + s.getLocalPort(), "j");
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        for (int i = 0; i < 300 && EcouteService.boitiers.isEmpty(); i++) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle(); }
        assertEquals("À l'écoute / 🟢 Salon entend", EcouteService.etat + " / " + EcouteService.boitiers);
        assertEquals("seule la sonnette insiste", 1, EcouteService.actives.size());
        assertEquals(6, m.depuis());
        assertTrue(shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        assertEquals("écoute, sonnette, chien", 3, c.getSystemService(NotificationManager.class).getActiveNotifications().length);
        AlerteActivity a = Robolectric.buildActivity(AlerteActivity.class).setup().get();
        assertTrue(textes(a).contains("Sonnette") && textes(a).contains("Salon à"));
        bouton(a.findViewById(android.R.id.content), "J'ai vu").performClick();
        assertEquals(EcouteService.VU, shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService().getAction());
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 2);
        assertTrue(EcouteService.actives.isEmpty() && m.actives().isEmpty() && a.isFinishing());
        assertFalse(shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        assertTrue(demandes.take().startsWith("GET /api/fil "));
        assertTrue(demandes.take().startsWith("POST /api/vu "));
        assertEquals(2, m.historique().size());
        service.destroy();
        s.close();
    }
}
