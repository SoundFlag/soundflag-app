package io.github.soundflag.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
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

    /** Volume de l'alerte, en pour cent du maximum : Faible, Moyen, Fort. */
    static final int[] VOLUMES = {40, 70, 100};
    private static final long PAS = 250, MONTEE = 20_000, MONTEE_ALARME = 3000;

    private final Context contexte;
    private final boolean apercu;
    private final AudioManager audio;
    private final Memoire memoire;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Vibrator vibreur;
    private final CameraManager camera;
    private String flash;
    private boolean allume;
    private Son enCours;
    private MediaPlayer sonnerie;
    private boolean volumeChange;
    private long joue;

    /** apercu : pour essayer un son, tout de suite au volume choisi. */
    Sirene(Context c, Memoire m, boolean apercu) {
        this.apercu = apercu;
        audio = c.getSystemService(AudioManager.class);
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
        if (memoire.lireOption("sonnerie", true) && !muet()) sonner(son == Son.ALARME ? R.raw.alarme : R.raw.sonnerie);
    }

    void arreter() {
        enCours = null;
        vibreur.cancel();
        h.removeCallbacks(clignoter);
        if (allume) eclairer(false);
        taire();
        if (volumeChange) rendreVolume();
        volumeChange = false;
    }

    /** Laisse la place à une vraie alerte : ni la vibration, ni le flash, ni le volume ne sont coupés. */
    void ceder() {
        enCours = null;
        h.removeCallbacks(clignoter);
        taire();
        volumeChange = false;
    }

    private void taire() {
        h.removeCallbacks(monter);
        if (sonnerie == null) return;
        sonnerie.release();
        sonnerie = null;
    }

    private boolean muet() {
        return memoire.lireOption("silencieux", false) && audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
    }

    /** Le volume du réveil prend celui choisi dans SoundFlag, le temps de l'alerte. Il est noté, pour le rendre même si l'appli est coupée. */
    private void prendreVolume() {
        if (casque()) return;
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        if (memoire.lireMinute("volume-avant", -1) < 0) memoire.minute("volume-avant", audio.getStreamVolume(AudioManager.STREAM_ALARM));
        volumeChange = true;
        regler(Math.max(1, Math.round(max * memoire.lireMinute("volume", 100) / 100f)));
    }

    void rendreVolume() {
        int avant = memoire.lireMinute("volume-avant", -1);
        if (avant < 0) return;
        regler(avant);
        memoire.minute("volume-avant", -1);
    }

    private void regler(int volume) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0);
        } catch (SecurityException e) {
            // « Ne pas déranger » l'interdit : le volume du téléphone reste
        }
    }

    /** Casque ou appareil auditif : ne jamais monter le son dans les oreilles. */
    private boolean casque() {
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (d.getType()) {
                case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, AudioDeviceInfo.TYPE_TELEPHONY, AudioDeviceInfo.TYPE_REMOTE_SUBMIX, AudioDeviceInfo.TYPE_UNKNOWN -> { }
                default -> { return true; }
            }
        }
        return false;
    }

    /** Le son monte petit à petit, beaucoup plus vite pour l'alarme. */
    private final Runnable monter = new Runnable() {
        @Override
        public void run() {
            if (sonnerie == null) return;
            joue += PAS;
            float f = force(joue, enCours);
            sonnerie.setVolume(f, f);
            if (f < 1) h.postDelayed(this, PAS);
        }
    };

    /** De 0,1 à 1, régulier à l'oreille. */
    static float force(long ms, Son son) {
        return (float) Math.pow(10, Math.min(1, ms / (double) (son == Son.ALARME ? MONTEE_ALARME : MONTEE)) - 1);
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

    /** Nos sonneries passent par le son du réveil : on les entend même téléphone en silencieux. */
    private void sonner(int air) {
        MediaPlayer m = new MediaPlayer();
        try (AssetFileDescriptor f = contexte.getResources().openRawResourceFd(air)) {
            m.setAudioAttributes(ALARME);
            m.setDataSource(f);
            m.setLooping(true);
            m.prepare();
            joue = 0;
            float debut = apercu ? 1 : force(0, enCours);
            m.setVolume(debut, debut);
            prendreVolume();
            m.start();
            sonnerie = m;
            if (!apercu) h.postDelayed(monter, PAS);
        } catch (IOException | RuntimeException e) {
            m.release(); // haut-parleur indisponible : vibration et flash continuent
        }
    }
}
