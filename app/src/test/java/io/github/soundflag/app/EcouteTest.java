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

    /** Les numéros et les seuils sont ceux du boîtier, vérifiés dans le fichier du modèle. */
    @Test
    public void sonsDuModele() throws Exception {
        List<String> noms;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile("src/main/assets/yamnet.tflite")) {
            noms = new String(z.getInputStream(z.getEntry("yamnet_label_list.txt")).readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
        assertEquals(Detecteur.NOTES, noms.size());
        assertEquals("Beep, bleep / Buzzer / Alarm clock", noms.get(475) + " / " + noms.get(392) + " / " + noms.get(389));
        StringBuilder l = new StringBuilder();
        for (Son s : Son.values()) if (Detecteur.connait(s)) {
            float[] r = Detecteur.reglage(s);
            l.append(s.cle()).append(' ').append(r[0]);
            for (int i = 1; i < r.length; i++) l.append(" | ").append(noms.get((int) r[i]));
            l.append('\n');
        }
        assertEquals("alarme 0.3 | Smoke detector, smoke alarm | Fire alarm | Alarm | Siren | Civil defense siren\nsonnette 0.3 | Doorbell | Ding-dong\n"
                + "porte 0.3 | Knock\nbebe 0.3 | Baby cry, infant cry\nverre 0.4 | Shatter\ntelephone 0.4 | Telephone | Telephone bell ringing | Ringtone\nchien 0.5 | Dog | Bark\n", l.toString());
    }

    @Test
    public void detecteur() {
        Detecteur d = new Detecteur();
        short[] bloc = new short[Detecteur.PAS];
        java.util.Arrays.fill(bloc, (short) 16384);
        float[] f = d.glisser(bloc);
        assertEquals("0.0 0.5 0.5", f[Detecteur.FENETRE - Detecteur.PAS - 1] + " " + f[Detecteur.FENETRE - Detecteur.PAS] + " " + f[Detecteur.FENETRE - 1]);
        d.glisser(new short[Detecteur.PAS]);
        assertEquals("l'ancien bloc a glissé", "0.5 0.5 0.0", f[0] + " " + f[Detecteur.FENETRE - Detecteur.PAS - 1] + " " + f[Detecteur.FENETRE - 1]);
        float[] n = new float[Detecteur.NOTES];
        n[349] = .29f;
        assertEquals(List.of(), d.choisir(n, Detecteur.Bruit.AUCUN, 0));
        n[350] = n[353] = n[391] = .31f;
        assertEquals("le téléphone ne doit pas s'entendre", List.of(), d.choisir(n, Detecteur.Bruit.AUTRE, 0));
        assertEquals("pendant une alerte, une alarme isolée ne suffit pas", List.of(), d.choisir(n, Detecteur.Bruit.ALERTE, 0));
        for (int t = 11_000; t < 17_000; t += 500) assertEquals("la première est trop vieille, et la suite trop courte", List.of(), d.choisir(n, Detecteur.Bruit.ALERTE, t));
        assertEquals("elle insiste", List.of(Son.ALARME), d.choisir(n, Detecteur.Bruit.ALERTE, 17_000));
        assertEquals(List.of(Son.SONNETTE, Son.PORTE), d.choisir(n, Detecteur.Bruit.AUCUN, 20_999));
        for (int t = 21_500; t < 27_000; t += 500) assertEquals(List.of(), d.choisir(n, Detecteur.Bruit.AUCUN, t));
        assertEquals(List.of(Son.ALARME), d.choisir(n, Detecteur.Bruit.AUCUN, 27_000));
    }

    /** Instant (secondes) où l'alarme part, -1 si jamais. Une analyse toutes les 0,5 s. */
    private static double alarme(int finesse, float[] alarme, float[] bip, float reveil, int tours) {
        Detecteur d = new Detecteur(s -> finesse);
        for (int i = 0; i < alarme.length * tours; i++) {
            float[] n = new float[Detecteur.NOTES];
            n[382] = alarme[i % alarme.length];
            n[475] = bip == null ? 0 : bip[i % bip.length];
            n[389] = reveil;
            if (!d.choisir(n, Detecteur.Bruit.AUCUN, i * 500L).isEmpty()) return i / 2.;
        }
        return -1;
    }

    /** Notes relevées avec le vrai modèle, sur un enregistrement de micro-ondes et sur des bips de détecteur. */
    @Test
    public void microOndesOuDetecteur() {
        float[] four = {0, .5f, .2f, 0, 0, 0, .1f, .5f, .6f, .5f, .7f, .4f, .5f, 0, 0, 0};
        assertEquals("micro-ondes", -1, alarme(Detecteur.NORMAL, four, null, 0, 1), 0);
        assertEquals("ne rien rater : comme avant", .5, alarme(0, four, null, 0, 1), 0);
        float[] fumee = {.5f, .6f, .5f, .4f, .5f, .3f, 0, 0};
        int[] attendu = {0, 6, 10, 16, 20};
        for (int f = 0; f <= Detecteur.STRICT; f++) assertEquals("un détecteur finit toujours par prévenir", attendu[f], alarme(f, fumee, null, 0, 20), 0);
        assertEquals("réveil", 12, alarme(Detecteur.NORMAL, fumee, null, .9f, 20), 0);
        assertEquals("réveil, jamais écarté", 30, alarme(Detecteur.STRICT, fumee, null, .9f, 20), 0);
        // Bips rapides : le modèle dit surtout « bip », et rarement « alarme ».
        float[] rare = {0, 0, 0, .33f, .1f, .33f, .1f, .15f, .15f, .2f, .1f, .2f}, bip = {.6f, .4f, .3f, .5f};
        assertEquals(6, alarme(Detecteur.NORMAL, rare, bip, 0, 20), 0);
    }

    @Test
    public void finesse() {
        int[] f = {Detecteur.STRICT};
        Detecteur d = new Detecteur(s -> f[0]);
        float[] n = new float[Detecteur.NOTES];
        n[349] = .5f;
        assertEquals(List.of(), d.choisir(n, Detecteur.Bruit.AUCUN, 0));
        f[0] = Detecteur.NORMAL; // changé pendant l'écoute
        assertEquals(List.of(Son.SONNETTE), d.choisir(n, Detecteur.Bruit.AUCUN, 500));
        f[0] = 3;
        n[349] = 0;
        n[20] = .9f;
        assertEquals("un bébé pleure plus d'une fois", List.of(), d.choisir(n, Detecteur.Bruit.AUCUN, 1000));
        assertEquals(List.of(), d.choisir(n, Detecteur.Bruit.AUCUN, 1500));
        assertEquals(List.of(Son.BEBE), d.choisir(n, Detecteur.Bruit.AUCUN, 2000));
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
        assertNull(Serveur.envoyer(a, "j", "/api/vu", new org.json.JSONObject("{\"jusqua\":60}"), null));
        assertEquals("/api/vuBearer j{\"jusqua\":60}", envois.poll());
        s.close();
    }
}
