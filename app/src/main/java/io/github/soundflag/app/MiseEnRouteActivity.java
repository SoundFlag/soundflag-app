package io.github.soundflag.app;

import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PatternMatcher;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Mise en route d'un boîtier neuf : ce téléphone rejoint le Wi-Fi « SoundFlag-XXXX » du boîtier, devient celui qui le gère,
 * et lui donne le Wi-Fi de la maison. Tout est chiffré, mot de passe compris, et rien n'est gardé ici.
 * Avec NOM : un boîtier de plus pour la maison déjà reliée. Il ne devient pas celui de ce téléphone, il prévient le premier.
 */
public class MiseEnRouteActivity extends Ecran {
    static final String NOM = "nom";
    private static final int ATTENTE = 60_000;
    /** Le boîtier essaie 45 s, puis rouvre son Wi-Fi. */
    static long duree = 90_000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout etape;
    private ConnectivityManager reseaux;
    private ConnectivityManager.NetworkCallback lien;
    private Recherche recherche;
    private String adresse, choisi = "";
    private int tour;
    /** Proposer une sauvegarde : une fois, pas à chaque « Actualiser ». */
    private boolean propose;
    /** Nom du boîtier à ajouter, ou null. */
    private String nouveau;
    /** Pour parler à un secondaire : son jeton, ou son empreinte prise dans la sauvegarde. null : le boîtier de ce téléphone. */
    private String secret;
    private long numero;
    private boolean pose, sansPrincipal;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Serveur.reseaux = reseaux = getSystemService(ConnectivityManager.class);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        nouveau = getIntent().getStringExtra(NOM);
        entete(nouveau == null ? "Mettre en route" : "Ajouter « " + nouveau + " »", true);
        etape = colonne();
        page.addView(etape);
        debut(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (recherche != null) recherche.arreter();
        quitter();
        if (isFinishing() && numero != 0 && !pose) { // abandonné : le boîtier principal ne l'attend plus
            String a = memoire.adresse(), j = memoire.jeton();
            long n = numero;
            new Thread(() -> {
                try {
                    Serveur.demander(a, j, "POST", "/api/maison/retirer", new JSONObject().put("id", n));
                } catch (IOException | JSONException | RuntimeException e) {
                    // il l'oubliera tout seul au bout d'un jour
                }
            }).start();
        }
    }

    private String secret() {
        return secret != null ? secret : memoire.jeton();
    }

    /** Le principal donne au nouveau boîtier de quoi lui parler. Avant de rejoindre le Wi-Fi « SoundFlag » : après, on ne le joint plus. */
    private void preparer(Runnable suite) {
        if (nouveau == null || secret != null) {
            suite.run();
            return;
        }
        nouvelle("Un instant…", null);
        travailler(() -> {
            JSONObject o = Serveur.demander(memoire.adresse(), memoire.jeton(), "POST", "/api/maison/boitier", new JSONObject().put("nom", nouveau));
            numero = o.getLong("id");
            secret = o.getString("jeton");
            return suite;
        }, this::debut);
    }

    private void nouvelle(String titre, String detail) {
        tour++;
        h.removeCallbacksAndMessages(null);
        if (recherche != null) recherche.arreter();
        etape.removeAllViews();
        etape.addView(texte(titre, 22, R.color.encre, true));
        if (detail != null) etape.addView(texte(detail, 17, R.color.encre, false), large(8));
    }

    private void debut(String probleme) {
        nouvelle(probleme == null ? "1. Branche le boîtier" : probleme, "Branche-le au courant et attends 2 minutes. Puis touche le bouton : Android te montrera « SoundFlag ». Choisis-le.");
        etape.addView(pilule("Trouver le boîtier", R.color.marque, R.color.surMarque, 18, () -> preparer(this::rejoindre)), large(14));
        if (nouveau != null) etape.addView(pilule("Il est déjà sur mon Wi-Fi", R.color.creux, R.color.encre, 17, () -> preparer(this::dejaLa)), large(8));
        etape.addView(note("Rien n'apparaît ? Approche-toi du boîtier, et vérifie que le Wi-Fi et la localisation du téléphone sont allumés."), large(10));
    }

    private void rejoindre() {
        quitter();
        nouvelle("Recherche du boîtier…", "Accepte la connexion quand Android te le demande.");
        NetworkRequest r = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(new WifiNetworkSpecifier.Builder().setSsidPattern(new PatternMatcher("SoundFlag-", PatternMatcher.PATTERN_PREFIX)).build()).build();
        lien = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network n) {
                if (lien != this || Maison.reseauPortail != null) return;
                Maison.reseauPortail = n;
                connecte();
            }

            @Override
            public void onUnavailable() {
                if (lien == this) debut("Boîtier pas trouvé");
            }

            @Override
            public void onLost(Network n) {
                if (lien != this || !n.equals(Maison.reseauPortail)) return;
                quitter();
                debut("Liaison coupée");
            }
        };
        try {
            reseaux.requestNetwork(r, lien, h, ATTENTE);
        } catch (RuntimeException e) {
            lien = null;
            debut("Ce téléphone refuse la connexion");
        }
    }

    /** Rend au téléphone son Wi-Fi habituel. */
    private void quitter() {
        ConnectivityManager.NetworkCallback l = lien;
        lien = null;
        Maison.reseauPortail = null;
        if (l != null) reseaux.unregisterNetworkCallback(l);
    }

    private interface Travail {
        Runnable faire() throws IOException, JSONException;
    }

    /** Travaille hors de l'écran, puis montre la suite, sauf si on est passé à autre chose. */
    private void travailler(Travail t, java.util.function.Consumer<String> echec) {
        int moi = tour;
        new Thread(() -> {
            Runnable suite;
            try {
                suite = t.faire();
            } catch (Serveur.Refus e) {
                suite = () -> echec.accept(e.getMessage());
            } catch (IOException | JSONException | RuntimeException e) {
                suite = () -> echec.accept("Le boîtier n'a pas répondu");
            }
            Runnable s = suite;
            h.post(() -> {
                if (moi == tour && !isDestroyed()) s.run();
            });
        }).start();
    }

    /** Un boîtier neuf, déjà sur le Wi-Fi de la maison. */
    private void dejaLa() {
        nouvelle("Recherche du boîtier…", null);
        int moi = tour;
        recherche = new Recherche(this, 15_000, (x, a) -> dejaLa(x));
        h.postDelayed(() -> {
            if (moi == tour) debut("Pas de boîtier neuf sur ce Wi-Fi");
        }, 20_000);
    }

    void dejaLa(String hote) {
        int moi = tour;
        new Thread(() -> {
            try {
                if (!seconder(hote).isEmpty()) return;
            } catch (IOException | RuntimeException e) {
                return; // pas celui-là
            }
            h.post(() -> {
                if (moi != tour || isDestroyed()) return;
                adresse = Maison.SECOND;
                choisi = "ton Wi-Fi";
                attendre();
                essayer(hote);
            });
        }).start();
    }

    /** Fait du boîtier neuf à cet hôte un secondaire. Vide si c'est fait, ou si ça l'était déjà ; sinon, son état. */
    private synchronized String seconder(String hote) throws IOException {
        if (Maison.estA(hote, Maison.SECOND, secret)) return "";
        if (pose) return "pris";
        Maison.Trouve t;
        try {
            t = Maison.saluer(hote);
        } catch (Maison.Muet e) {
            return "pris";
        }
        if (!t.etat.equals("neuf")) return t.etat;
        try {
            Maison.seconder(t, memoire.adresse(), memoire.jeton(), secret);
        } catch (Serveur.Refus e) {
            throw e;
        } catch (IOException e) { // réponse perdue en route ?
            if (!Maison.estA(hote, Maison.SECOND, secret)) throw e;
        }
        pose = true;
        return "";
    }

    private Runnable pasLui(String etat) {
        return () -> {
            quitter();
            debut(etat.equals("attente") ? "Débranche le boîtier, puis rebranche-le" : "Ce boîtier est géré par un autre téléphone");
        };
    }

    /** Sur le Wi-Fi du boîtier. */
    void connecte() {
        nouvelle("Connexion au boîtier…", null);
        String nom = memoire.nom();
        travailler(() -> {
            String a = memoire.adresse();
            if (nouveau != null) {
                String etat = seconder(Maison.portail);
                if (!etat.isEmpty()) return pasLui(etat);
                Maison.hote(Maison.SECOND, Maison.portail);
                adresse = Maison.SECOND;
                propose = true;
            } else if (secret != null && Maison.estA(Maison.portail, Maison.SECOND, secret)) {
                Maison.hote(Maison.SECOND, Maison.portail);
            } else if (Maison.est(a) && memoire.jeton() != null && Maison.estA(Maison.portail, a, memoire.jeton())) {
                Maison.hote(a, Maison.portail);
                adresse = a;
                secret = null;
            } else {
                Maison.Trouve t;
                try {
                    t = Maison.saluer(Maison.portail);
                } catch (Maison.Muet e) {
                    t = null;
                }
                Sauvegarde.Second s = t == null ? Sauvegarde.second(memoire, Maison.portail) : null;
                if (s != null) { // un secondaire de la maison, qui a perdu son Wi-Fi
                    secret = s.secret;
                    adresse = Maison.SECOND;
                    Maison.hote(adresse, Maison.portail);
                    propose = true;
                } else {
                    if (t == null || !t.etat.equals("neuf")) return pasLui(t == null ? "pris" : t.etat);
                    memoire.relier(t.adresse, Maison.reclamer(t, nom));
                    adresse = t.adresse;
                    secret = null;
                }
            }
            if (!propose) return () -> {
                propose = true;
                Sauvegarde.proposer(this, this::connecte);
            };
            JSONObject o = Serveur.demander(adresse, secret(), "GET", "/api/maison/wifi", null);
            return () -> choix(o.optJSONArray("liste"), o.isNull("erreur") ? null : o.optString("erreur"));
        }, e -> {
            quitter();
            debut(e);
        });
    }

    private void choix(JSONArray liste, String probleme) {
        nouvelle("2. Choisis ton Wi-Fi", "Le même que celui de tes téléphones.");
        if (probleme != null) etape.addView(texte("⚠️ " + probleme, 17, R.color.encre, true), large(8));
        for (int i = 0; liste != null && i < liste.length(); i++) {
            JSONObject w = liste.optJSONObject(i);
            String nom = w.optString("nom"), genre = w.optString("genre");
            if (genre.equals("entreprise") || genre.equals("wep")) continue;
            etape.addView(pilule(nom, R.color.carte, R.color.encre, 17, () -> motDePasse(nom, genre, liste)), large(8));
        }
        etape.addView(pilule("Autre Wi-Fi", R.color.creux, R.color.encre, 17, () -> motDePasse(null, "wpa", liste)), large(8));
        etape.addView(pilule("Actualiser", R.color.creux, R.color.encre, 17, this::connecte), large(8));
        etape.addView(note("Le boîtier ne voit que les Wi-Fi en 2,4 GHz. Évite le Wi-Fi « invité »."), large(10));
    }

    private void motDePasse(String nom, String genre, JSONArray liste) {
        nouvelle(nom == null ? "3. Ton Wi-Fi" : "3. " + nom, null);
        LinearLayout c = colonne();
        c.setBackground(forme(this, getColor(R.color.carte), 22));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        etape.addView(c, large(10));
        EditText n = nom == null ? champ(c, "Nom du Wi-Fi", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) : null;
        EditText m = genre.equals("ouvert") ? null : champ(c, "Mot de passe du Wi-Fi", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (m != null) c.addView(note("Il est souvent écrit sur la box. Il part chiffré vers le boîtier, et nulle part ailleurs."));
        else c.addView(note("Ce Wi-Fi n'a pas de mot de passe."));
        etape.addView(pilule("Relier le boîtier", R.color.marque, R.color.surMarque, 18, () -> {
            String ssid = nom != null ? nom : n.getText().toString(), cle = m == null ? "" : m.getText().toString();
            if (ssid.isEmpty()) n.setError("Nom du Wi-Fi");
            else if (m != null && nom != null && cle.length() < 8) m.setError("Au moins 8 caractères");
            else envoyer(ssid, cle, () -> motDePasse(nom, genre, liste));
        }), large(12));
        etape.addView(pilule("Choisir un autre Wi-Fi", R.color.creux, R.color.encre, 17, () -> choix(liste, null)), large(8));
    }

    private void envoyer(String ssid, String cle, Runnable revenir) {
        nouvelle("Envoi…", null);
        choisi = ssid;
        travailler(() -> {
            Serveur.demander(adresse, secret(), "POST", "/api/maison/wifi", new JSONObject().put("nom", ssid).put("cle", cle));
            return () -> {
                quitter();
                attendre();
            };
        }, e -> {
            revenir.run();
            etape.addView(texte("⚠️ " + e, 17, R.color.encre, true), large(10));
        });
    }

    /** Le boîtier change de Wi-Fi : on le cherche sur celui de la maison. */
    private void attendre() {
        nouvelle("Le boîtier rejoint « " + choisi + " »…", "Cela peut prendre une minute et demie. Garde ce téléphone sur ce Wi-Fi.");
        int moi = tour;
        long fin = android.os.SystemClock.elapsedRealtime() + duree;
        Runnable chercher = new Runnable() {
            @Override
            public void run() {
                if (moi != tour) return;
                if (android.os.SystemClock.elapsedRealtime() > fin) {
                    perdu();
                    return;
                }
                if (recherche != null) recherche.arreter();
                recherche = new Recherche(MiseEnRouteActivity.this, 9_000, (x, a) -> essayer(x));
                h.postDelayed(this, 10_000);
            }
        };
        h.postDelayed(chercher, 3000);
    }

    /** Un boîtier répond sur le Wi-Fi de la maison : est-ce bien le nôtre ? Seul lui peut déchiffrer la demande. */
    void essayer(String hote) {
        int moi = tour;
        new Thread(() -> {
            try {
                if (hote.equals(Maison.portail) || !Maison.estA(hote, adresse, secret())) return;
                Maison.hote(adresse, hote);
                JSONObject o = Serveur.demander(adresse, secret(), "GET", "/api/maison", null);
                if (nouveau != null && !o.optBoolean("relie")) { // il lui faut quelques secondes pour trouver le principal
                    sansPrincipal = true;
                    h.postDelayed(() -> {
                        if (moi == tour) essayer(hote);
                    }, 2000);
                    return;
                }
            } catch (IOException | RuntimeException e) {
                return; // on cherche encore
            }
            h.post(() -> {
                if (moi != tour || isDestroyed()) return;
                if (secret != null) {
                    nouvelle("✅ C'est prêt", nouveau == null ? "Ce boîtier est sur ton Wi-Fi, et prévient de nouveau la maison." : "« " + nouveau + " » fait partie de la maison. Quand il entend un son, tous les téléphones sont prévenus.");
                    etape.addView(pilule("Terminer", R.color.marque, R.color.surMarque, 18, this::finish), large(14));
                    return;
                }
                memoire.retenirHote();
                nouvelle("✅ C'est prêt", "Le boîtier est sur ton Wi-Fi. Avec un micro, il écoute la maison. Sans micro, il relie les téléphones : choisis lequel écoute dans « Qui écoute ? ».");
                etape.addView(pilule("Continuer", R.color.marque, R.color.surMarque, 18, () -> MicroBoitier.proposer(this, () -> Creneau.proposer(this, this::commencer))), large(14));
            });
        }).start();
    }

    private void perdu() {
        if (sansPrincipal) {
            sansPrincipal = false;
            nouvelle("Il ne trouve pas le boîtier principal", "« " + nouveau + " » est bien sur ton Wi-Fi. Vérifie que le boîtier principal est allumé, et sur le même Wi-Fi. Évite le Wi-Fi « invité ».");
            etape.addView(pilule("Chercher encore", R.color.marque, R.color.surMarque, 18, this::attendre), large(14));
            return;
        }
        nouvelle("Le boîtier n'est pas sur ce Wi-Fi", "Ce téléphone est-il bien sur « " + choisi + " » ? Sinon, change de Wi-Fi et cherche encore. Si oui, le mot de passe était peut-être faux : recommence.");
        etape.addView(pilule("Recommencer", R.color.marque, R.color.surMarque, 18, this::rejoindre), large(14));
        etape.addView(pilule("Chercher encore", R.color.creux, R.color.encre, 17, this::attendre), large(8));
    }
}
