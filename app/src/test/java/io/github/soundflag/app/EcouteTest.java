package io.github.soundflag.app;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.*;
import org.junit.*;

public class EcouteTest {
    private static String alerte(long id, long heure, String cle) {
        return "{\"id\":" + id + ",\"type\":\"alerte\",\"heure\":" + heure + ",\"de\":\"Salon\",\"appareil\":null,\"cle\":\"" + cle
                + "\",\"titre\":\"Titre\",\"texte\":null,\"jusqua\":null}\n";
    }

    @Test
    public void message() throws Exception {
        assertNull(Message.lire("{\"type\":\"vie\"}"));
        Message m = Message.lire(alerte(4, 1000, "sonnette"));
        assertEquals(Son.SONNETTE, m.son);
        assertFalse(m.essai);
        assertFalse(m.tropVieux(1060));
        assertTrue("une vieille alerte ne sonne plus sans fin", m.tropVieux(1000 + 3600));
        assertEquals(Son.AUTRE, Message.lire(alerte(5, 1, "nouveau-son")).son);
        Message copie = Message.lire(m.toString());
        assertEquals("4 Titre Salon", copie.id + " " + copie.titre + " " + copie.de);
        Message vu = Message.lire("{\"id\":9,\"type\":\"vu\",\"heure\":2,\"de\":\"x\",\"titre\":null,\"jusqua\":8}");
        assertTrue(vu.estVu());
        assertEquals(8, vu.jusqua);
    }

    @Test
    public void modes() {
        assertEquals("l'alarme ne se coupe jamais", Son.Mode.CONTINU, Son.ALARME.mode(Son.Mode.RIEN, true));
        assertEquals(Son.Mode.CONTINU, Son.BEBE.mode(Son.Mode.CONTINU, false));
        assertEquals(Son.Mode.RIEN, Son.SONNETTE.mode(Son.Mode.CONTINU, true));
        assertEquals(Son.Mode.SIMPLE, Son.CHIEN.mode(Son.Mode.SIMPLE, false));
        int d = 22 * 60, f = 7 * 60;
        assertTrue(Son.dansLaNuit(23 * 60, d, f) && Son.dansLaNuit(0, d, f) && Son.dansLaNuit(d, d, f));
        assertFalse(Son.dansLaNuit(f, d, f) || Son.dansLaNuit(12 * 60, d, f) || Son.dansLaNuit(60, 60, 60));
    }

    @Test
    public void adresse() {
        assertEquals("https://ex.org", Adresse.verifier(" ex.org/ "));
        assertEquals("http://192.168.1.5:3015", Adresse.verifier("http://192.168.1.5:3015"));
        assertEquals("http://boitier.local", Adresse.verifier("http://boitier.local"));
        for (String faux : new String[] {"", "http://ex.org", "http://10.evil.org", "http://192.168.1.5.evil.org", "ftp://ex.org", "https://ex.org/a", "https://a@ex.org", "ex.org?x=1", "un deux"})
            assertNull(faux, Adresse.verifier(faux));
    }

    /** Coupure, erreur du serveur, puis retour : rien n'est perdu et l'état suit. */
    @Test(timeout = 20000)
    public void seRebranche() throws Exception {
        BlockingQueue<String> demandes = new LinkedBlockingQueue<>(), recus = new LinkedBlockingQueue<>(), etats = new LinkedBlockingQueue<>();
        BlockingQueue<String> envois = new LinkedBlockingQueue<>();
        String[] reponses = {null, "pas du json\n" + alerte(50, 1, "sonnette"), alerte(60, 1, "alarme")};
        ServerSocket s = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread serveur = new Thread(() -> {
            for (int n = 0; ; ) {
                try (Socket c = s.accept()) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    String demande = r.readLine(), jeton = "";
                    int taille = 0;
                    for (String l; !(l = r.readLine()).isEmpty(); ) {
                        if (l.toLowerCase().startsWith("content-length:")) taille = Integer.parseInt(l.substring(15).trim());
                        if (l.toLowerCase().startsWith("authorization:")) jeton = l.substring(14).trim();
                    }
                    char[] corps = new char[taille];
                    for (int i = 0; i < taille; i++) corps[i] = (char) r.read();
                    String reponse = "";
                    if (demande.startsWith("POST")) {
                        envois.add(demande.split(" ")[1] + jeton + new String(corps));
                        reponse = "{}";
                    }
                    else {
                        demandes.add(demande.split(" ")[1] + " " + jeton);
                        reponse = n < reponses.length ? reponses[n++] : "";
                    }
                    c.getOutputStream().write(((reponse == null ? "HTTP/1.1 503 Non" : "HTTP/1.1 200 OK") + "\r\nConnection: close\r\n\r\n"
                            + (reponse == null ? "" : reponse)).getBytes(StandardCharsets.UTF_8));
                } catch (java.io.IOException e) {
                    if (s.isClosed()) return;
                }
            }
        });
        serveur.setDaemon(true);
        serveur.start();
        String a = "http://127.0.0.1:" + s.getLocalPort();
        long[] depuis = {-1};
        Fil f = new Fil(a, "j", new Fil.Suivi() {
            public long depuis() { return depuis[0]; }
            public void ligne(org.json.JSONObject o) { depuis[0] = o.optLong("id"); recus.add(o.optString("cle")); }
            public void etat(String p) { etats.add(p == null ? "ok" : p); }
        });
        Thread t = new Thread(f);
        t.start();
        assertEquals("sonnette", recus.poll(10, TimeUnit.SECONDS));
        assertEquals("alarme", recus.poll(10, TimeUnit.SECONDS));
        f.arreter();
        t.join(5000);
        assertFalse(t.isAlive());
        assertEquals(List.of("/api/fil Bearer j", "/api/fil Bearer j", "/api/fil?depuis=50 Bearer j"), List.of(demandes.take(), demandes.take(), demandes.take()));
        assertEquals("Erreur du serveur (503)", etats.poll());
        assertEquals("ok", etats.poll());
        assertNull(Serveur.envoyer(a, "j", "/api/vu", new org.json.JSONObject("{\"jusqua\":60}")));
        assertEquals("/api/vuBearer j{\"jusqua\":60}", envois.poll());
        s.close();
    }
}
