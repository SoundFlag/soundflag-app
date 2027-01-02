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
import org.robolectric.shadows.ShadowMediaPlayer;

/** L'appli tourne dans un Android simulé : écrans, service, alerte et « J'ai vu ». */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {29, 34})
public class EcransTest {
    @Test
    public void changerDeBoitierSansPerdreSesReglages() throws Exception {
        Memoire m = new Memoire(RuntimeEnvironment.getApplication());
        m.relier("maison://0123456789abcdef", "a");
        m.texte("nom-ici", "Léa");
        m.mode(Son.CHIEN, Son.Mode.RIEN);
        m.option("sonne-sonnette", false);
        m.boitiers(new org.json.JSONArray("[{\"id\":3,\"nom\":\"Garage\"},{\"id\":4,\"nom\":\"Salon\"}]"));
        m.option("suit-3", false);
        m.ajouter(Message.lire("{\"id\":7,\"heure\":100,\"type\":\"alerte\",\"cle\":\"chien\",\"titre\":\"Chien\"}"));
        m.relier("maison://fedcba9876543210", "b");
        assertEquals(Son.Mode.RIEN, m.mode(Son.CHIEN));
        assertFalse(m.sonne(Son.SONNETTE));
        assertEquals("Léa", m.nom());
        assertEquals("les derniers sons restent", 1, m.historique().size());
        assertTrue("le même numéro, avec le nouveau boîtier, est un autre son", m.ajouter(Message.lire("{\"id\":7,\"heure\":200,\"type\":\"alerte\",\"cle\":\"chien\",\"titre\":\"Chien\"}")));
        assertTrue("le numéro 3 est peut-être un autre appareil", m.suit(3));
        m.boitiers(new org.json.JSONArray("[{\"id\":3,\"nom\":\"Salon\"},{\"id\":9,\"nom\":\"Garage\"}]"));
        assertTrue(m.suit(3));
        assertFalse("retrouvé par son nom", m.suit(9));
        m.option("suit-9", true);
        m.boitiers(m.boitiers());
        assertTrue("remis par la personne : ça reste", m.suit(9));
        m.relier("maison://0123456789abcdef", "c");
        assertEquals("numéros tous différents", 2, m.historique().stream().map(x -> x.id).distinct().count());
    }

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

    private Activity reglages(ReglagesActivity.Partie p) {
        return Robolectric.buildActivity(ReglagesActivity.class, ReglagesActivity.page(c, p)).setup().get();
    }

    /** Un bouton rond, retrouvé par ce que dit le lecteur d'écran. */
    private static android.widget.CheckBox rond(View v, String nom) {
        if (v instanceof android.widget.CheckBox && nom.contentEquals(String.valueOf(v.getContentDescription()))) return (android.widget.CheckBox) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            android.widget.CheckBox b = rond(((ViewGroup) v).getChildAt(i), nom);
            if (b != null) return b;
        }
        return null;
    }

    private static java.util.List<android.widget.Switch> interrupteurs(View v) {
        java.util.List<android.widget.Switch> l = new java.util.ArrayList<>();
        if (v instanceof android.widget.Switch) l.add((android.widget.Switch) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(interrupteurs(((ViewGroup) v).getChildAt(i)));
        return l;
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
        assertEquals(BienvenueActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        assertTrue(a.isFinishing());
        Activity r = Robolectric.buildActivity(RelierActivity.class).setup().get();
        assertTrue(textes(r).contains("Relier ce téléphone"));
        assertFalse("aucune adresse de serveur par défaut", textes(r).contains("://"));
        bouton(r.findViewById(android.R.id.content), "Relier").performClick();
    }

    /** Un faux micro : l'essai décide de ce qu'il entend. */
    private static final class FauxMicro extends Micro {
        final Suivi suivi;

        FauxMicro(Context c, Suivi s) { super(c, s); suivi = s; }

        @Override
        public void run() { suivi.micro(null); }
    }

    private final java.util.List<FauxMicro> micros = new java.util.ArrayList<>();

    private void attendre(java.util.function.BooleanSupplier quoi) throws Exception {
        for (int i = 0; i < 200 && !quoi.getAsBoolean(); i++) { Thread.sleep(25); shadowOf(Looper.getMainLooper()).idle(); }
        assertTrue(quoi.getAsBoolean());
    }

    @Before
    public void fauxMicro() {
        new Memoire(c).option("accord-1", true);
        EcouteService.fabrique = (x, s) -> { FauxMicro f = new FauxMicro(x, s); micros.add(f); return f; };
    }

    /** Le temps passe, micro en marche. */
    private static void minutes(FauxMicro f, int n) {
        for (int i = 0; i < n * 6; i++) {
            f.suivi.micro(null);
            shadowOf(Looper.getMainLooper()).idleFor(10, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    private String notification() {
        android.app.Notification n = shadowOf(c.getSystemService(NotificationManager.class)).getNotification(1);
        return n.extras.getCharSequence("android.title") + " / " + n.extras.getCharSequence("android.text");
    }

    @Test
    public void telephoneSeul() throws Exception {
        Activity a = Robolectric.buildActivity(BienvenueActivity.class).setup().get();
        assertFalse("jamais d'écoute sans le demander", new Memoire(c).ecouteIci());
        bouton(a.findViewById(android.R.id.content), "Utiliser ce téléphone").performClick();
        Memoire m = new Memoire(c);
        android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue("batterie annoncée avant d'écouter", d.isShowing() && !m.ecouteIci());
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(m.ecouteIci() && m.utile() && !m.relaie());

        // Micro refusé : on le dit, et rien n'écoute.
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        assertEquals("⚠️ SoundFlag : personne n'écoute / Ce téléphone : micro non autorisé · Pas relié à un serveur", notification());
        assertTrue(micros.isEmpty());
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        service.startCommand(0, 2);
        attendre(() -> EcouteService.ENTEND.equals(EcouteService.ici));
        assertEquals("SoundFlag : à l'écoute / Ce téléphone entend · Pas relié à un serveur", notification());

        m.option("ici-chien", false);
        FauxMicro f = micros.get(0);
        f.suivi.entendu(Son.CHIEN);
        f.suivi.entendu(Son.SONNETTE);
        f.suivi.entendu(Son.SONNETTE);
        attendre(() -> !EcouteService.actives.isEmpty());
        assertEquals("chien pas choisi, sonnette une seule fois", 1, m.historique().size());
        assertTrue(f.suivi.bruit() == Detecteur.Bruit.ALERTE && shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        f.suivi.entendu(Son.VERRE); // notre propre bruit
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, EcouteService.actives.size());
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 3);
        assertTrue(EcouteService.actives.isEmpty() && m.actives().isEmpty());
        for (Son s : new Son[] {Son.ALARME, Son.SONNETTE}) f.suivi.entendu(s); // la fin de la sonnerie
        shadowOf(Looper.getMainLooper()).idleFor(3_900, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue("4 s de calme après « J'ai vu »", EcouteService.actives.isEmpty() && f.suivi.bruit() == Detecteur.Bruit.AUTRE);
        shadowOf(Looper.getMainLooper()).idleFor(200, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("puis il écoute de nouveau", Detecteur.Bruit.AUCUN, f.suivi.bruit());
        f.suivi.entendu(Son.PORTE);
        attendre(() -> EcouteService.actives.size() == 1);
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 3);
        service.withIntent(new Intent().setAction(EcouteService.ESSAI).putExtra("cle", "alarme")).startCommand(0, 4);
        assertTrue("essai sans serveur", EcouteService.actives.get(0).essai);
        assertEquals("l'essai d'alarme ne déclenche pas une vraie alarme", Detecteur.Bruit.AUTRE, f.suivi.bruit());
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 5);

        // Micro pris par un appel : signalé après 30 s, puis tout redevient normal.
        f.suivi.micro(Micro.BLOQUE);
        attendre(() -> EcouteService.oreilles().startsWith("🔴"));
        NotificationManager n = c.getSystemService(NotificationManager.class);
        assertNull(shadowOf(n).getNotification(4));
        shadowOf(Looper.getMainLooper()).idleFor(31, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(shadowOf(n).getNotification(4));
        f.suivi.micro(null);
        attendre(() -> shadowOf(n).getNotification(4) == null);
        assertEquals("le même micro continue", 1, micros.size());

        // Rappel toutes les 2 h au départ, réglable, jamais si la personne n'en veut pas.
        minutes(f, 119);
        assertNull("pas avant 2 h", shadowOf(n).getNotification(5));
        minutes(f, 3);
        assertEquals("Depuis 2 h. Rien n'est enregistré.", shadowOf(n).getNotification(5).extras.getCharSequence("android.text").toString());
        assertEquals("Pause 1 h", shadowOf(n).getNotification(5).actions[0].title.toString());

        // Une heure de pause : le micro se ferme, tout le dit, et l'écoute reprend toute seule.
        service.withIntent(new Intent().setAction(EcouteService.PAUSE)).startCommand(0, 6);
        assertTrue(m.ecouteVoulue() && !m.ecouteIci() && EcouteService.ici == null && !shadowOf(service.get()).isStoppedBySelf());
        assertNull(shadowOf(n).getNotification(5));
        assertTrue(shadowOf(n).getNotification(1).extras.getCharSequence("android.text").toString().contains("Écoute en pause jusqu'à"));
        assertEquals("Reprendre l'écoute", shadowOf(n).getNotification(1).actions[0].title.toString());
        assertTrue(textes(Robolectric.buildActivity(AccueilActivity.class).setup().get()).contains("même une alarme"));
        shadowOf(Looper.getMainLooper()).idleFor(61, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("toujours en pause", 1, micros.size());
        m.ecouteEnPause(System.currentTimeMillis() - 1); // l'heure est passée
        shadowOf(Looper.getMainLooper()).idleFor(60, java.util.concurrent.TimeUnit.MINUTES);
        assertEquals("il écoute de nouveau", 2, micros.size());
        assertFalse(notification().contains("pause"));
        service.withIntent(new Intent().setAction(EcouteService.PAUSE)).startCommand(0, 6);
        service.withIntent(new Intent().setAction(EcouteService.REPRENDRE)).startCommand(0, 6);
        assertEquals("repris avant l'heure", 3, micros.size());
        f = micros.get(2);
        f.suivi.micro(null);
        attendre(() -> EcouteService.ENTEND.equals(EcouteService.ici));

        m.minute("rappel", 0);
        minutes(f, 130);
        assertNull(shadowOf(n).getNotification(5));
        service.withIntent(new Intent().setAction(EcouteService.ARRETER)).startCommand(0, 6);
        assertTrue("« Arrêter l'écoute » arrête tout", !m.ecouteIci() && EcouteService.ici == null && shadowOf(service.get()).isStoppedBySelf());
        // Balayée pendant l'écoute ou à l'arrêt, la notification d'état revient.
        n.cancel(1);
        new DemarrageReceiver().onReceive(c, new Intent());
        assertNotNull(shadowOf(n).getNotification(1));
        service.destroy();
        assertNull(EcouteService.ici);
        for (int i = 0; i < 2; i++) {
            android.app.Notification arret = shadowOf(n).getNotification(6);
            assertEquals("⚠️ SoundFlag : ne te prévient pas", arret.extras.getCharSequence("android.title").toString());
            assertTrue((arret.flags & android.app.Notification.FLAG_ONGOING_EVENT) != 0 && arret.deleteIntent != null);
            n.cancel(6);
            new DemarrageReceiver().onReceive(c, new Intent());
        }
        m.option("ecoute-ici", true);
        Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 7);
        assertNull("écoute reprise", shadowOf(n).getNotification(6));
    }

    /** Ce téléphone entend, le serveur relaie, et « J'ai vu » repart vers les autres sans alerter deux fois ici. */
    @Test(timeout = 60000)
    public void relais() throws Exception {
        Memoire m = new Memoire(c);
        java.util.concurrent.BlockingQueue<String> demandes = new java.util.concurrent.LinkedBlockingQueue<>();
        java.util.concurrent.BlockingQueue<java.net.Socket> fils = new java.util.concurrent.LinkedBlockingQueue<>();
        java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            while (!s.isClosed()) try {
                java.net.Socket k = s.accept();
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(k.getInputStream()));
                String d = r.readLine(), l;
                int taille = 0;
                while (!(l = r.readLine()).isEmpty()) if (l.toLowerCase().startsWith("content-length:")) taille = Integer.parseInt(l.substring(15).trim());
                char[] corps = new char[taille];
                for (int i = 0; i < taille; i++) corps[i] = (char) r.read();
                boolean fil = d.startsWith("GET");
                k.getOutputStream().write(("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n" + (fil ? "{\"type\":\"debut\",\"dernier\":4}\n{\"type\":\"boitiers\",\"liste\":["
                        + "{\"id\":1,\"nom\":\"Moi\",\"ok\":true,\"moi\":true},{\"id\":2,\"nom\":\"Bob\",\"ok\":true}]}\n" : "{}")).getBytes());
                k.getOutputStream().flush();
                if (fil) fils.add(k); else { k.close(); demandes.add(d.split(" ")[1] + " " + new String(corps)); }
            } catch (java.io.IOException e) { return; }
        });
        t.setDaemon(true);
        t.start();
        m.relier("http://127.0.0.1:" + s.getLocalPort(), "j");
        m.option("ecoute-ici", true);
        assertTrue("le relais est actif par défaut", m.relaie());
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        attendre(() -> !EcouteService.boitiers.isEmpty() && EcouteService.ENTEND.equals(EcouteService.ici));
        assertEquals("SoundFlag : synchronisé et à l'écoute / Ce téléphone entend · Bob entend", notification());
        attendre(() -> demandes.stream().anyMatch(d -> d.startsWith("/api/vivant") && d.contains("\"ecoute\":true") && d.contains("\"micro\":true")));
        demandes.clear();

        micros.get(0).suivi.entendu(Son.SONNETTE);
        attendre(() -> demandes.stream().anyMatch(d -> d.startsWith("/api/alerte") && d.contains("sonnette")));
        assertEquals(1, EcouteService.actives.size());
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 2); // vu avant le retour du serveur
        assertTrue(EcouteService.actives.isEmpty());
        long heure = System.currentTimeMillis() / 1000;
        java.net.Socket k = fils.take();
        String de = ",\"type\":\"alerte\",\"heure\":" + heure + ",\"de\":\"X\",\"titre\":\"T\",";
        k.getOutputStream().write(("{\"id\":5" + de + "\"appareil\":1,\"moi\":true,\"cle\":\"sonnette\"}\n").getBytes());
        attendre(() -> demandes.stream().anyMatch(d -> d.equals("/api/vu {\"jusqua\":5}")));
        assertEquals("pas d'alerte en double", "0 1 5", EcouteService.actives.size() + " " + m.historique().size() + " " + m.historique().get(0).id);

        // Bob n'est plus suivi : sa sonnette est ignorée, son alarme passe.
        m.option("suit-2", false);
        service.withIntent(new Intent()).startCommand(0, 3);
        assertEquals("", EcouteService.boitiers);
        k.getOutputStream().write(("{\"id\":6" + de + "\"appareil\":2,\"cle\":\"sonnette\"}\n{\"id\":7" + de + "\"appareil\":2,\"cle\":\"alarme\"}\n").getBytes());
        attendre(() -> m.depuis() == 7);
        assertEquals("1 ALARME", EcouteService.actives.size() + " " + EcouteService.actives.get(0).son);

        // Entendu loin d'ici : simple notification pour une sonnette, alerte pour une alarme.
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 5);
        m.option("suit-2", true);
        assertFalse("serveur d'avant la 0.8", m.serveurRecent());
        k.getOutputStream().write(("{\"type\":\"lieu\",\"dehors\":true}\n{\"type\":\"demande\",\"nom\":\"Zoé\"}\n{\"id\":8" + de + "\"appareil\":2,\"loin\":true,\"cle\":\"sonnette\"}\n").getBytes());
        attendre(() -> m.depuis() == 8);
        assertTrue(m.dehors() && EcouteService.actives.isEmpty());
        android.app.NotificationManager n = c.getSystemService(android.app.NotificationManager.class);
        assertTrue(shadowOf(n).getNotification("son", 8) != null && shadowOf(n).getNotification(7).extras.getCharSequence("android.title").toString().contains("Zoé"));
        assertTrue(notification().contains("Tu es dehors"));
        assertEquals(R.drawable.ic_dehors, shadowOf(n).getNotification(1).getSmallIcon().getResId());
        k.getOutputStream().write(("{\"id\":9" + de + "\"appareil\":2,\"loin\":true,\"cle\":\"alarme\"}\n").getBytes());
        attendre(() -> m.depuis() == 9);
        assertEquals(1, EcouteService.actives.size());
        demandes.clear();
        service.withIntent(new Intent().setAction(EcouteService.LIEU)).startCommand(0, 6);
        attendre(() -> demandes.contains("/api/lieu {\"dehors\":false}"));
        k.getOutputStream().write("{\"type\":\"lieu\",\"dehors\":false,\"ou\":\"maison\"}\n".getBytes());
        attendre(() -> "maison".equals(m.ou()));
        assertEquals(R.drawable.ic_maison, shadowOf(n).getNotification(1).getSmallIcon().getResId());

        // Fausse alerte entendue par Bob : c'est lui qui se règle. Et un autre téléphone peut régler celui-ci.
        Message deBob = m.historique().get(0);
        Activity fausse = Robolectric.buildActivity(FausseActivity.class, FausseActivity.pour(c, deBob)).setup().get();
        assertTrue(textes(fausse), textes(fausse).contains("doit d'abord être mis à jour"));
        k.getOutputStream().write(("{\"type\":\"boitiers\",\"liste\":[{\"id\":2,\"nom\":\"Bob\",\"ok\":true,\"finesse\":{\"alarme\":1,\"chien\":4}}]}\n").getBytes());
        attendre(() -> m.boitiers().toString().contains("finesse"));
        fausse = Robolectric.buildActivity(FausseActivity.class, FausseActivity.pour(c, deBob)).setup().get();
        bouton(fausse.findViewById(android.R.id.content), "C'était une fausse alerte").performClick();
        service.withIntent(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService()).startCommand(0, 7);
        attendre(() -> demandes.contains("/api/finesse {\"alerte\":9}") && m.fausse(deBob));
        assertEquals("ce téléphone-ci ne change pas", Detecteur.NORMAL, m.finesse(Son.ALARME));
        demandes.clear();
        k.getOutputStream().write(("{\"id\":10,\"type\":\"finesse\",\"heure\":1,\"appareil\":1,\"moi\":true,\"cle\":\"bebe\",\"texte\":\"+\"}\n{\"id\":11,\"type\":\"finesse\",\"heure\":1,\"appareil\":2,\"cle\":\"chien\",\"texte\":\"4\"}\n"
                + "{\"id\":12,\"type\":\"finesse\",\"heure\":1,\"appareil\":1,\"moi\":true,\"cle\":\"porte\",\"texte\":\"bof\"}\n").getBytes());
        attendre(() -> m.depuis() == 12);
        assertEquals("2 1 1", m.finesse(Son.BEBE) + " " + m.finesse(Son.CHIEN) + " " + m.finesse(Son.PORTE));
        attendre(() -> demandes.stream().anyMatch(d -> d.startsWith("/api/vivant") && d.contains("\"bebe\":2")));
        Activity fin = Robolectric.buildActivity(FinesseActivity.class).setup().get();
        assertTrue(textes(fin), textes(fin).contains("Ce téléphone") && textes(fin).contains("Bébé qui pleure : un peu plus strict") && textes(fin).contains("Bob") && textes(fin).contains("Chien : très strict"));

        // Écoute coupée : le serveur le sait, ce n'est pas une panne.
        m.option("ecoute-ici", false);
        service.startCommand(0, 4);
        attendre(() -> demandes.stream().anyMatch(d -> d.startsWith("/api/vivant") && d.contains("\"ecoute\":false")));
        attendre(() -> !m.lireOption("annonce", false));
        service.destroy();
        s.close();
    }

    /** Rien ne s'ouvre avant l'accord, mais une écoute déjà réglée continue. */
    @Test
    public void avertissement() {
        Memoire m = new Memoire(c);
        m.option("accord-1", false);
        m.option("ecoute-ici", true);
        Activity a = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertEquals(EcouteService.class.getName(), shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService().getComponent().getClassName());
        assertEquals(AvantActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        assertTrue(a.isFinishing());
        android.net.Uri lien = android.net.Uri.parse("soundflag://rejoindre?serveur=https%3A%2F%2Fa.test&invitation=" + "a".repeat(32));
        a = Robolectric.buildActivity(RejoindreActivity.class, new Intent(Intent.ACTION_VIEW, lien)).setup().get();
        a = Robolectric.buildActivity(AvantActivity.class, shadowOf(a).getNextStartedActivity()).setup().get();
        assertTrue(textes(a).contains("pas un dispositif médical"));
        View v = a.findViewById(android.R.id.content);
        Button continuer = bouton(v, "Continuer");
        assertFalse(continuer.isEnabled());
        bouton(v, "J'ai lu et compris").performClick();
        continuer.performClick();
        Intent suite = shadowOf(a).getNextStartedActivity();
        assertEquals(RejoindreActivity.class.getName() + lien, suite.getComponent().getClassName() + suite.getData());
        assertTrue(AvantActivity.accepte(m));
        a = Robolectric.buildActivity(AvantActivity.class).setup().get();
        assertTrue("relecture", textes(a).contains("Avertissement") && bouton(a.findViewById(android.R.id.content), "Continuer") == null);
    }

    /** La question ne vient qu'avec une appli neuve, et le QR code n'est pas perdu en route. */
    @Test
    public void sonOuPas() {
        Memoire m = new Memoire(c);
        assertFalse("déjà installée : aucune question", PrevenirActivity.aDemander(m));
        m.option("accord-1", false);
        android.net.Uri lien = android.net.Uri.parse("soundflag://rejoindre?serveur=https%3A%2F%2Fa.test&invitation=" + "a".repeat(32));
        Activity a = Robolectric.buildActivity(AvantActivity.class, new Intent().setData(lien)).setup().get();
        bouton(a.findViewById(android.R.id.content), "J'ai lu et compris").performClick();
        bouton(a.findViewById(android.R.id.content), "Continuer").performClick();
        a = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertEquals(PrevenirActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        a = Robolectric.buildActivity(RejoindreActivity.class, new Intent(Intent.ACTION_VIEW, lien)).setup().get();
        Intent suite = shadowOf(a).getNextStartedActivity();
        assertEquals(PrevenirActivity.class.getName() + lien, suite.getComponent().getClassName() + suite.getData());
        a = Robolectric.buildActivity(PrevenirActivity.class, suite).setup().get();
        assertTrue(textes(a).contains("Comment veux-tu être prévenu ?"));
        bouton(a.findViewById(android.R.id.content), "Choisir").performClick(); // le premier : sans son
        assertTrue(!m.sonne(Son.ALARME) && m.flashe(Son.ALARME) && !PrevenirActivity.aDemander(m));
        suite = shadowOf(a).getNextStartedActivity();
        assertEquals(RejoindreActivity.class.getName() + lien, suite.getComponent().getClassName() + suite.getData());
        m.option("accord-1", false);
        m.option("ecoute-ici", true);
        PrevenirActivity.prevoir(m);
        assertFalse("déjà réglée", PrevenirActivity.aDemander(m));
    }

    @Test
    public void qrCode() throws Exception {
        String lien = "https://exemple.test/rejoindre#abcdefghijklmnopqrstuvwxyz012345";
        android.graphics.Bitmap b = android.graphics.Bitmap.createScaledBitmap(AjouterActivity.dessiner(lien), 264, 264, false);
        int[] p = new int[264 * 264];
        b.getPixels(p, 0, 264, 0, 0, 264, 264);
        assertEquals(lien, new com.google.zxing.qrcode.QRCodeReader().decode(new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(264, 264, p)))).getText());
    }

    @Test
    public void rappelPleinEcran() {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        EcouteService.rappelerPleinEcran(c, true);
        android.app.Notification r = shadowOf(n).getNotification(8);
        if (android.os.Build.VERSION.SDK_INT < 34) {
            assertNull(r);
            return;
        }
        assertEquals("SoundFlag : remets le plein écran", r.extras.getCharSequence("android.title").toString());
        Intent i = shadowOf(r.contentIntent).getSavedIntent();
        assertEquals("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT package:" + c.getPackageName(), i.getAction() + " " + i.getData());
        EcouteService.rappelerPleinEcran(c, false);
        assertNull(shadowOf(n).getNotification(8));
    }

    /** Un boîtier qui annonce un signe de vie plus fréquent : sa panne se voit plus tôt, et changer de délai ne signale rien. */
    @Test(timeout = 20000)
    public void panneVite() throws Exception {
        assertEquals("35000 75000 75000", Fil.silence(15) + " " + Fil.silence(0) + " " + Fil.silence(30));
        java.util.concurrent.BlockingQueue<String> etats = new java.util.concurrent.LinkedBlockingQueue<>();
        java.util.concurrent.atomic.AtomicInteger fois = new java.util.concurrent.atomic.AtomicInteger();
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))) {
            new Thread(() -> {
                try {
                    while (true) {
                        java.net.Socket x = s.accept();
                        fois.incrementAndGet();
                        x.getInputStream().read(new byte[4096]);
                        x.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n{\"type\":\"debut\",\"dernier\":0,\"vie\":1}\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        x.getOutputStream().flush(); // puis plus rien, comme un boîtier débranché
                    }
                } catch (java.io.IOException e) {
                    // fin de l'essai
                }
            }).start();
            Fil f = new Fil("http://127.0.0.1:" + s.getLocalPort(), "j", new Fil.Suivi() {
                @Override public long depuis() { return 0; }
                @Override public void ligne(org.json.JSONObject o) {}
                @Override public void etat(String p) { etats.add(String.valueOf(p)); }
            });
            new Thread(f).start();
            assertEquals("null null", etats.take() + " " + etats.take());
            assertEquals("une seule fois rebranché", 2, fois.get());
            long t = System.nanoTime();
            assertEquals("Serveur injoignable", etats.take());
            long ms = (System.nanoTime() - t) / 1_000_000;
            assertTrue(ms + " ms", ms > 5000 && ms < 11000);
            f.arreter();
        }
    }

    /** Le QR affiché par un téléphone, lu comme le ferait l'appareil photo de l'autre : image couchée, lignes plus longues que l'image. */
    @Test
    public void scanner() {
        String i = "a".repeat(32), maison = "soundflag://rejoindre?maison=71c2000000000000&hote=192.168.1.21:8080&invitation=" + i;
        int cote = 400, w = 640, t = 480, ligne = 704;
        android.graphics.Bitmap b = android.graphics.Bitmap.createScaledBitmap(AjouterActivity.dessiner(maison), cote, cote, false);
        byte[] gris = new byte[ligne * t];
        java.util.Arrays.fill(gris, (byte) 90);
        for (int y = 0; y < cote; y++) for (int x = 0; x < cote; x++) gris[(y + 40) * ligne + x + 120] = (byte) ((b.getPixel(y, cote - 1 - x) & 255) * 3 / 4 + 20);
        assertEquals(maison, ScannerActivity.decoder(gris, ligne, w, t, new com.google.zxing.qrcode.QRCodeReader()));
        assertNull(ScannerActivity.decoder(new byte[ligne * t], ligne, w, t, new com.google.zxing.qrcode.QRCodeReader()));
        assertEquals("1280x720", ScannerActivity.taille(new android.util.Size[] {new android.util.Size(4000, 3000), new android.util.Size(1280, 720), new android.util.Size(640, 480)}).toString());

        assertEquals("soundflag://rejoindre?serveur=https%3A%2F%2Fa.test&invitation=" + i, ScannerActivity.lien("https://a.test/rejoindre#" + i).toString());
        for (String s : new String[] {"", "bonjour", "https://a.test", "http://mechant.test/rejoindre#" + i, "a.test/rejoindre#" + i, "WIFI:S:x;;"}) assertNull(s, ScannerActivity.lien(s));

        // Refusé : on l'explique. Accepté puis lu : l'écran suivant montre à qui on se relie.
        new Memoire(c).option("accord-1", true);
        assertTrue(textes(Robolectric.buildActivity(ScannerActivity.class).setup().get()).contains("Aucune image n'est gardée"));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.CAMERA);
        ScannerActivity a = Robolectric.buildActivity(ScannerActivity.class).setup().get();
        a.recu("bonjour");
        assertTrue(textes(a).contains("pas un QR code SoundFlag") && !a.isFinishing());
        a.recu(maison);
        assertTrue(a.isFinishing());
        Activity r = Robolectric.buildActivity(RejoindreActivity.class, shadowOf(a).getNextStartedActivity()).setup().get();
        assertTrue(textes(r).contains("Boîtier de la maison") && bouton(r.findViewById(android.R.id.content), "Demander à rejoindre").isEnabled());
    }

    /** Un lien piégé ne fait rien tout seul : l'adresse est montrée, et rien n'est retenu avant l'accord du serveur. */
    @Test
    public void rejoindre() {
        for (String s : new String[] {"soundflag://rejoindre", "soundflag://rejoindre?serveur=http://mechant.test&invitation=" + "a".repeat(32), "soundflag:rejoindre", "soundflag://rejoindre?serveur=https://a.test&invitation=x"}) {
            Activity a = Robolectric.buildActivity(RejoindreActivity.class, new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(s))).setup().get();
            assertTrue(s, textes(a).contains("incomplet") && bouton(a.findViewById(android.R.id.content), "Demander à rejoindre") == null);
        }
        Activity a = Robolectric.buildActivity(RejoindreActivity.class, new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("soundflag://rejoindre?serveur=https%3A%2F%2Fa.test&invitation=" + "a".repeat(32)))).setup().get();
        assertTrue(textes(a).contains("https://a.test") && bouton(a.findViewById(android.R.id.content), "Demander à rejoindre").isEnabled());
        assertNull(new Memoire(c).jeton());
    }

    @Test
    public void quiEcoute() {
        Activity a = Robolectric.buildActivity(OreillesActivity.class).setup().get();
        assertTrue(textes(a).contains("Relier à un serveur") && !textes(a).contains("Prévenir aussi les autres"));
        android.widget.Switch ecoute = interrupteurs(a.findViewById(android.R.id.content)).get(0);
        assertFalse(ecoute.isChecked());
        for (int i = 0; i < 2; i++) { // refusé, puis accepté
            ecoute.performClick();
            assertFalse("rien avant l'accord", new Memoire(c).ecouteIci());
            ((android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog()).getButton(i == 0 ? android.app.AlertDialog.BUTTON_NEGATIVE : android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(i == 1, new Memoire(c).ecouteIci());
            assertEquals(i == 1, ecoute.isChecked());
        }
        new Memoire(c).relier("http://127.0.0.1:9", "j");
        new Memoire(c).boitiers(new org.json.JSONArray(java.util.List.of(new org.json.JSONObject(java.util.Map.of("id", 2, "nom", "Salon", "ok", true)))));
        a = Robolectric.buildActivity(OreillesActivity.class).setup().get();
        assertTrue(textes(a).contains("Prévenir aussi les autres") && textes(a).contains("Salon"));
        String l = textes(Robolectric.buildActivity(LicencesActivity.class).setup().get());
        assertTrue(l.contains("YAMNet") && l.contains("Apache License") && l.contains("Mozilla Public License") && l.contains("PolyForm"));
    }

    @Test
    public void reglages() {
        new Memoire(c).relier("http://127.0.0.1:9", "j");
        org.robolectric.android.controller.ActivityController<ReglagesActivity> menu = Robolectric.buildActivity(ReglagesActivity.class).setup();
        String t = textes(menu.get());
        for (ReglagesActivity.Partie p : ReglagesActivity.Partie.values()) assertTrue(p.nom, t.contains(p.nom));
        assertTrue(t, t.contains("Flash et sonnerie forte") && t.contains("Tous les sons préviennent") && t.contains("Désactivé") && t.contains("Relié à un serveur") && !t.contains("Verre cassé"));
        Memoire m = new Memoire(c);
        m.option("sonnerie", false);
        m.option("nuit", true);
        m.mode(Son.CHIEN, Son.Mode.RIEN);
        menu.pause().resume();
        t = textes(menu.get());
        assertTrue("le résumé suit", t.contains("Flash, sonnerie coupée") && t.contains("De 22 h à 7 h") && t.contains("1 son ne prévient pas"));
        m.option("sonnerie", true);
        m.option("nuit", false);
        m.mode(Son.CHIEN, Son.CHIEN.defaut);
        assertTrue(textes(reglages(ReglagesActivity.Partie.APPAREILS)).contains("http://127.0.0.1:9"));
        assertTrue(textes(reglages(ReglagesActivity.Partie.PROPOS)).contains("PolyForm"));
        Activity a = reglages(ReglagesActivity.Partie.NUIT), sons = reglages(ReglagesActivity.Partie.SONS);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(textes(a).contains("Début : 22 h 00") && textes(sons).contains("Verre cassé"));
        for (Son s : Son.values()) assertEquals(s.defaut, m.mode(s));
        assertTrue(m.laNuit(Son.BEBE) && !m.laNuit(Son.SONNETTE));
        android.widget.Switch nuit = null;
        for (android.widget.Switch s : interrupteurs(a.findViewById(android.R.id.content))) if ("Sonnette".contentEquals(s.getText())) nuit = s;
        nuit.performClick();
        assertTrue("la sonnette prévient maintenant la nuit", new Memoire(c).laNuit(Son.SONNETTE));
        java.util.List<android.media.MediaPlayer> airs = new java.util.ArrayList<>();
        ShadowMediaPlayer.setMediaInfoProvider(s -> new ShadowMediaPlayer.MediaInfo(3600, 0));
        ShadowMediaPlayer.setCreateListener((lecteur, ombre) -> airs.add(lecteur));
        bouton(sons.findViewById(android.R.id.content), "Essayer").performClick();
        assertTrue("la sonnerie joue sans rien régler", airs.size() == 1 && airs.get(0).isPlaying() && airs.get(0).isLooping());
        assertTrue(shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        assertTrue(textes(Robolectric.buildActivity(AccueilActivity.class).setup().get()).contains("Rien pour l'instant"));
    }

    @Test(timeout = 30000)
    public void miseAJour() throws Exception {
        assertTrue(MiseAJour.plusRecente("0.10.10", "0.10.9") && MiseAJour.plusRecente("1.0", "0.99.9") && !MiseAJour.plusRecente("0.10.4", "0.10.4") && !MiseAJour.plusRecente("0.9.9", "0.10") && !MiseAJour.plusRecente("", "0.1"));
        assertEquals("• Son : plus fort, voir ici\n\nFin", MiseAJour.lisible("- **Son** : plus fort, voir [ici](https://x.org)\r\n\r\nFin\r\n"));
        String[] reponse = {"HTTP/1.1 200 OK", "{\"tag_name\":\"v99.1\",\"body\":\"- **Nouveau** son\"}"};
        java.util.concurrent.atomic.AtomicInteger vues = new java.util.concurrent.atomic.AtomicInteger();
        java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            while (!s.isClosed()) try (java.net.Socket k = s.accept()) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(k.getInputStream()));
                while (!r.readLine().isEmpty()) { /* en-têtes */ }
                vues.incrementAndGet();
                k.getOutputStream().write((reponse[0] + "\r\nConnection: close\r\n\r\n" + reponse[1]).getBytes());
            } catch (java.io.IOException e) { return; }
        });
        t.setDaemon(true);
        t.start();
        String vraie = MiseAJour.source;
        MiseAJour.source = "http://127.0.0.1:" + s.getLocalPort() + "/";
        try {
            Memoire m = new Memoire(c);
            m.option("ecoute-ici", true);
            NotificationManager n = c.getSystemService(NotificationManager.class);
            ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create();
            shadowOf(Looper.getMainLooper()).idleFor(301, java.util.concurrent.TimeUnit.SECONDS);
            for (int i = 0; i < 200 && shadowOf(n).getNotification(9) == null; i++) { Thread.sleep(25); shadowOf(Looper.getMainLooper()).idle(); }
            assertEquals("SoundFlag : mise à jour 99.1", shadowOf(n).getNotification(9).extras.getCharSequence("android.title").toString());
            n.cancel(9);
            EcouteService.annoncerMaj(c);
            assertNull("annoncée une seule fois", shadowOf(n).getNotification(9));
            shadowOf(Looper.getMainLooper()).idleFor(3, java.util.concurrent.TimeUnit.HOURS);
            Thread.sleep(300);
            assertEquals("une fois par jour", 1, vues.get());
            service.destroy();

            Activity a = Robolectric.buildActivity(AccueilActivity.class).setup().get();
            assertTrue(textes(a).contains("Mise à jour disponible"));
            MiseAJour.montrer(a, m);
            android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(shadowOf(d).getMessage().toString().startsWith("• Nouveau son"));
            d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("https://github.com/soundflag/soundflag-app/releases/download/v99.1/soundflag-99.1.apk", shadowOf(a).getNextStartedActivity().getDataString());

            reponse[1] = "{\"tag_name\":\"v" + MiseAJour.installee(c) + "\",\"body\":\"\"}";
            Activity g = reglages(ReglagesActivity.Partie.PROPOS);
            bouton(g.findViewById(android.R.id.content), "Chercher maintenant").performClick();
            for (int i = 0; i < 200 && !textes(g).contains("Tu as la dernière version"); i++) { Thread.sleep(25); shadowOf(Looper.getMainLooper()).idle(); }
            assertTrue(textes(g).contains("Tu as la dernière version"));
            for (String faux : new String[] {"{}", "{\"tag_name\":\"v9/../../x\"}", "pas du json"}) {
                reponse[1] = faux;
                try { MiseAJour.verifier(m); org.junit.Assert.fail(faux); } catch (java.io.IOException e) { /* refusé */ }
            }
            reponse[1] = "{\"tag_name\":\"v99.2\",\"body\":\"\"}";
            MiseAJour.verifier(m);
            assertEquals("99.2", MiseAJour.disponible(c, m));
            m.option("maj", false);
            assertNull("coupé dans les réglages", MiseAJour.disponible(c, m));
            assertTrue(!MiseAJour.aVerifier(m));
        } finally {
            MiseAJour.source = vraie;
            s.close();
        }
    }

    @Test
    public void derniersSons() {
        Memoire m = new Memoire(c);
        m.option("ecoute-ici", true);
        assertTrue(textes(Robolectric.buildActivity(HistoriqueActivity.class).setup().get()).contains("Rien pour l'instant"));
        for (int i = 1; i <= 12; i++) m.ajouter(Message.locale(-i, i == 12 ? Son.CHIEN : Son.SONNETTE, i == 12));
        Activity a = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        String t = textes(a);
        assertEquals("cinq sons sur l'accueil", 4, t.split("Sonnette", -1).length - 1);
        assertTrue(t.contains("Chien\nEssai lancé par ce téléphone") && t.contains("Sonnette\nEntendu par ce téléphone"));
        bouton(a.findViewById(android.R.id.content), "Voir les détails").performClick();
        assertEquals(HistoriqueActivity.class.getName(), shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        t = textes(Robolectric.buildActivity(HistoriqueActivity.class).setup().get());
        assertEquals("tous dans les détails", 11, t.split("Sonnette", -1).length - 1);
        assertTrue(t, t.contains("Entendu par ce téléphone") && t.contains("Essai lancé par ce téléphone"));
    }

    @Test
    public void sansBruit() {
        java.util.List<android.media.MediaPlayer> airs = new java.util.ArrayList<>();
        ShadowMediaPlayer.setMediaInfoProvider(x -> new ShadowMediaPlayer.MediaInfo(3600, 0));
        ShadowMediaPlayer.setCreateListener((lecteur, ombre) -> airs.add(lecteur));
        Memoire m = new Memoire(c);
        java.util.function.Function<String, View> inter = nom -> {
            for (android.widget.Switch s : interrupteurs(reglages(ReglagesActivity.Partie.SON).findViewById(android.R.id.content))) if (nom.contentEquals(s.getText())) return s;
            View v = rond(reglages(ReglagesActivity.Partie.SONS).findViewById(android.R.id.content), nom);
            if (v == null) throw new AssertionError(nom);
            return v;
        };
        inter.apply("Sonnerie : Sonnette").performClick();
        assertEquals("Sonnette : sonnerie désactivée", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        assertTrue("coupée pour la sonnette seulement", !m.sonne(Son.SONNETTE) && m.sonne(Son.ALARME));
        Sirene x = new Sirene(c, m, false);
        x.demarrer(Son.SONNETTE);
        assertEquals(0, airs.size());
        assertTrue("elle vibre quand même", shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        x.demarrer(Son.PORTE);
        assertEquals(1, airs.size());
        inter.apply("Sonnerie").performClick();
        for (Son s : Son.values()) assertTrue("plus aucun bruit", !m.sonne(s));
        assertEquals(View.GONE, inter.apply("Sonnerie : Alarme").getVisibility());
        x.demarrer(Son.ALARME);
        assertEquals(1, airs.size());
        x.arreter();

        // Le flash se règle de la même façon.
        inter.apply("Flash : Sonnette").performClick();
        assertEquals("Sonnette : flash désactivé", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        assertTrue(!m.flashe(Son.SONNETTE) && m.flashe(Son.ALARME));
        assertEquals("pas de flash pour une notification", View.GONE, inter.apply("Flash : Chien").getVisibility());
        assertEquals(View.VISIBLE, inter.apply("Flash : " + Son.PORTE.nom).getVisibility());
        inter.apply("Flash du téléphone").performClick();
        for (Son s : Son.values()) assertTrue(!m.flashe(s));
        assertEquals(View.GONE, inter.apply("Flash : Alarme").getVisibility());

        // Une simple notification se tait aussi.
        m.option("ecoute-ici", true);
        NotificationManager n = c.getSystemService(NotificationManager.class);
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create();
        assertNull(n.getNotificationChannel("info-muet").getSound());
        assertTrue(n.getNotificationChannel("info-muet").shouldVibrate() && n.getNotificationChannel("info").getSound() != null);
        EcouteService.rappelerPleinEcran(c, true);
        if (android.os.Build.VERSION.SDK_INT >= 34) assertEquals("rappel-muet", shadowOf(n).getNotification(8).getChannelId());
        service.destroy();
    }

    @Test
    public void magasin() {
        Memoire m = new Memoire(c);
        m.texte("maj-version", "99.1");
        m.texte("maj-texte", "• Nouveau");
        Activity a = Robolectric.buildActivity(ReglagesActivity.class).setup().get();
        assertNull("aucun magasin", MiseAJour.magasin(c));
        poserMagasin("zed.komi", "Komi Store", "githubstore", "repo");
        assertEquals("posé à la main, mais Komi est là", "githubstore://repo/soundflag/soundflag-app", MiseAJour.magasin(c).getDataString());
        poserMagasin("org.autre", "Autre magasin", "market", "details");
        c.getPackageManager().setInstallerPackageName(c.getPackageName(), "org.autre");
        if (android.os.Build.VERSION.SDK_INT >= 30) shadowOf(c.getPackageManager()).setInstallSourceInfo(c.getPackageName(), "org.autre", "org.autre");
        MiseAJour.montrer(a, m);
        android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        Button b = d.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
        assertEquals("Ouvrir Autre magasin", b.getText().toString());
        b.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        Intent i = shadowOf(a).getNextStartedActivity();
        assertEquals("celui qui l'a installé d'abord", "org.autre market://details?id=" + c.getPackageName(), i.getPackage() + " " + i.getDataString());
        d.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(shadowOf(a).getNextStartedActivity().getDataString().endsWith("/soundflag-99.1.apk"));
    }

    private void poserMagasin(String paquet, String nom, String scheme, String hote) {
        android.content.pm.PackageInfo p = new android.content.pm.PackageInfo();
        p.packageName = paquet;
        p.applicationInfo = new android.content.pm.ApplicationInfo();
        p.applicationInfo.packageName = paquet;
        p.applicationInfo.nonLocalizedLabel = nom;
        shadowOf(c.getPackageManager()).installPackage(p);
        android.content.ComponentName n = new android.content.ComponentName(paquet, paquet + ".Page");
        shadowOf(c.getPackageManager()).addActivityIfNotPresent(n);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_VIEW);
        f.addCategory(Intent.CATEGORY_DEFAULT);
        f.addDataScheme(scheme);
        f.addDataAuthority(hote, null);
        shadowOf(c.getPackageManager()).addIntentFilterForActivity(n, f);
    }

    /** Mal reconnu, ou bien reconnu mais pas voulu maintenant : deux choses différentes. */
    @Test
    public void fausseAlerteOuPause() {
        Memoire m = new Memoire(c);
        m.option("ecoute-ici", true);
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        ServiceController<EcouteService> service = Robolectric.buildService(EcouteService.class, new Intent()).create().startCommand(0, 1);
        shadowOf(Looper.getMainLooper()).idle();
        Micro.Suivi micro = micros.get(0).suivi;
        micro.entendu(Son.BEBE);
        shadowOf(Looper.getMainLooper()).idle();
        AlerteActivity a = Robolectric.buildActivity(AlerteActivity.class).setup().get();
        while (shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService() != null) { /* déjà traités */ }
        bouton(a.findViewById(android.R.id.content), "Fausse alerte ou pause").performClick();
        Intent page = shadowOf(a).getNextStartedActivity();
        service.withIntent(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService()).startCommand(0, 2);
        assertTrue("l'alerte s'arrête tout de suite", EcouteService.actives.isEmpty() && a.isFinishing());

        Activity f = Robolectric.buildActivity(FausseActivity.class, page).setup().get();
        assertTrue(textes(f), textes(f).contains("Bébé qui pleure") && textes(f).contains("Attention : si c'était vraiment ce son"));
        bouton(f.findViewById(android.R.id.content), "1 heure").performClick();
        assertTrue(f.isFinishing() && m.pause(Son.BEBE) > 0);
        assertEquals("une pause ne change pas la détection", Detecteur.NORMAL, micro.finesse(Son.BEBE));
        service.withIntent(new Intent()).startCommand(0, 3);
        assertTrue(notification(), notification().contains("En pause : Bébé qui pleure jusqu'à "));
        shadowOf(Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.SECONDS); // juste après une alerte, on n'écoute pas encore
        micro.entendu(Son.BEBE);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue("rien ne sonne, mais on le retrouve", EcouteService.actives.isEmpty() && m.historique().size() == 2);
        micro.entendu(Son.SONNETTE);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("les autres sons préviennent toujours", 1, EcouteService.actives.size());
        service.withIntent(new Intent().setAction(EcouteService.VU)).startCommand(0, 4);
        Activity accueil = Robolectric.buildActivity(AccueilActivity.class).setup().get();
        assertTrue(textes(accueil).contains("En pause jusqu'à"));
        bouton(accueil.findViewById(android.R.id.content), "Reprendre").performClick();
        assertTrue(m.pause(Son.BEBE) == 0 && !textes(accueil).contains("En pause jusqu'à"));
        m.pause(Son.BEBE, System.currentTimeMillis() + 90L * 86400_000);
        assertEquals("horloge changée : pas de pause sans fin", 0, m.pause(Son.BEBE));
        assertTrue(m.demainMatin() > System.currentTimeMillis() && m.demainMatin() - System.currentTimeMillis() <= 86400_000);

        f = Robolectric.buildActivity(FausseActivity.class, page).setup().get();
        bouton(f.findViewById(android.R.id.content), "C'était une fausse alerte").performClick();
        assertEquals("un cran de plus", 2, micro.finesse(Son.BEBE));
        f = Robolectric.buildActivity(FausseActivity.class, page).setup().get();
        assertNull("une seule fois par alerte", bouton(f.findViewById(android.R.id.content), "C'était une fausse alerte"));
        assertTrue(textes(Robolectric.buildActivity(HistoriqueActivity.class).setup().get()).contains("Fausse alerte\n"));

        // L'alarme : jamais en pause, et toujours entendue.
        m.pause(Son.ALARME, System.currentTimeMillis() + 60_000);
        assertEquals(0, m.pause(Son.ALARME));
        f = Robolectric.buildActivity(FausseActivity.class, FausseActivity.pour(c, Message.locale(-5, Son.ALARME, false))).setup().get();
        assertTrue(textes(f).contains("Une alarme ne se met pas en pause") && textes(f).contains("Une vraie alarme préviendra toujours"));
        assertNull(bouton(f.findViewById(android.R.id.content), "1 heure"));
        assertTrue("un essai ne se corrige pas", Robolectric.buildActivity(FausseActivity.class, FausseActivity.pour(c, Message.locale(-6, Son.CHIEN, true))).create().get().isFinishing());

        Activity r = Robolectric.buildActivity(FinesseActivity.class).setup().get();
        assertTrue(textes(r), textes(r).contains("Bébé qui pleure : un peu plus strict") && textes(r).contains("Alarme : normal"));
        bouton(r.findViewById(android.R.id.content), "Revenir à l'ancienne détection").performClick();
        assertEquals("0 1 1", m.finesse(Son.ALARME) + " " + m.finesse(Son.BEBE) + " " + m.finesse(Son.SONNETTE));
        assertEquals("l'écoute en cours le sait", 0, micro.finesse(Son.ALARME));
        m.finesse(Son.CHIEN, 3);
        r = Robolectric.buildActivity(FinesseActivity.class).setup().get();
        bouton(r.findViewById(android.R.id.content), "Tout remettre sur normal").performClick();
        for (Son s : Son.values()) assertEquals(Detecteur.NORMAL, m.finesse(s));
        service.destroy();
    }

    @Test
    public void quiAEntendu() throws Exception {
        String debut = "{\"id\":1,\"heure\":1000,\"type\":\"alerte\",\"de\":\"Salon\",\"cle\":";
        assertEquals("Entendu par Salon", Message.lire(debut + "\"sonnette\"}").origine());
        assertEquals("Essai lancé par Salon", Message.lire(debut + "\"sonnette\",\"texte\":\"essai\"}").origine());
        assertEquals("Entendu par ce téléphone", Message.lire(debut + "\"sonnette\",\"moi\":true}").origine());
        for (String s : new String[] {"panne", "retour"}) {
            Message m = Message.lire(debut + "\"" + s + "\"}");
            assertEquals("un appareil en panne n'a rien entendu", "", m.origine());
            assertTrue(EcouteService.detail(m).startsWith("À "));
        }
    }

    @Test
    public void volume() {
        android.media.AudioManager a = c.getSystemService(android.media.AudioManager.class);
        int s = android.media.AudioManager.STREAM_ALARM, max = a.getStreamMaxVolume(s);
        a.setStreamVolume(s, 2, 0);
        java.util.List<android.media.MediaPlayer> airs = new java.util.ArrayList<>();
        ShadowMediaPlayer.setMediaInfoProvider(x -> new ShadowMediaPlayer.MediaInfo(3600, 0));
        ShadowMediaPlayer.setCreateListener((lecteur, ombre) -> airs.add(lecteur));
        Memoire m = new Memoire(c);
        Sirene x = new Sirene(c, m, false);
        a.setRingerMode(android.media.AudioManager.RINGER_MODE_SILENT);
        x.demarrer(Son.SONNETTE);
        assertEquals("sonne fort même en silencieux", max, a.getStreamVolume(s));
        assertEquals(0.1f, shadowOf(airs.get(0)).getLeftVolume(), 0.01f);
        shadowOf(Looper.getMainLooper()).idleFor(10, java.util.concurrent.TimeUnit.SECONDS);
        float milieu = shadowOf(airs.get(0)).getLeftVolume();
        assertTrue("monte petit à petit : " + milieu, milieu > 0.2f && milieu < 0.5f);
        shadowOf(Looper.getMainLooper()).idleFor(11, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(1f, shadowOf(airs.get(0)).getLeftVolume(), 0.001f);
        x.demarrer(Son.ALARME);
        shadowOf(Looper.getMainLooper()).idleFor(4, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("alarme : vite à fond", 1f, shadowOf(airs.get(1)).getLeftVolume(), 0.001f);
        x.arreter();
        assertEquals("le réglage du téléphone revient", 2, a.getStreamVolume(s));

        x.demarrer(Son.SONNETTE); // appli coupée en pleine alerte : rendu au démarrage suivant
        assertEquals(max, a.getStreamVolume(s));
        new Sirene(c, new Memoire(c), false).rendreVolume();
        assertEquals(2, a.getStreamVolume(s));
        x.arreter();

        m.minute("volume", 40);
        Sirene essai = new Sirene(c, m, true);
        essai.demarrer(Son.SONNETTE);
        assertEquals(Math.round(max * 0.4f), a.getStreamVolume(s));
        assertEquals("aperçu : tout de suite au volume choisi", 1f, shadowOf(airs.get(airs.size() - 1)).getLeftVolume(), 0.001f);
        essai.arreter();

        int avant = airs.size();
        m.option("silencieux", true);
        x.demarrer(Son.SONNETTE);
        assertEquals("suit le silencieux", avant, airs.size());
        assertTrue(shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        assertEquals(2, a.getStreamVolume(s));
        x.arreter();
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
        assertEquals("Synchronisé / 🟢 Salon entend", EcouteService.etat + " / " + EcouteService.boitiers);
        android.app.Notification n = shadowOf(c.getSystemService(NotificationManager.class)).getNotification(1);
        assertEquals("SoundFlag : synchronisé et à l'écoute / Salon entend · Ce téléphone n'écoute pas", n.extras.getCharSequence("android.title") + " / " + n.extras.getCharSequence("android.text"));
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
