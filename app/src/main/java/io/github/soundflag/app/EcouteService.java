package io.github.soundflag.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Tourne en permanence : écoute le serveur et tient l'alerte jusqu'à « J'ai vu ». */
public class EcouteService extends Service {
    static final String VU = "vu", REMONTRER = "remontrer", ESSAI = "essai";
    static final String BIEN = "Synchronisé";
    private static final int N_ECOUTE = 1, N_ALERTE = 2, N_COUPE = 3;
    private static final long COUPURE_LONGUE = 5 * 60_000;

    /** Prévient les écrans ouverts. Fil principal seulement. */
    static final List<Runnable> ecrans = new ArrayList<>();
    static List<Message> actives = Collections.emptyList();
    static String etat = "Arrêté";
    /** Une ligne par boîtier, vide si aucun. */
    static String boitiers = "";

    private final Handler h = new Handler(Looper.getMainLooper());
    private Memoire memoire;
    private Sirene sirene;
    private NotificationManager notifs;
    private PowerManager.WakeLock eveil;
    private Fil fil;
    private String adresse, jeton;
    private boolean coupe;
    private ConnectivityManager.NetworkCallback reseau;

    static void lancer(Context c, String action) {
        lancer(c, action, null);
    }

    static void lancer(Context c, String action, Son son) {
        if (new Memoire(c).jeton() == null) return;
        c.startForegroundService(new Intent(c, EcouteService.class).setAction(action).putExtra("cle", son == null ? null : son.cle()));
    }

    @Override
    public void onCreate() {
        memoire = new Memoire(this);
        sirene = new Sirene(this, memoire);
        notifs = getSystemService(NotificationManager.class);
        canal("ecoute", "État de la connexion", NotificationManager.IMPORTANCE_LOW);
        canal("alerte", "Alertes", NotificationManager.IMPORTANCE_HIGH);
        canal("info", "Sons moins importants", NotificationManager.IMPORTANCE_DEFAULT);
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
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(reseau);
    }

    private void canal(String id, String nom, int importance) {
        NotificationChannel c = new NotificationChannel(id, nom, importance);
        c.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        if (id.equals("alerte")) { // la sirène s'occupe du son et de la vibration
            c.setSound(null, null);
            c.enableVibration(false);
            c.setBypassDnd(true);
        }
        notifs.createNotificationChannel(c);
    }

    @Override
    public int onStartCommand(Intent i, int drapeaux, int numero) {
        Notification n = notifEcoute();
        if (Build.VERSION.SDK_INT >= 34) startForeground(N_ECOUTE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(N_ECOUTE, n);

        brancher();
        String action = i == null ? null : i.getAction();
        if (VU.equals(action)) vu();
        else if (ESSAI.equals(action)) essai(i.getStringExtra("cle"));
        montrer();
        return START_STICKY;
    }

    private void brancher() {
        String a = memoire.adresse(), j = memoire.jeton();
        if (j == null) {
            stopSelf();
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
                    changerEtat(probleme == null ? BIEN : probleme);
                });
            }
        });
        new Thread(fil, "ecoute").start();
    }

    private void recevoir(JSONObject o) {
        try {
            String type = o.optString("type");
            if ("debut".equals(type)) memoire.depuis(o.getLong("dernier"));
            else if ("boitiers".equals(type)) montrerBoitiers(o.getJSONArray("liste"));
            else {
                Message m = Message.lire(o);
                if (m == null) return;
                if (m.estVu()) finir(m.jusqua);
                else alerter(m);
                memoire.depuis(m.id); // seulement après avoir retenu l'alerte
            }
        } catch (JSONException e) {
            // message d'une version plus récente du serveur : ignoré
        }
    }

    private void montrerBoitiers(JSONArray l) throws JSONException {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < l.length(); i++) {
            JSONObject b = l.getJSONObject(i);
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
        for (Message a : actives) if (a.id > jusqua) restent.add(a);
        if (restent.size() != actives.size()) changerActives(restent);
    }

    private void alerter(Message m) {
        if (!memoire.ajouter(m)) return;
        Son.Mode mode = m.son.mode(memoire.mode(m.son), memoire.nuit() && !memoire.laNuit(m.son));
        if (mode == Son.Mode.CONTINU && !m.tropVieux(System.currentTimeMillis() / 1000)) {
            List<Message> l = new ArrayList<>(actives);
            l.add(m);
            l.sort((x, y) -> x.son != y.son ? x.son.compareTo(y.son) : Long.compare(y.id, x.id));
            changerActives(l);
        } else if (mode != Son.Mode.RIEN) {
            notifs.notify("son", (int) m.id, new Notification.Builder(this, "info").setSmallIcon(R.drawable.cloche)
                    .setContentTitle(m.son.image + " " + m.titre).setContentText(detail(m))
                    .setAutoCancel(true).setContentIntent(ouvrir(AccueilActivity.class)).build());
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

    private final Runnable signalerCoupure = () -> notifs.notify(N_COUPE, new Notification.Builder(this, "info").setSmallIcon(R.drawable.cloche)
            .setContentTitle("⚠️ Plus de liaison avec le serveur").setContentText("Les alertes n'arrivent plus sur ce téléphone.")
            .setContentIntent(ouvrir(AccueilActivity.class)).build());

    private void changerActives(List<Message> l) {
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
            notifs.notify(N_ALERTE, new Notification.Builder(this, "alerte").setSmallIcon(R.drawable.cloche)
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
        for (Message m : actives) dernier = Math.max(dernier, m.id);
        changerActives(new ArrayList<>());
        poster("/api/vu", "jusqua", dernier, "« J'ai vu » pas transmis aux autres");
    }

    /** Passe par le serveur, pour vérifier toute la chaîne. */
    private void essai(String cle) {
        poster("/api/essai", "cle", cle, "Essai impossible");
    }

    private void poster(String chemin, String nom, Object valeur, String echec) {
        String a = adresse, j = jeton;
        if (j == null) return;
        JSONObject corps = new JSONObject(Collections.singletonMap(nom, valeur));
        new Thread(() -> {
            String probleme = Serveur.envoyer(a, j, chemin, corps);
            if (probleme != null) h.post(() -> Toast.makeText(this, echec + " : " + probleme, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void changerEtat(String e) {
        if (e.equals(etat)) return;
        etat = e;
        notifs.notify(N_ECOUTE, notifEcoute());
        rafraichir();
    }

    private Notification notifEcoute() {
        // « À l'écoute » seulement si un boîtier entend vraiment.
        boolean relie = BIEN.equals(etat), entend = relie && boitiers.contains("🟢");
        String qui = !relie ? null : boitiers.isEmpty() ? "Aucun boîtier n'écoute" : boitiers.replace("🟢 ", "").replace("🔴 ", "").replace("\n", " · ");
        return new Notification.Builder(this, "ecoute").setSmallIcon(R.drawable.cloche).setContentTitle(entend ? etat + " et à l'écoute" : etat).setContentText(qui)
                .setOngoing(true).setShowWhen(false).setContentIntent(ouvrir(AccueilActivity.class)).build();
    }

    private PendingIntent ouvrir(Class<?> ecran) {
        return PendingIntent.getActivity(this, 0, new Intent(this, ecran).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent service(String action) {
        return PendingIntent.getForegroundService(this, 0, new Intent(this, EcouteService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    static String detail(Message m) {
        return (m.essai ? "Essai de " : "") + m.de + " à " + heure(m);
    }

    static String heure(Message m) {
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(m.heure * 1000));
    }

    private static void rafraichir() {
        for (Runnable r : new ArrayList<>(ecrans)) r.run();
    }

    @Override
    public void onDestroy() {
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(reseau);
        if (fil != null) {
            Fil f = fil;
            new Thread(f::arreter).start();
        }
        jeton = null;
        h.removeCallbacksAndMessages(null);
        sirene.arreter();
        eveil.release();
        etat = "Arrêté";
        boitiers = "";
        rafraichir();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
