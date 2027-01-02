package io.github.soundflag.app;

import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

/** Reste branché sur le serveur et se rebranche tout seul. */
final class Fil implements Runnable {
    interface Suivi {
        /** Numéro du dernier message reçu, ou -1 la première fois. */
        long depuis();

        void ligne(JSONObject o);

        /** probleme : null si tout va bien. */
        void etat(String probleme);

        /** Boîtier de la maison injoignable : il a peut-être changé d'adresse. */
        default void chercher() {}
    }

    static final String RETIRE = "Ce téléphone a été retiré";
    static final String HORS = "Pas relié à la maison";
    /** Avec un relais, on sait d'où vient la panne. */
    static final String BOITIER = "Le boîtier ne répond pas", RELAIS = "Le relais ne répond pas", INTERNET = "Pas d'internet sur ce téléphone";
    /** Le serveur donne un signe de vie toutes les 30 s, sauf s'il annonce plus court (« vie », en secondes). */
    private static final int SILENCE_MAX = 75_000;
    private static final long[] ATTENTES = {1000, 3000, 10_000, 30_000};

    private final String adresse, jeton;
    private final Suivi suivi;
    private volatile boolean arrete;
    private volatile Serveur.Flux connexion;
    private final Object reveil = new Object();
    private boolean secoue;
    private int silence = SILENCE_MAX;

    Fil(String adresse, String jeton, Suivi suivi) {
        this.adresse = adresse;
        this.jeton = jeton;
        this.suivi = suivi;
    }

    @Override
    public void run() {
        int echecs = 0;
        while (!arrete) {
            String probleme = "Connexion coupée";
            boolean regle = false;
            try {
                Serveur.Flux c = Serveur.fil(adresse, jeton, suivi.depuis(), silence);
                connexion = c;
                int code = c.code();
                if (code == 200) {
                    for (String ligne; !arrete && (ligne = c.ligne()) != null; ) {
                        JSONObject o = lire(ligne);
                        if (o == null) continue; // une ligne illisible ne coupe pas l'écoute
                        echecs = 0;
                        suivi.etat(null);
                        suivi.ligne(o);
                        int s = "debut".equals(o.optString("type")) ? silence(o.optInt("vie")) : silence;
                        if (s != silence) { // le délai ne change qu'à l'ouverture : on se rebranche, sans rien signaler
                            silence = s;
                            regle = true;
                            break;
                        }
                    }
                } else if (code == 401) {
                    probleme = RETIRE;
                    echecs = ATTENTES.length;
                } else {
                    probleme = "Erreur du serveur (" + code + ")";
                }
            } catch (IOException | RuntimeException e) { // une coupure en plein échange ne doit jamais arrêter l’écoute
                probleme = e instanceof Maison.BoitierMuet ? BOITIER : !(e instanceof Maison.RelaisMuet) ? "Serveur injoignable" : Serveur.internet() ? RELAIS : INTERNET;
                suivi.chercher();
            } finally {
                Serveur.Flux c = connexion;
                if (c != null) c.fermer();
            }
            if (arrete) return;
            if (regle) continue;
            suivi.etat(!Maison.est(adresse) || probleme.equals(RETIRE) || hors(probleme) ? probleme : HORS);
            attendre(ATTENTES[Math.min(echecs++, ATTENTES.length - 1)]);
        }
    }

    /** La maison n'est pas jointe, quelle que soit la raison. */
    static boolean hors(String etat) {
        return HORS.equals(etat) || BOITIER.equals(etat) || RELAIS.equals(etat) || INTERNET.equals(etat);
    }

    /** Quoi vérifier. */
    static String conseil(String etat) {
        return BOITIER.equals(etat) ? "Vérifie qu'il est branché, et qu'internet marche à la maison."
                : RELAIS.equals(etat) ? "Il sert hors de la maison. À la maison, vérifie le Wi-Fi et le boîtier."
                : INTERNET.equals(etat) ? "Vérifie son Wi-Fi ou ses données mobiles."
                : "À la maison, vérifie le Wi-Fi et le boîtier.";
    }

    /** Deux signes de vie manqués, et un peu de marge. */
    static int silence(int vie) {
        return vie > 0 && vie < 30 ? vie * 2000 + 5000 : SILENCE_MAX;
    }

    private static JSONObject lire(String ligne) {
        try {
            return new JSONObject(ligne);
        } catch (JSONException e) {
            return null;
        }
    }

    private void attendre(long ms) {
        synchronized (reveil) {
            try {
                if (!secoue) reveil.wait(ms);
            } catch (InterruptedException e) {
                arrete = true;
            }
            secoue = false;
        }
    }

    /** Le réseau vient de changer : se rebrancher tout de suite. Ne pas appeler depuis le fil principal. */
    void rebrancher() {
        synchronized (reveil) {
            secoue = true;
            reveil.notifyAll();
        }
        Serveur.Flux c = connexion;
        if (c != null) c.fermer();
    }

    void arreter() {
        arrete = true;
        rebrancher();
    }
}
