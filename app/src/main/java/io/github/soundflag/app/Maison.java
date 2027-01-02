package io.github.soundflag.app;

import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Mode « Maison seule » : le boîtier est sur le même Wi-Fi, sans internet ni compte. Tout est chiffré avec un secret
 * que seuls ce téléphone et le boîtier connaissent. Même écriture que serveur/coffre.go.
 * L'adresse retenue, « maison://numéro », ne change jamais ; l'hôte (http://192.168…) peut changer.
 * Hors de la maison, si un relais est réglé, les mêmes messages fermés passent par lui : il ne peut pas les lire.
 */
final class Maison {
    private static final String DEBUT = "maison://";
    private static final Map<String, String> HOTES = new ConcurrentHashMap<>(), RELAIS = new ConcurrentHashMap<>(), SESSIONS = new ConcurrentHashMap<>();
    /** Combien de fois cette maison a été remise sur un boîtier : un ancien, rebranché, en sait moins et ne trompe pas. */
    private static final Map<String, Long> GENERATIONS = new ConcurrentHashMap<>();
    /** Boîtiers joints en ce moment par le relais, pas en direct. */
    private static final java.util.Set<String> LOIN = ConcurrentHashMap.newKeySet();
    private static final SecureRandom HASARD = new SecureRandom();

    /** Adresse du boîtier sur son propre Wi-Fi, pendant la mise en route. Modifiée par les essais. */
    static String portail = "http://10.42.0.1:8080";
    /** Ce Wi-Fi-là, tant que l'écran de mise en route le tient ouvert. */
    static volatile Network reseauPortail;

    private Maison() {}

    static boolean est(String adresse) {
        return adresse != null && adresse.startsWith(DEBUT);
    }

    /** null si ce n'est pas le numéro d'un boîtier. */
    static String adresse(String id) {
        return id != null && id.matches("[0-9a-f]{16}") ? DEBUT + id : null;
    }

    static String nom(String adresse) {
        return "SoundFlag-" + adresse.substring(DEBUT.length(), DEBUT.length() + 4).toUpperCase(java.util.Locale.ROOT);
    }

    /** Un boîtier secondaire, le temps d'une mise en route : on ne connaît pas toujours son numéro, son secret suffit. */
    static final String SECOND = DEBUT + "0000000000000000";

    /** « # » : l'empreinte elle-même, lue dans une sauvegarde. Un jeton n'en contient jamais. */
    private static String h(String secret) throws GeneralSecurityException {
        return secret.startsWith("#") ? secret.substring(1) : hexa(sha(secret.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] cle(String h, String quoi) throws GeneralSecurityException {
        Mac k = Mac.getInstance("HmacSHA256");
        k.init(new SecretKeySpec(h.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return k.doFinal(quoi.getBytes(StandardCharsets.UTF_8));
    }

    /** Ouvre la sauvegarde que ce téléphone a gardée, avec le jeton qu'il avait alors. */
    static JSONObject ouvrirSauvegarde(String secret, String m) throws IOException {
        try {
            return new JSONObject(desceller(cle(h(secret), "soundflag sauvegarde 1"), "sauvegarde", m));
        } catch (GeneralSecurityException | JSONException | IllegalArgumentException e) {
            throw new IOException("Sauvegarde illisible", e);
        }
    }

    static String hote(String adresse) {
        return HOTES.get(adresse);
    }

    static void hote(String adresse, String hote) {
        HOTES.put(adresse, hote);
    }

    /** relais : null pour ne plus s'en servir. */
    static void relais(String adresse, String relais) {
        if (relais != null) RELAIS.put(adresse, relais);
        else {
            RELAIS.remove(adresse);
            LOIN.remove(adresse);
        }
    }

    static String relais(String adresse) {
        return RELAIS.get(adresse);
    }

    static boolean parRelais(String adresse) {
        return adresse != null && LOIN.contains(adresse);
    }

    static long generation(String adresse, String secret) {
        return GENERATIONS.getOrDefault(adresse + " " + secret, 0L);
    }

    /** Elle ne fait que monter. */
    static void generation(String adresse, String secret, long g) {
        if (g > 0) GENERATIONS.merge(adresse + " " + secret, g, Math::max);
    }

    /** Ce que le boîtier garde d'un secret. */
    static String empreinte(String secret) {
        try {
            return h(secret);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** « https://relais.exemple.org/b/… », ou null si ce n'en est pas un. */
    static String verifierRelais(String s) {
        int i = s == null ? -1 : s.indexOf("/b/");
        return i > 0 && s.substring(i).matches("/b/[0-9a-f]{32}") && s.substring(0, i).equals(Adresse.verifier(s.substring(0, i))) ? s : null;
    }

    /** Le boîtier répond-il en direct ? Lui seul peut ouvrir la demande et fermer la réponse : un autre appareil à la même adresse ne trompe pas. */
    static boolean estIci(String adresse, String secret) {
        return estA(hote(adresse), adresse, secret);
    }

    /** Ce boîtier-là est-il à cet hôte ? */
    static boolean estA(String hote, String adresse, String secret) {
        Flux f = new Flux(adresse, secret, "GET /api/rien", new JSONObject(), 6000);
        try {
            f.essayer(hote, false);
            return f.reponse != null;
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            f.fermer();
        }
    }

    /** « 192.168.1.20:8080 » devient une adresse complète, ou null si ce n'est pas dans la maison. */
    static String verifierHote(String saisie) {
        String s = saisie == null ? "" : saisie.trim();
        return s.contains("://") && !s.startsWith("http://") ? null : Adresse.verifier(s.startsWith("http://") ? s : "http://" + s);
    }

    // --- Réseau

    /** Passe par le Wi-Fi même si Android lui préfère la 4G parce qu'il n'a pas internet. */
    private static HttpURLConnection ouvrir(String hote, String chemin, int silence) throws IOException {
        return ouvrir(hote, chemin, silence, false);
    }

    private static HttpURLConnection ouvrir(String hote, String chemin, int silence, boolean loin) throws IOException {
        if (hote == null) throw new IOException("Boîtier pas encore trouvé");
        URL u = new URL(hote + chemin);
        Network p = reseauPortail, n = p != null && hote.equals(portail) ? p : loin || u.getHost().startsWith("127.") ? null : wifi();
        HttpURLConnection c = (HttpURLConnection) (n == null ? u.openConnection() : n.openConnection(u));
        c.setInstanceFollowRedirects(false);
        // Sinon Android garde chaque connexion ouverte sans la resservir, et le boîtier bloque un téléphone à 32.
        c.setRequestProperty("Connection", "close");
        c.setConnectTimeout(loin ? 10_000 : 5000);
        c.setReadTimeout(silence);
        c.setRequestProperty("User-Agent", "soundflag-app");
        return c;
    }

    /** null : laisser Android choisir (VPN, par exemple). Sans aucun réseau local, inutile d'essayer. */
    private static Network wifi() throws IOException {
        ConnectivityManager r = Serveur.reseaux;
        if (r == null) return null;
        for (Network n : r.getAllNetworks()) {
            NetworkCapabilities c = r.getNetworkCapabilities(n);
            if (c == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
            try (Socket essai = new Socket()) {
                n.bindSocket(essai);
                return n;
            } catch (IOException e) {
                return null; // un VPN impose son chemin
            }
        }
        NetworkCapabilities a = r.getNetworkCapabilities(r.getActiveNetwork());
        if (a == null || a.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !a.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) throw new IOException("Pas de Wi-Fi");
        return null;
    }

    /** Y a-t-il un réseau par lequel le boîtier pourrait répondre ? */
    static boolean possible() {
        try {
            wifi();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String lire(HttpURLConnection c, int code) throws IOException {
        InputStream i = code == 200 ? c.getInputStream() : c.getErrorStream();
        if (i == null) return "";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n; o.size() < 200_000 && (n = i.read(b)) > 0; ) o.write(b, 0, n);
        return o.toString("UTF-8");
    }

    /** Demande en clair : seulement pour faire connaissance. */
    private static JSONObject simple(String hote, String methode, String chemin, JSONObject corps) throws IOException {
        HttpURLConnection c = ouvrir(hote, chemin, 8000);
        try {
            c.setRequestMethod(methode);
            if (corps != null) {
                c.setDoOutput(true);
                c.getOutputStream().write(corps.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            JSONObject r;
            try {
                r = new JSONObject(lire(c, code));
            } catch (JSONException e) {
                throw new Serveur.Refus(code, "Ce n'est pas un boîtier SoundFlag");
            }
            if (code != 200) throw new Serveur.Refus(code, r.optString("erreur", "Erreur du boîtier (" + code + ")"));
            return r;
        } finally {
            c.disconnect();
        }
    }

    /** Un boîtier trouvé : son adresse durable et s'il attend un premier téléphone. */
    static final class Trouve {
        final String adresse, hote, etat;

        Trouve(String adresse, String hote, String etat) {
            this.adresse = adresse;
            this.hote = hote;
            this.etat = etat;
        }
    }

    /** Il y a quelque chose à cette adresse, mais ça raccroche sans un mot : c'est ce que fait un boîtier déjà relié, face à un téléphone qu'il ne connaît pas. */
    static final class Muet extends IOException {
        Muet(IOException e) {
            super("Il ne répond pas à ce téléphone", e);
        }
    }

    /** Seul un boîtier qui attend son premier téléphone se présente. Muet s'il en a déjà un. */
    static Trouve saluer(String hote) throws IOException {
        JSONObject r;
        try {
            r = simple(hote, "GET", "/maison", null);
        } catch (Serveur.Refus | java.net.SocketTimeoutException | java.net.ConnectException | java.net.NoRouteToHostException | java.net.UnknownHostException e) {
            throw e;
        } catch (IOException e) {
            if (!possible()) throw e;
            throw new Muet(e);
        }
        String a = adresse(r.optString("id"));
        if (a == null) throw new Serveur.Refus(200, "Ce n'est pas un boîtier SoundFlag");
        return new Trouve(a, hote, r.optString("etat"));
    }

    /** Premier téléphone d'un boîtier neuf. Renvoie le jeton. Le secret n'est jamais envoyé : chacun le calcule de son côté. */
    static String reclamer(Trouve t, String nom) throws IOException {
        try {
            return reclamer(t, "/api/nom", new JSONObject().put("nom", nom));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Un boîtier neuf devient un secondaire de la maison « adresse » : il prévient son boîtier principal, avec le jeton que celui-ci a donné. */
    static void seconder(Trouve t, String adresse, String secret, String jeton) throws IOException {
        String x = hote(adresse) == null ? "" : hote(adresse).replaceFirst("^http://", "");
        try {
            reclamer(t, "/api/second", new JSONObject().put("id", adresse.substring(DEBUT.length())).put("hote", x.matches("[0-9.]+:[0-9]+") ? x : "").put("jeton", jeton).put("g", generation(adresse, secret)));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String reclamer(Trouve t, String entree, JSONObject corps) throws IOException {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair k = g.generateKeyPair();
            ECPublicKey moi = (ECPublicKey) k.getPublic();
            byte[] p = new byte[65];
            p[0] = 4;
            poser(moi.getW().getAffineX(), p, 1);
            poser(moi.getW().getAffineY(), p, 33);
            JSONObject r = simple(t.hote, "POST", "/premier", new JSONObject().put("p", base64(p)));
            byte[] q = Base64.getDecoder().decode(r.getString("p"));
            if (q.length != 65 || q[0] != 4) throw new IOException("Réponse illisible");
            ECPoint point = new ECPoint(new BigInteger(1, Arrays.copyOfRange(q, 1, 33)), new BigInteger(1, Arrays.copyOfRange(q, 33, 65)));
            KeyAgreement a = KeyAgreement.getInstance("ECDH");
            a.init(k.getPrivate());
            a.doPhase(KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, moi.getParams())), true); // refuse un point hors de la courbe
            byte[] cle = sha("soundflag premier 1".getBytes(StandardCharsets.UTF_8), a.generateSecret(), p, q);
            String jeton = desceller(cle, "jeton", r.getString("m"));
            hote(t.adresse, t.hote);
            Serveur.demander(t.adresse, jeton, "POST", entree, corps); // c'est cet appel qui nous fait entrer
            return jeton;
        } catch (GeneralSecurityException | JSONException | IllegalArgumentException e) {
            throw new IOException("Réponse illisible", e);
        }
    }

    private static void poser(BigInteger n, byte[] ou, int debut) {
        byte[] b = n.toByteArray();
        int l = Math.min(b.length, 32);
        System.arraycopy(b, b.length - l, ou, debut + 32 - l, l);
    }

    // --- Chiffrement

    private static byte[] sha(byte[]... morceaux) throws GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        for (byte[] m : morceaux) d.update(m);
        return d.digest();
    }

    private static String hexa(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    private static String base64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    private static String sceller(byte[] cle, String lien, String texte) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        HASARD.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cle, "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD(lien.getBytes(StandardCharsets.UTF_8));
        byte[] m = c.doFinal(texte.getBytes(StandardCharsets.UTF_8)), tout = Arrays.copyOf(iv, 12 + m.length);
        System.arraycopy(m, 0, tout, 12, m.length);
        return base64(tout);
    }

    private static String desceller(byte[] cle, String lien, String m) throws GeneralSecurityException {
        byte[] b = Base64.getDecoder().decode(m);
        if (b.length < 28) throw new GeneralSecurityException("trop court");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cle, "AES"), new GCMParameterSpec(128, b, 0, 12));
        c.updateAAD(lien.getBytes(StandardCharsets.UTF_8));
        return new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
    }

    /** Une demande fermée, et de quoi ouvrir sa réponse. */
    private static final class Lettre {
        final byte[] cle;
        final String corps, iv;
        int lignes;

        Lettre(String adresse, String secret, String quoi, JSONObject c) throws GeneralSecurityException, JSONException {
            String h = h(secret), n = hexa(sha(("numero:" + h).getBytes(StandardCharsets.UTF_8))).substring(0, 16);
            cle = cle(h, "soundflag coffre 1");
            String s = SESSIONS.get(adresse);
            String m = sceller(cle, "demande:" + n, new JSONObject().put("s", s == null ? "" : s).put("q", quoi).put("c", c).put("r", Serveur.reseau())
                    .put("v", BuildConfig.VERSION_CODE).put("g", generation(adresse, secret)).put("h", java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000).toString());
            iv = m.substring(0, 16);
            corps = new JSONObject().put("a", n).put("m", m).toString();
        }

        /** La réponse, ou null si la session avait changé : il faut recommencer. */
        JSONObject ouvrir(String adresse, String t) throws GeneralSecurityException, JSONException {
            JSONObject o = new JSONObject(desceller(cle, "reponse:" + iv, new JSONObject(t).getString("m")));
            if (!o.has("s")) return o;
            SESSIONS.put(adresse, o.getString("s"));
            return null;
        }

        String ligne(String t) throws IOException {
            try {
                return desceller(cle, "fil:" + iv + ":" + lignes++, t);
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                throw new IOException("Message illisible", e);
            }
        }
    }

    /** Le relais répond, mais le boîtier n'y est pas relié. */
    static final class BoitierMuet extends IOException {
        BoitierMuet() { super("Le relais ne joint pas le boîtier"); }
    }

    /** Ni le boîtier en direct, ni le relais. */
    static final class RelaisMuet extends IOException {
        RelaisMuet(IOException e) { super("Le relais ne répond pas", e); }
    }

    /** Une connexion au boîtier, qu'un autre fil peut couper. */
    static final class Flux implements Serveur.Flux {
        private final String adresse, secret, quoi;
        private final JSONObject corps;
        private final int silence;
        private volatile HttpURLConnection c;
        private volatile boolean ferme;
        private boolean direct;
        private Lettre lettre;
        private BufferedReader lignes;
        JSONObject reponse;

        Flux(String adresse, String secret, String quoi, JSONObject corps, int silence) {
            this.adresse = adresse;
            this.secret = secret;
            this.quoi = quoi;
            this.corps = corps;
            this.silence = silence;
        }

        /** En direct d'abord. Le fil choisit le chemin ; les autres demandes le suivent, et prennent l'autre s'il ne marche pas. */
        @Override
        public int code() throws IOException {
            String relais = relais(adresse);
            if (relais == null || direct) return essayer(hote(adresse), false);
            if (quoi.startsWith("GET /api/fil")) {
                boolean loin = !estIci(adresse, secret);
                int code = essayer(loin ? relais : hote(adresse), loin);
                if (code == 200 && loin) LOIN.add(adresse);
                else if (code == 200) LOIN.remove(adresse);
                return code;
            }
            boolean loin = parRelais(adresse);
            int refus = 0;
            IOException panne = null;
            for (int i = 0; i < 2; i++, loin = !loin) {
                try {
                    int code = essayer(loin ? relais : hote(adresse), loin);
                    if (reponse != null) return code; // c'est bien le boîtier qui a répondu
                    if (code == 401) refus++;
                } catch (IOException e) {
                    if (ferme) throw e;
                    panne = e;
                }
            }
            if (refus == 2) return 401;
            throw panne != null ? panne : new IOException("Boîtier injoignable");
        }

        private int essayer(String hote, boolean loin) throws IOException {
            try {
                for (int essai = 0; essai < 3; essai++) {
                    lettre = new Lettre(adresse, secret, quoi, corps);
                    HttpURLConnection k = c = ouvrir(hote, "/coffre", silence, loin);
                    if (ferme) throw new IOException("Arrêté");
                    k.setRequestMethod("POST");
                    k.setDoOutput(true);
                    int code;
                    try {
                        k.getOutputStream().write(lettre.corps.getBytes(StandardCharsets.UTF_8));
                        code = k.getResponseCode();
                    } catch (IOException e) {
                        throw loin && !ferme ? new RelaisMuet(e) : e;
                    }
                    if (loin && code >= 500) { // un tunnel sans relais derrière répond aussi, mais par une page web
                        String t = k.getContentType();
                        throw t != null && t.startsWith("application/json") ? new BoitierMuet() : new RelaisMuet(null);
                    }
                    if (code != 200) return code;
                    if (k.getContentType() != null && k.getContentType().startsWith("text/plain")) {
                        lignes = new BufferedReader(new InputStreamReader(k.getInputStream(), StandardCharsets.UTF_8));
                        return 200;
                    }
                    JSONObject r = lettre.ouvrir(adresse, lire(k, 200));
                    k.disconnect();
                    if (r == null) continue;
                    suivre(r);
                    reponse = r.optJSONObject("o");
                    return r.getInt("code");
                }
                throw new IOException("Session refusée");
            } catch (GeneralSecurityException | JSONException | IllegalArgumentException e) {
                throw new IOException("Réponse illisible", e);
            }
        }

        @Override
        public String ligne() throws IOException {
            String l = lignes == null ? null : lignes.readLine();
            if (l == null) return null;
            l = lettre.ligne(l);
            if (lettre.lignes == 1) try {
                suivre(new JSONObject(l));
            } catch (JSONException e) {
                throw new IOException("Message illisible", e);
            }
            return l;
        }

        /** Un boîtier remplacé, puis rebranché : ce n'est plus lui qu'il faut écouter. */
        private void suivre(JSONObject o) throws IOException {
            long g = o.optLong("g");
            if (g < generation(adresse, secret)) throw new IOException("Ancien boîtier");
            generation(adresse, secret, g);
        }

        @Override
        public void fermer() {
            ferme = true;
            HttpURLConnection k = c;
            if (k != null) k.disconnect();
        }
    }

    static JSONObject demander(String adresse, String secret, String methode, String chemin, JSONObject corps) throws IOException {
        return demander(adresse, secret, methode, chemin, corps, false);
    }

    /** direct : jamais par le relais, qui refuse les gros messages. */
    static JSONObject demander(String adresse, String secret, String methode, String chemin, JSONObject corps, boolean direct) throws IOException {
        Flux f = new Flux(adresse, secret, methode + " " + chemin, corps == null ? new JSONObject() : corps, 15_000);
        f.direct = direct;
        try {
            int code = f.code();
            if (code == 200 && f.reponse != null) return f.reponse;
            String e = f.reponse == null ? "" : f.reponse.optString("erreur");
            throw new Serveur.Refus(code, !e.isEmpty() ? e : code == 401 ? "Ce téléphone n'est plus relié à ce boîtier" : "Erreur du boîtier (" + code + ")");
        } finally {
            f.fermer();
        }
    }
}
