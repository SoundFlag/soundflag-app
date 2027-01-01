package io.github.soundflag.app;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import java.net.Inet4Address;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.function.BiConsumer;

/** Cherche les boîtiers sur le Wi-Fi, comme on cherche une imprimante. À utiliser depuis le fil principal. */
final class Recherche {
    private final NsdManager annuaire;
    private final BiConsumer<String, String> trouve;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Queue<NsdServiceInfo> attente = new ArrayDeque<>();
    private boolean occupe, finie;
    private final NsdManager.DiscoveryListener ecoute = new NsdManager.DiscoveryListener() {
        @Override
        public void onServiceFound(NsdServiceInfo s) {
            h.post(() -> {
                attente.add(s);
                suivant();
            });
        }

        @Override
        public void onStartDiscoveryFailed(String genre, int erreur) {
            finie = true;
        }

        @Override
        public void onStopDiscoveryFailed(String genre, int erreur) {}

        @Override
        public void onDiscoveryStarted(String genre) {}

        @Override
        public void onDiscoveryStopped(String genre) {}

        @Override
        public void onServiceLost(NsdServiceInfo s) {}
    };

    /** « trouve » reçoit un hôte, par exemple http://192.168.1.20:8080, et l'adresse durable annoncée, ou null. Rien ne prouve encore que c'est vrai. */
    Recherche(Context c, long duree, BiConsumer<String, String> trouve) {
        annuaire = c.getSystemService(NsdManager.class);
        this.trouve = trouve;
        if (annuaire == null) return;
        try {
            annuaire.discoverServices("_soundflag._tcp", NsdManager.PROTOCOL_DNS_SD, ecoute);
            h.postDelayed(this::arreter, duree);
        } catch (RuntimeException e) {
            finie = true; // trop de recherches en même temps : la suivante marchera
        }
    }

    /** Android n'en lit qu'un à la fois. */
    private void suivant() {
        NsdServiceInfo s = occupe || finie ? null : attente.poll();
        if (s == null) return;
        occupe = true;
        annuaire.resolveService(s, new NsdManager.ResolveListener() {
            @Override
            public void onResolveFailed(NsdServiceInfo i, int erreur) {
                h.post(() -> fini(null));
            }

            @Override
            public void onServiceResolved(NsdServiceInfo i) {
                h.post(() -> fini(i));
            }
        });
    }

    private void fini(NsdServiceInfo i) {
        occupe = false;
        if (i != null && !finie && i.getHost() instanceof Inet4Address) {
            String hote = Maison.verifierHote(i.getHost().getHostAddress() + ":" + i.getPort());
            byte[] id = i.getAttributes().get("id");
            if (hote != null) trouve.accept(hote, id == null ? null : Maison.adresse(new String(id, java.nio.charset.StandardCharsets.US_ASCII)));
        }
        suivant();
    }

    void arreter() {
        if (finie || annuaire == null) return;
        finie = true;
        try {
            annuaire.stopServiceDiscovery(ecoute);
        } catch (RuntimeException e) {
            // déjà arrêtée
        }
    }
}
