package io.github.soundflag.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reprend l'écoute quand le téléphone redémarre ou que l'appli est mise à jour. */
public class DemarrageReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) EcouteService.lancer(c, null);
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) EcouteService.rappelerPleinEcran(c, EcouteService.sansPleinEcran(c));
        EcouteService.signalerEtat(c); // aussi quand la notification d'état a été balayée
    }
}
