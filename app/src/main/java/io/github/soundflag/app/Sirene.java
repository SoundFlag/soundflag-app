package io.github.soundflag.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.io.IOException;

/** Vibration, flash et sonnerie, en boucle jusqu'à arreter(). À utiliser depuis le fil principal. */
final class Sirene {
    private static final long ECLAIR = 300; // moins de 2 éclairs par seconde : sans danger pour l'épilepsie
    private static final AudioAttributes ALARME = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    private final Context contexte;
    private final Memoire memoire;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Vibrator vibreur;
    private final CameraManager camera;
    private String flash;
    private boolean allume;
    private Son enCours;
    private MediaPlayer sonnerie;

    Sirene(Context c, Memoire m) {
        contexte = c;
        memoire = m;
        vibreur = c.getSystemService(Vibrator.class);
        camera = c.getSystemService(CameraManager.class);
        try {
            for (String id : camera.getCameraIdList()) {
                if (Boolean.TRUE.equals(camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    flash = id;
                    break;
                }
            }
        } catch (CameraAccessException | RuntimeException e) {
            flash = null;
        }
    }

    void demarrer(Son son) {
        if (son == enCours) return;
        arreter();
        enCours = son;
        vibreur.vibrate(VibrationEffect.createWaveform(son.vibration, 0), ALARME);
        if (memoire.lireOption("flash", true) && flash != null) clignoter.run();
        if (memoire.lireOption("sonnerie", true)) sonner(son == Son.ALARME ? R.raw.alarme : R.raw.sonnerie);
    }

    void arreter() {
        enCours = null;
        vibreur.cancel();
        h.removeCallbacks(clignoter);
        if (allume) eclairer(false);
        if (sonnerie != null) {
            sonnerie.release();
            sonnerie = null;
        }
    }

    private final Runnable clignoter = new Runnable() {
        @Override
        public void run() {
            eclairer(!allume);
            h.postDelayed(this, ECLAIR);
        }
    };

    private void eclairer(boolean oui) {
        allume = oui;
        try {
            camera.setTorchMode(flash, oui);
        } catch (CameraAccessException | RuntimeException e) {
            // flash pris par une autre appli : la vibration continue
        }
    }

    /** Nos sonneries, au volume du réveil : elles passent même téléphone en silencieux. */
    private void sonner(int air) {
        MediaPlayer m = new MediaPlayer();
        try (AssetFileDescriptor f = contexte.getResources().openRawResourceFd(air)) {
            m.setAudioAttributes(ALARME);
            m.setDataSource(f);
            m.setLooping(true);
            m.prepare();
            m.start();
            sonnerie = m;
        } catch (IOException | RuntimeException e) {
            m.release(); // haut-parleur indisponible : vibration et flash continuent
        }
    }
}
