package io.github.soundflag.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.widget.Toast;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Tourne en permanence : écoute le serveur, le micro si la personne l'a demandé, et tient l'alerte jusqu'à « J'ai vu ». */
public class EcouteService extends Service {
    static final String VU = "vu", REMONTRER = "remontrer", ESSAI = "essai", ARRETER = "arreter", PAUSE = "pause", REPRENDRE = "reprendre", LIEU = "lieu", REGLER = "regler", RECEVOIR = "recevoir";
    private static final long PAUSE_ECOUTE = 3600_000;
    static final String BIEN = "Synchronisé", SEUL = "Sans serveur";
    /** Micro de ce téléphone : DEBUT, ENTEND, ou le problème. */
    static final String DEBUT = "démarrage", ENTEND = "entend";
    private static final int N_ECOUTE = 1, N_ALERTE = 2, N_COUPE = 3, N_SOURD = 4, N_RAPPEL = 5, N_ARRET = 6, N_DEMANDE = 7, N_ECRAN = 8, N_MAJ = 9, N_VIEILLE = 10, N_BOITIER = 11;
    private static final long COUPURE_LONGUE = 5 * 60_000, SOURD_LONG = 30_000, APRES_ALERTE = 4_000;
    private static final long VIE = 45_000; // le serveur dit un appareil absent après 150 s de silence

    interface Fabrique {
        Micro creer(Context c, Micro.Suivi s);
    }

    static Fabrique fabrique = Micro::new;

    /** Prévient les écrans ouverts. Fil principal seulement. */
    static final List<Runnable> ecrans = new ArrayList<>();
    static List<Message> actives = Collections.emptyList();
    private volatile long finAlerte = -APRES_ALERTE; // les téléphones s'entendent encore un instant après l'arrêt
    static String etat = "Arrêté";
    /** Une ligne par boîtier, vide si aucun. */
    static String boitiers = "";
    /** null si ce téléphone n'écoute pas. */
    static String ici;

    /** Joint par le relais : on regarde souvent si le boîtier est de nouveau là, et on le cherche plus rarement. */
    private static final long RETOUR = 60_000, RECHERCHE_RARE = 600_000;
    private static final long HEURE = 3600_000, PREMIERE = 300_000; // mise à jour : regardée une fois par jour, réessayée toutes les heures
    private static EcouteService enCours;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Memoire memoire;
    private Sirene sirene;
    private NotificationManager notifs;
    private PowerManager.WakeLock eveil;
    private Fil fil;
    private String adresse, jeton;
    private boolean coupe;
    private ConnectivityManager.NetworkCallback reseau, wifi;
    private Recherche recherche;
    private long derniereRecherche = -RECHERCHE_RARE;
    private Micro micro;
    private volatile long dernierTour;
    private volatile String dernierMicro;
    private long numeroLocal;
    private long debutEcoute, dernierRappel;
    private boolean enPause;
    /** Alertes d'ici déjà vues avant que le serveur les ait numérotées. */
    private final Set<Long> vuesIci = new HashSet<>();
    private final ExecutorService vies = Executors.newSingleThreadExecutor(); // un seul à la fois : l'ordre compte

    static void lancer(Context c, String action) {
        lancer(c, action, null);
    }

    static void lancer(Context c, String action, Son son) {
        if (!new Memoire(c).utile()) return;
        c.startForegroundService(new Intent(c, EcouteService.class).setAction(action).putExtra("cle", son == null ? null : son.cle()));
    }

    /** Change la finesse d'un autre appareil. n : le nouveau réglage. alerte, si ce n'est pas 0 : cette alerte était fausse, un cran de plus. */
    static void regler(Context c, long appareil, Son s, int n, long alerte) {
        if (!new Memoire(c).utile()) return;
        c.startForegroundService(new Intent(c, EcouteService.class).setAction(REGLER).putExtra("cle", s.cle()).putExtra("appareil", appareil).putExtra("niveau", n).putExtra("alerte", alerte));
    }

    /** Une notification dit toujours l'état, même quand plus rien ne tourne. */
    /** Depuis Android 14, installer un fichier à la main coupe le plein écran, à chaque mise à jour. */
    static boolean sansPleinEcran(Context c) {
        return Build.VERSION.SDK_INT >= 34 && !c.getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }

    /** Après une mise à jour. Disparaît quand l'autorisation est revenue. */
    static void rappelerPleinEcran(Context c, boolean manque) {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        if (!manque || Build.VERSION.SDK_INT < 34) {
            n.cancel(N_ECRAN);
            return;
        }
        canauxOrdinaires(n);
        String t = "Android l'a coupé pendant la mise à jour. Sans lui, l'alerte peut rester cachée quand le téléphone est verrouillé.";
        n.notify(N_ECRAN, new Notification.Builder(c, voie("rappel", new Memoire(c).lireOption("sonnerie", true))).setSmallIcon(R.drawable.oreille).setContentTitle("SoundFlag : remets le plein écran").setContentText(t)
                .setStyle(new Notification.BigTextStyle().bigText(t)).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + c.getPackageName())), PendingIntent.FLAG_IMMUTABLE)).build());
    }

    /** Annonce une nouvelle version une seule fois, sans bruit. L'accueil la rappelle. */
    static void annoncerMaj(Context c) {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        Memoire m = new Memoire(c);
        String v = MiseAJour.disponible(c, m);
        if (v == null) n.cancel(N_MAJ);
        if (v == null || v.equals(m.lireTexte("maj-annonce"))) return;
        m.texte("maj-annonce", v);
        canal(n, "maj", "Mises à jour", NotificationManager.IMPORTANCE_LOW);
        n.notify(N_MAJ, new Notification.Builder(c, "maj").setSmallIcon(R.drawable.oreille).setContentTitle("SoundFlag : mise à jour " + v)
                .setContentText("Touche pour voir ce qui change.").setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, AccueilActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    }

    /** Décalage horaire que le boîtier connaît : il choisit ses heures avec. */
    private int decalage = decalage();
    private long boitierVu;

    private static int decalage() {
        return java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis());
    }

    /** Ce que le boîtier attend de ce téléphone : l'heure d'été ou d'hiver, et, s'il ne s'installe rien tout seul, qu'on prévienne. */
    void suivreBoitier() {
        if (!memoire.maison() || memoire.jeton() == null) return;
        int ici = decalage();
        long t = SystemClock.elapsedRealtime();
        boolean heure = ici != decalage, maj = memoire.gerant() && (boitierVu == 0 || t - boitierVu >= 24 * HEURE);
        if (!heure && !maj) return;
        String a = memoire.adresse(), j = memoire.jeton();
        new Thread(() -> {
            try {
                if (heure) Serveur.demander(a, j, "GET", "/api/demande", null); // chaque demande dit l'heure d'ici
                String v = maj ? MajBoitier.aInstaller(memoire) : null;
                h.post(() -> {
                    if (enCours != this) return;
                    decalage = ici;
                    if (!maj) return;
                    boitierVu = t;
                    annoncerBoitier(v);
                });
            } catch (IOException | RuntimeException e) {
                // pas de boîtier, ou pas d'internet : on réessaiera dans une heure
            }
        }, "boitier").start();
    }

    /** Une fois par version. v : null s'il n'y a rien à installer à la main. */
    private void annoncerBoitier(String v) {
        if (v == null) notifs.cancel(N_BOITIER);
        if (v == null || v.equals(memoire.lireTexte("boitier-annonce"))) return;
        memoire.texte("boitier-annonce", v);
        canal(notifs, "maj", "Mises à jour", NotificationManager.IMPORTANCE_LOW);
        notifs.notify(N_BOITIER, new Notification.Builder(this, "maj").setSmallIcon(R.drawable.oreille).setContentTitle("Boîtier : mise à jour " + v)
                .setContentText("Touche pour l'installer.").setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 1, new Intent(this, GererActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    }

    private final Runnable chercherMaj = () -> {
        h.postDelayed(this.chercherMaj, HEURE);
        suivreBoitier();
        if (!MiseAJour.aVerifier(memoire)) return;
        new Thread(() -> {
            try {
                MiseAJour.verifier(memoire);
            } catch (IOException | RuntimeException e) {
                return; // pas d'internet : on réessaiera
            }
            h.post(() -> {
                if (enCours != this) return;
                annoncerMaj(this);
                for (Runnable r : new ArrayList<>(ecrans)) r.run();
            });
        }, "mise-a-jour").start();
    };

    static void signalerEtat(Context c) {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        if (enCours != null) n.notify(N_ECOUTE, enCours.notifEcoute());
        if (enCours != null || new Memoire(c).utile()) {
            n.cancel(N_ARRET);
            return;
        }
        canal(n, "ecoute", "État de la connexion", NotificationManager.IMPORTANCE_LOW);
        n.notify(N_ARRET, permanente(c, R.drawable.oreille, "⚠️ SoundFlag : ne te prévient pas", "Ce téléphone n'écoute pas · Pas relié à un serveur", null));
    }

    private static Notification permanente(Context c, int icone, String titre, String texte, Notification.Action bouton) {
        // Depuis Android 14, on peut la balayer : elle revient.
        PendingIntent retour = PendingIntent.getBroadcast(c, 0, new Intent(c, DemarrageReceiver.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent ouvrir = PendingIntent.getActivity(c, 0, new Intent(c, AccueilActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, "ecoute").setSmallIcon(icone).setContentTitle(titre).setContentText(texte)
                .setStyle(new Notification.BigTextStyle().bigText(texte)).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true).setShowWhen(false).setContentIntent(ouvrir).setDeleteIntent(retour)
                .setActions(bouton == null ? new Notification.Action[0] : new Notification.Action[] {bouton}).build();
    }

    @Override
    public void onCreate() {
        enCours = this;
        memoire = new Memoire(this);
        sirene = new Sirene(this, memoire, false);
        sirene.rendreVolume(); // appli coupée en pleine alerte
        notifs = getSystemService(NotificationManager.class);
        notifs.cancel(N_ARRET);
        annoncerMaj(this);
        h.postDelayed(chercherMaj, PREMIERE);
        canal(notifs, "ecoute", "État de la connexion", NotificationManager.IMPORTANCE_LOW);
        canal(notifs, "alerte", "Alertes", NotificationManager.IMPORTANCE_HIGH);
        canauxOrdinaires(notifs);
        // Sans cela, le téléphone en veille ne verrait plus qu'une connexion est morte.
        eveil = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "soundflag:ecoute");
        eveil.acquire();
        etat = "Connexion…";
        actives = memoire.actives();
        reseau = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network n) {
                Fil f = fil;
                if (f != null) f.rebrancher();
            }
        };
        // Le Wi-Fi sans internet n'est pas le réseau principal d'Android, mais il suffit pour joindre le boîtier.
        wifi = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network n) {
                h.post(() -> {
                    derniereRecherche = -RECHERCHE_RARE;
                    Fil f = fil;
                    if (f != null && Maison.est(adresse) && (!BIEN.equals(etat) || Maison.parRelais(adresse))) new Thread(f::rebrancher).start();
                });
            }
        };
        ConnectivityManager reseaux = getSystemService(ConnectivityManager.class);
        Serveur.reseaux = reseaux;
        reseaux.registerDefaultNetworkCallback(reseau);
        reseaux.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), wifi);
    }

    /** Android fixe le bruit d'une notification par son canal : il en faut un avec, et un sans. */
    private static void canauxOrdinaires(NotificationManager n) {
        canal(n, "rappel", "Rappels", NotificationManager.IMPORTANCE_DEFAULT);
        canal(n, "rappel-muet", "Rappels, sans bruit", NotificationManager.IMPORTANCE_DEFAULT);
        canal(n, "info", "Sons moins importants", NotificationManager.IMPORTANCE_DEFAULT);
        canal(n, "info-muet", "Sons moins importants, sans bruit", NotificationManager.IMPORTANCE_DEFAULT);
    }

    private static String voie(String canal, boolean bruit) {
        return bruit ? canal : canal + "-muet";
    }

    private static void canal(NotificationManager notifs, String id, String nom, int importance) {
        NotificationChannel c = new NotificationChannel(id, nom, importance);
        c.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        if (id.equals("alerte")) { // la sirène s'occupe du son et de la vibration
            c.setSound(null, null);
            c.enableVibration(false);
            c.setBypassDnd(true);
        }
        if (id.endsWith("-muet")) {
            c.setSound(null, null);
            c.enableVibration(true);
        }
        notifs.createNotificationChannel(c);
    }

    @Override
    public int onStartCommand(Intent i, int drapeaux, int numero) {
        String action = i == null ? null : i.getAction();
        if (ARRETER.equals(action)) memoire.option("ecoute-ici", false);
        if (PAUSE.equals(action)) memoire.ecouteEnPause(System.currentTimeMillis() + PAUSE_ECOUTE);
        if (ARRETER.equals(action) || REPRENDRE.equals(action)) memoire.ecouteEnPause(0);
        boolean permis = micPermis(this), ouvert = false;
        if (memoire.ecouteVoulue() && permis) try {
            premierPlan(true); // même en pause : sinon Android ne rendrait pas le micro à la fin
            ouvert = memoire.ecouteIci();
        } catch (RuntimeException e) {
            // Android ne rend le micro qu'à une appli que la personne vient d'ouvrir (après un redémarrage, par exemple)
        }
        if (!ouvert && !(permis && memoire.ecouteEnPause() > 0)) premierPlan(false);

        brancher();
        reglerMicro(ouvert, permis);
        if (BIEN.equals(etat)) try {
            montrerBoitiers(memoire.boitiers()); // le choix de « Qui écoute ? » a pu changer
        } catch (JSONException e) {
            // liste illisible : le serveur la renverra
        }
        if (VU.equals(action)) vu();
        else if (LIEU.equals(action)) poster("/api/lieu", new JSONObject(Collections.singletonMap("dehors", !memoire.dehors())), "Pas changé", null);
        else if (ESSAI.equals(action)) essai(i.getStringExtra("cle"));
        else if (REGLER.equals(action)) regler(i);
        else if (RECEVOIR.equals(action)) {
            if (!memoire.recoit() && !actives.isEmpty()) changerActives(new ArrayList<>()); // ici seulement : les autres continuent
            direRecoit();
        }
        if (PAUSE.equals(action)) notifs.cancel(N_RAPPEL);
        suivrePauses.run();
        montrer();
        return START_STICKY;
    }

    static boolean micPermis(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void premierPlan(boolean avecMicro) {
        int genre = Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0;
        if (avecMicro && Build.VERSION.SDK_INT >= 30) genre |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        startForeground(N_ECOUTE, notifEcoute(), genre);
    }

    private void reglerMicro(boolean ouvert, boolean permis) {
        if (!ouvert) {
            arreterMicro();
            changerIci(!memoire.ecouteIci() ? null : permis ? "ouvre l'appli pour reprendre" : "micro non autorisé");
        } else if (micro == null || !ENTEND.equals(ici) && !DEBUT.equals(ici)) {
            arreterMicro();
            changerIci(DEBUT);
            dernierMicro = DEBUT;
            dernierTour = SystemClock.elapsedRealtime();
            Micro[] moi = new Micro[1];
            moi[0] = micro = fabrique.creer(this, new Micro.Suivi() {
                @Override
                public void entendu(Son s) {
                    h.post(() -> {
                        if (micro == moi[0] && memoire.entendIci(s) && EcouteService.this.bruit().laisse(s)) entendre(s, false);
                    });
                }

                @Override
                public void micro(String probleme) {
                    dernierTour = SystemClock.elapsedRealtime();
                    String e = probleme == null ? ENTEND : probleme;
                    if (e.equals(dernierMicro)) return;
                    dernierMicro = e;
                    h.post(() -> {
                        if (micro == moi[0]) changerIci(e);
                    });
                }

                @Override
                public Detecteur.Bruit bruit() {
                    return EcouteService.this.bruit();
                }

                @Override
                public int finesse(Son s) {
                    return memoire.finesse(s);
                }
            });
            new Thread(micro, "micro").start();
        }
        h.removeCallbacks(vivre);
        vivre.run();
    }

    /** Un téléphone ne doit entendre ni sa propre alerte, ni celle des autres, ni leur fin. */
    private Detecteur.Bruit bruit() {
        List<Message> l = actives;
        for (Message m : l) if (m.son == Son.ALARME) return Detecteur.Bruit.AUTRE;
        if (!l.isEmpty()) return Detecteur.Bruit.ALERTE;
        return SystemClock.elapsedRealtime() - finAlerte < APRES_ALERTE ? Detecteur.Bruit.AUTRE : Detecteur.Bruit.AUCUN;
    }

    private void arreterMicro() {
        if (micro != null) micro.arreter();
        micro = null;
    }

    private void changerIci(String e) {
        if (Objects.equals(e, ici)) return;
        ici = e;
        h.removeCallbacks(signalerSourd);
        if (e == null) debutEcoute = 0;
        else if (debutEcoute == 0 && e.equals(ENTEND)) debutEcoute = dernierRappel = SystemClock.elapsedRealtime();
        if (!ENTEND.equals(e)) notifs.cancel(N_RAPPEL);
        if (e == null || e.equals(ENTEND)) notifs.cancel(N_SOURD);
        else if (!e.equals(DEBUT)) h.postDelayed(signalerSourd, SOURD_LONG);
        notifs.notify(N_ECOUTE, notifEcoute());
        h.removeCallbacks(vivre);
        h.post(vivre);
        rafraichir();
    }

    private final Runnable signalerSourd = () -> notifs.notify(N_SOURD, new Notification.Builder(this, voie("info", memoire.lireOption("sonnerie", true))).setSmallIcon(R.drawable.oreille)
            .setContentTitle("⚠️ SoundFlag : ce téléphone n'écoute plus").setContentText("Touche ici pour reprendre l'écoute.")
            .setContentIntent(ouvrir(AccueilActivity.class)).build());

    /** Le micro ne doit jamais rester allumé sans que la personne s'en souvienne. Pas de rappel la nuit, ni pendant une alerte. */
    private void rappeler() {
        long t = SystemClock.elapsedRealtime(), heures = memoire.rappel();
        if (!ENTEND.equals(ici) || heures == 0 || t - dernierRappel < heures * 3_600_000 || memoire.nuit() || !actives.isEmpty()) return;
        dernierRappel = t;
        notifs.notify(N_RAPPEL, new Notification.Builder(this, voie("rappel", memoire.lireOption("sonnerie", true))).setSmallIcon(R.drawable.oreille)
                .setContentTitle("🎤 SoundFlag : toujours à l'écoute").setContentText("Depuis " + (t - debutEcoute) / 3_600_000 + " h. Rien n'est enregistré.")
                .setAutoCancel(true).setContentIntent(ouvrir(OreillesActivity.class))
                .addAction(new Notification.Action.Builder(null, "Pause 1 h", service(PAUSE)).build())
                .addAction(new Notification.Action.Builder(null, "Arrêter l'écoute", service(ARRETER)).build()).build());
    }

    /** Vérifie que le micro avance, et le dit au serveur : les autres comptent sur ce téléphone. */
    private final Runnable vivre = new Runnable() {
        @Override
        public void run() {
            h.removeCallbacks(this); // jamais deux boucles
            if (ENTEND.equals(ici) && SystemClock.elapsedRealtime() - dernierTour > 20_000) {
                dernierMicro = "micro arrêté";
                changerIci(dernierMicro);
                return; // changerIci nous rappelle
            }
            rappeler();
            String a = adresse, j = jeton;
            boolean relaie = memoire.relaie() && ici != null, entend = ENTEND.equals(ici);
            if (j != null && !DEBUT.equals(ici) && (relaie || memoire.lireOption("annonce", false))) {
                memoire.option("annonce", true); // jusqu'à ce que le serveur sache que c'est fini
                JSONObject o = new JSONObject();
                try {
                    o.put("ecoute", relaie).put("micro", entend).put("finesse", memoire.finesses()).put("muet", !memoire.recoit());
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
                vies.execute(() -> {
                    String probleme = Serveur.envoyer(a, j, "/api/vivant", o, null);
                    h.post(() -> {
                        if (probleme == null && !relaie && j.equals(jeton) && !memoire.relaie()) memoire.option("annonce", false);
                    });
                });
            }
            if (ici != null || memoire.lireOption("annonce", false)) h.postDelayed(this, VIE);
        }
    };

    /** Les autres doivent savoir que ce téléphone ne prévient pas. */
    private void direRecoit() {
        memoire.option("annonce", true);
        vivre.run();
        notifs.notify(N_ECOUTE, notifEcoute());
        rafraichir();
    }

    private void brancher() {
        String a = memoire.adresse(), j = memoire.jeton();
        if (!memoire.utile()) {
            stopSelf();
            return;
        }
        if (j == null) {
            if (fil != null) new Thread(fil::arreter).start();
            fil = null;
            adresse = jeton = null;
            boitiers = "";
            actives = memoire.actives();
            surveiller(false);
            changerEtat(SEUL);
            return;
        }
        if (j.equals(jeton)) return;
        if (fil != null) {
            Fil ancien = fil;
            new Thread(ancien::arreter).start();
            actives = memoire.actives();
        }
        adresse = a;
        jeton = j;
        boitiers = "";
        surveiller(true);
        fil = new Fil(a, j, new Fil.Suivi() {
            @Override
            public long depuis() {
                return memoire.depuis();
            }

            @Override
            public void ligne(JSONObject o) {
                h.post(() -> {
                    if (j.equals(jeton)) recevoir(o);
                });
            }

            @Override
            public void etat(String probleme) {
                h.post(() -> {
                    if (!j.equals(jeton)) return;
                    surveiller(probleme != null);
                    if (probleme == null && !BIEN.equals(etat)) memoire.retenirHote();
                    changerEtat(probleme == null ? BIEN : probleme);
                    if (!Maison.parRelais(a)) h.removeCallbacks(revenir);
                    else if (!h.hasCallbacks(revenir)) h.postDelayed(revenir, RETOUR);
                });
            }

            @Override
            public void chercher() {
                h.post(() -> {
                    if (j.equals(jeton)) retrouver(a);
                });
            }
        });
        new Thread(fil, "ecoute").start();
    }

    /** De retour à la maison : on repasse en direct. */
    private final Runnable revenir = () -> {
        String a = adresse, j = jeton;
        Fil f = fil;
        if (f == null || j == null || !Maison.parRelais(a)) return;
        new Thread(() -> {
            if (Maison.estIci(a, j)) f.rebrancher();
            else h.post(() -> {
                if (!j.equals(jeton)) return;
                if (SystemClock.elapsedRealtime() - derniereRecherche > RECHERCHE_RARE) retrouver(a);
                h.removeCallbacks(this.revenir);
                h.postDelayed(this.revenir, RETOUR);
            });
        }, "retour").start();
    };

    /** La box a pu donner une autre adresse au boîtier. Une recherche par minute au plus, et seulement en Wi-Fi. */
    private void retrouver(String a) {
        long t = SystemClock.elapsedRealtime();
        if (!Maison.est(a) || t - derniereRecherche < 60_000 || !Maison.possible()) return;
        derniereRecherche = t;
        String j = jeton;
        if (recherche != null) recherche.arreter();
        recherche = new Recherche(this, 10_000, (hote, annonce) -> {
            if (j == null || annonce != null && !annonce.equals(a) || hote.equals(Maison.hote(a))) return;
            new Thread(() -> {
                if (!Maison.estA(hote, a, j)) return; // lui seul peut ouvrir notre demande
                Maison.hote(a, hote);
                Fil f = fil;
                if (f != null) f.rebrancher();
            }, "recherche").start();
        });
    }

    private void recevoir(JSONObject o) {
        try {
            String type = o.optString("type");
            if ("debut".equals(type)) {
                memoire.depuis(o.getLong("dernier"));
                memoire.option("gerant", o.optBoolean("gerant"));
                if (!memoire.recoit()) direRecoit(); // un boîtier remplacé ne le sait pas
                if (Maison.est(adresse)) {
                    memoire.retenirGeneration();
                    if (!memoire.gerant()) Sauvegarde.oublier(memoire, adresse, jeton);
                }
            }
            else if ("sauvegarde".equals(type)) sauvegarder(o.getString("etat"));
            else if ("appli".equals(type)) appliVoulue(o.getInt("voulue"));
            else if ("relais".equals(type)) memoire.relais(o.isNull("hote") ? null : Maison.verifierRelais(o.getString("hote")));
            else if ("boitiers".equals(type)) montrerBoitiers(o.getJSONArray("liste"));
            else if ("lieu".equals(type)) {
                memoire.lieu(o.getBoolean("dehors"), o.optString("ou"));
                notifs.notify(N_ECOUTE, notifEcoute());
                rafraichir();
            } else if ("demande".equals(type)) demande(o.getString("nom"));
            else if ("finesse".equals(type)) {
                Son s = Son.de(o.optString("cle"));
                String n = o.optString("texte");
                memoire.depuis(o.getLong("id"));
                if (!o.optBoolean("moi") || !Detecteur.connait(s)) return;
                memoire.finesse(s, n.equals("+") ? memoire.finesse(s) + 1 : Integer.parseInt(n));
                vivre.run(); // les autres voient le nouveau réglage
            }
            else {
                Message m = Message.lire(o);
                if (m == null) return;
                if (m.estVu()) {
                    finAlerte = SystemClock.elapsedRealtime(); // même si rien ne sonnait ici, un autre téléphone vient de s'arrêter
                    finir(m.jusqua);
                } else if (m.moi) confirmer(m);
                else alerter(m);
                memoire.depuis(m.id); // seulement après avoir retenu l'alerte
            }
        } catch (JSONException | NumberFormatException e) {
            // message d'une version plus récente du serveur : ignoré
        }
    }

    /** Les réglages du boîtier ont changé : ce téléphone refait sa copie, sans rien demander. Vide : il ne gère plus cette maison. */
    private void sauvegarder(String etat) {
        String a = adresse, j = jeton;
        Sauvegarde s = Sauvegarde.actuelle(memoire);
        if (etat.isEmpty()) Sauvegarde.oublier(memoire, a, j);
        else if (s == null || !s.etat.equals(etat)) new Thread(() -> {
            try {
                Sauvegarde.prendre(memoire, a, j);
            } catch (IOException | RuntimeException e) {
                // le boîtier le redira à la prochaine liaison
            }
        }, "sauvegarde").start();
    }

    /** Le boîtier aura bientôt besoin d'une appli plus récente : sans elle, ce téléphone ne recevrait plus rien. */
    private void appliVoulue(int voulue) {
        boolean avant = MiseAJour.tropAncienne(memoire);
        memoire.minute("appli-voulue", voulue);
        boolean vieille = MiseAJour.tropAncienne(memoire);
        if (!vieille) notifs.cancel(N_VIEILLE);
        else if (!avant) {
            canal(notifs, "vieille", "Appli trop ancienne", NotificationManager.IMPORTANCE_HIGH);
            notifs.notify(N_VIEILLE, new Notification.Builder(this, "vieille").setSmallIcon(R.drawable.oreille).setContentTitle("⚠️ Mets SoundFlag à jour")
                    .setContentText("Bientôt, ce téléphone ne recevra plus les alertes du boîtier.").setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, AccueilActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
        }
        rafraichir();
    }

    /** Un téléphone veut rejoindre le foyer : on accepte sur la page de gestion, ou dans l'appli si ce téléphone gère la maison. */
    private void demande(String nom) {
        boolean maison = Maison.est(adresse);
        if (maison && !memoire.gerant()) return;
        PendingIntent page = maison ? ouvrir(GererActivity.class) : PendingIntent.getActivity(this, 0, new Intent(Intent.ACTION_VIEW, Uri.parse(adresse)), PendingIntent.FLAG_IMMUTABLE);
        notifs.notify(N_DEMANDE, new Notification.Builder(this, voie("info", memoire.lireOption("sonnerie", true))).setSmallIcon(R.drawable.oreille)
                .setContentTitle("📱 SoundFlag : « " + nom + " » demande à rejoindre").setContentText(maison ? "Touche ici pour accepter ou refuser." : "Touche ici pour accepter ou refuser sur la page de gestion.")
                .setAutoCancel(true).setContentIntent(page).build());
    }

    private void montrerBoitiers(JSONArray l) throws JSONException {
        memoire.boitiers(l);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < l.length(); i++) {
            JSONObject b = l.getJSONObject(i);
            if (b.optBoolean("moi") || !memoire.suit(b.optLong("id"))) continue;
            s.append(b.getBoolean("ok") ? "🟢 " : "🔴 ").append(b.getString("nom")).append(b.getBoolean("ok") ? " entend" : " n'entend pas").append('\n');
        }
        String b = s.toString().trim();
        if (!b.equals(boitiers)) {
            boitiers = b;
            notifs.notify(N_ECOUTE, notifEcoute());
        }
        rafraichir();
    }

    private void finir(long jusqua) {
        List<Message> restent = new ArrayList<>();
        for (Message a : actives) if (a.id > jusqua || a.id < 0) restent.add(a); // négatif : pas encore connue du serveur
        if (restent.size() != actives.size()) changerActives(restent);
    }

    /** Un son reconnu par ce téléphone : l'alerte part d'ici tout de suite, puis le serveur la relaie. */
    private void entendre(Son s, boolean essai) {
        for (Message a : actives) if (a.son == s && !a.essai) return; // l'alerte dure déjà
        numeroLocal = Math.min(numeroLocal - 1, -System.currentTimeMillis());
        alerter(Message.locale(numeroLocal, s, essai));
        if (essai || !memoire.relaie() || jeton == null) return;
        JSONObject o = new JSONObject();
        try {
            o.put("cle", s.cle()).put("titre", s.nom);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        poster("/api/alerte", o, "Les autres téléphones n'ont pas été prévenus", null);
    }

    /** Notre alerte revient du serveur avec son numéro : elle a déjà sonné ici. */
    private void confirmer(Message m) {
        Message locale = null;
        for (Message a : memoire.historique()) if (a.id < 0 && a.id > Memoire.ANCIEN && a.son == m.son && !a.essai && Math.abs(a.heure - m.heure) < 600) locale = a; // la plus ancienne
        if (locale == null) return;
        Message n = locale.numerotee(m.id);
        memoire.remplacer(locale, n);
        List<Message> l = new ArrayList<>(actives);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == locale.id) l.set(i, n);
        memoire.actives(l);
        actives = l;
        if (vuesIci.remove(locale.id)) transmettreVu(m.id);
        rafraichir();
    }

    private void alerter(Message m) {
        if (m.appareil != 0 && m.son != Son.ALARME && !memoire.suit(m.appareil)) return;
        if (!memoire.ajouter(m)) return;
        if (!memoire.recoit() || !m.essai && memoire.pause(m.son) > 0) { // dans l'historique seulement
            rafraichir();
            return;
        }
        Son.Mode mode = m.son.mode(memoire.mode(m.son), memoire.nuit() && !memoire.laNuit(m.son));
        boolean insister = !m.loin || m.son == Son.ALARME; // loin du son : une simple notification, sauf l'alarme
        if (mode == Son.Mode.CONTINU && insister && !m.tropVieux(System.currentTimeMillis() / 1000)) {
            List<Message> l = new ArrayList<>(actives);
            l.add(m);
            l.sort((x, y) -> x.son != y.son ? x.son.compareTo(y.son) : Long.compare(y.heure, x.heure));
            changerActives(l);
        } else if (mode != Son.Mode.RIEN) {
            notifs.notify("son", (int) m.id, new Notification.Builder(this, voie("info", memoire.sonne(m.son))).setSmallIcon(R.drawable.oreille)
                    .setContentTitle(m.son.image + " " + m.titre).setContentText(detail(m))
                    .setAutoCancel(true).setContentIntent(ouvrir(AccueilActivity.class))
                    .setActions(!m.corrigeable() ? new Notification.Action[0] : new Notification.Action[] {new Notification.Action.Builder(null, "Fausse alerte ou pause",
                            PendingIntent.getActivity(this, (int) m.id, FausseActivity.pour(this, m), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build()}).build());
        }
        rafraichir();
    }

    /** Une longue coupure est signalée une fois : sinon la personne se croirait protégée. */
    private void surveiller(boolean probleme) {
        if (probleme == coupe) return;
        coupe = probleme;
        h.removeCallbacks(signalerCoupure);
        if (probleme) h.postDelayed(signalerCoupure, COUPURE_LONGUE);
        else notifs.cancel(N_COUPE);
    }

    private final Runnable signalerCoupure = () -> notifs.notify(N_COUPE, new Notification.Builder(this, voie("info", memoire.recoit() && memoire.lireOption("sonnerie", true))).setSmallIcon(R.drawable.oreille)
            .setContentTitle(Maison.est(adresse) ? "⚠️ SoundFlag : " + minuscule(Fil.hors(etat) ? etat : Fil.HORS) : "⚠️ SoundFlag : plus de liaison avec le serveur")
            .setContentText(Maison.est(adresse) ? (memoire.recoit() ? "Les alertes n'arrivent plus ici. " : "") + Fil.conseil(etat) : "Les alertes n'arrivent plus sur ce téléphone.")
            .setContentIntent(ouvrir(AccueilActivity.class)).build());

    private void changerActives(List<Message> l) {
        if (l.isEmpty()) finAlerte = SystemClock.elapsedRealtime();
        memoire.actives(l);
        actives = l;
        montrer();
    }

    /** Met la sirène, la notification et l'écran d'accord avec les alertes en cours. */
    private void montrer() {
        if (actives.isEmpty()) {
            sirene.arreter();
            notifs.cancel(N_ALERTE);
        } else {
            Message m = actives.get(0);
            sirene.demarrer(m.son);
            notifs.notify(N_ALERTE, new Notification.Builder(this, "alerte").setSmallIcon(R.drawable.oreille)
                    .setContentTitle(m.son.image + " " + m.titre).setContentText(detail(m))
                    .setCategory(Notification.CATEGORY_ALARM).setColor(m.son.couleur).setOngoing(true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(ouvrir(AlerteActivity.class)).setFullScreenIntent(ouvrir(AlerteActivity.class), true)
                    .setDeleteIntent(service(REMONTRER)) // balayée par erreur : elle revient
                    .addAction(new Notification.Action.Builder(null, "J'ai vu", service(VU)).build()).build());
        }
        rafraichir();
    }

    private void vu() {
        if (actives.isEmpty()) return;
        long dernier = 0;
        for (Message m : actives) {
            dernier = Math.max(dernier, m.id);
            if (m.id < 0 && !m.essai && memoire.relaie()) vuesIci.add(m.id);
        }
        changerActives(new ArrayList<>());
        if (dernier > 0) transmettreVu(dernier);
    }

    /** Le serveur n'arrête les autres que si ce téléphone est sûrement au même endroit que le son. */
    private void transmettreVu(long jusqua) {
        poster("/api/vu", new JSONObject(Collections.singletonMap("jusqua", jusqua)), "« J'ai vu » pas transmis aux autres", r -> {
            if ("ici".equals(r.optString("portee"))) Toast.makeText(this, "Arrêté sur ce téléphone seulement", Toast.LENGTH_LONG).show();
        });
    }

    private void regler(Intent i) {
        JSONObject o = new JSONObject();
        long alerte = i.getLongExtra("alerte", 0);
        try {
            if (alerte != 0) o.put("alerte", alerte);
            else o.put("appareil", i.getLongExtra("appareil", 0)).put("cle", i.getStringExtra("cle")).put("niveau", i.getIntExtra("niveau", 1));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        poster("/api/finesse", o, "Réglage pas changé", alerte == 0 ? null : r -> {
            for (Message m : memoire.historique()) if (m.id == alerte) memoire.noterFausse(m);
            Toast.makeText(this, FausseActivity.COMPRIS, Toast.LENGTH_LONG).show();
            rafraichir();
        });
    }

    /** Dit les pauses en cours, et leur fin. */
    private final Runnable suivrePauses = new Runnable() {
        @Override
        public void run() {
            h.removeCallbacks(this);
            long fin = Long.MAX_VALUE, ecoute = memoire.ecouteEnPause();
            if (ecoute > 0) fin = ecoute;
            else if (enPause) reglerMicro(memoire.ecouteIci() && micPermis(EcouteService.this), micPermis(EcouteService.this)); // l'heure est passée : on écoute de nouveau
            enPause = ecoute > 0;
            for (Son s : Son.values()) if (memoire.pause(s) > 0) fin = Math.min(fin, memoire.pause(s));
            if (fin < Long.MAX_VALUE) h.postDelayed(this, Math.max(1000, fin - System.currentTimeMillis() + 500));
            notifs.notify(N_ECOUTE, notifEcoute());
            rafraichir();
        }
    };

    /** Passe par le serveur, s'il y en a un, pour vérifier toute la chaîne. */
    private void essai(String cle) {
        if (jeton == null) entendre(Son.de(cle), true);
        else poster("/api/essai", new JSONObject(Collections.singletonMap("cle", cle)), "Essai impossible", null);
    }

    private void poster(String chemin, JSONObject corps, String echec, Consumer<JSONObject> reussi) {
        String a = adresse, j = jeton;
        if (j == null) return;
        new Thread(() -> {
            String probleme = Serveur.envoyer(a, j, chemin, corps, reussi == null ? null : r -> h.post(() -> reussi.accept(r)));
            if (probleme != null) h.post(() -> Toast.makeText(this, echec + " : " + probleme, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void changerEtat(String e) {
        if (e.equals(etat)) return;
        etat = e;
        notifs.notify(N_ECOUTE, notifEcoute());
        rafraichir();
    }

    private static String minuscule(String t) {
        return t.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + t.substring(1);
    }

    private Notification notifEcoute() {
        // « À l'écoute » seulement si quelqu'un entend vraiment.
        String o = oreilles();
        boolean seul = SEUL.equals(etat), entend = o.contains("🟢"), personne = !entend && !DEBUT.equals(ici) && (seul || BIEN.equals(etat));
        String dit = personne ? "personne n'écoute" : seul && entend ? "à l'écoute" : minuscule(etat) + (entend ? " et à l'écoute" : "");
        String titre = (personne || Fil.hors(etat) && !entend ? "⚠️ " : "") + "SoundFlag : " + dit;
        List<String> l = new ArrayList<>();
        String ou = memoire.ou();
        boolean hors = Fil.hors(etat), chezSoi = ou.equals("maison") && !hors;
        if (!memoire.recoit()) l.add("Ce téléphone ne reçoit aucune alerte");
        else if (hors) l.add("Les alertes de la maison n'arrivent pas ici");
        if (chezSoi) l.add("Tu es à la maison");
        if (ou.equals("dehors") && !hors && memoire.recoit()) l.add("Tu es dehors : simple notification, sauf pour l'alarme");
        if (!o.isEmpty()) l.add(o.replaceAll("(🟢|🟡|🔴) ", "").replace("\n", " · "));
        long pause = memoire.ecouteEnPause();
        if (pause > 0) l.add("Écoute en pause jusqu'à " + heure(pause) + ", alarme comprise");
        else if (ici == null) l.add("Ce téléphone n'écoute pas");
        for (String p : memoire.pauses()) l.add("En pause : " + p);
        if (seul) l.add("Pas relié à un serveur");
        else if (personne) l.add(etat);
        return permanente(this, ou.equals("dehors") && !hors ? R.drawable.ic_dehors : chezSoi ? R.drawable.ic_maison : R.drawable.oreille, titre, String.join(" · ", l),
                pause == 0 ? null : new Notification.Action.Builder(null, "Reprendre l'écoute", service(REPRENDRE)).build());
    }

    /** Une ligne par appareil qui écoute : ce téléphone, puis les autres si le serveur répond. */
    static String oreilles() {
        String moi = ici == null ? "" : ENTEND.equals(ici) ? "🟢 Ce téléphone entend" : DEBUT.equals(ici) ? "🟡 Ce téléphone démarre" : "🔴 Ce téléphone : " + ici;
        String autres = BIEN.equals(etat) ? boitiers : "";
        return moi + (moi.isEmpty() || autres.isEmpty() ? "" : "\n") + autres;
    }

    private PendingIntent ouvrir(Class<?> ecran) {
        return PendingIntent.getActivity(this, 0, new Intent(this, ecran).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent service(String action) {
        return PendingIntent.getForegroundService(this, 0, new Intent(this, EcouteService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    static String detail(Message m) {
        return m.origine().isEmpty() ? "À " + heure(m) : m.origine() + " à " + heure(m);
    }

    static String heure(Message m) {
        return heure(m.heure * 1000);
    }

    static String heure(long t) {
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(t));
    }

    private static void rafraichir() {
        for (Runnable r : new ArrayList<>(ecrans)) r.run();
    }

    @Override
    public void onDestroy() {
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(reseau);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(wifi);
        if (recherche != null) recherche.arreter();
        if (fil != null) {
            Fil f = fil;
            new Thread(f::arreter).start();
        }
        jeton = null;
        arreterMicro();
        ici = null;
        actives = Collections.emptyList(); // gardées dans Memoire, relues au prochain démarrage
        vies.shutdown();
        h.removeCallbacksAndMessages(null);
        sirene.arreter();
        eveil.release();
        etat = "Arrêté";
        boitiers = "";
        enCours = null;
        signalerEtat(this);
        rafraichir();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
