package io.github.soundflag.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.SystemClock;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import org.tensorflow.lite.Interpreter;

/**
 * Écoute le micro du téléphone et reconnaît les sons sur place.
 * Le son reste en mémoire une seconde, puis disparaît : rien n'est enregistré ni envoyé.
 */
class Micro implements Runnable {
    interface Suivi {
        void entendu(Son s);

        /** probleme : null si le micro entend. */
        void micro(String probleme);

        /** Ce que nos alertes empêchent d'entendre. */
        Detecteur.Bruit bruit();

        /** Réglage de ce son, de 0 à Detecteur.STRICT. */
        int finesse(Son s);
    }

    static final String BLOQUE = "micro bloqué ou pris par une autre appli";
    private static final int MUET_MAX = 60; // blocs de silence parfait (30 s) : un vrai micro a toujours un peu de souffle
    private static final long APRES_BRUIT = 2_000;

    private final Context contexte;
    private final Suivi suivi;
    private volatile boolean arrete;
    private long bruitJusqua;

    Micro(Context c, Suivi s) {
        contexte = c;
        suivi = s;
    }

    void arreter() {
        arrete = true;
    }

    @Override
    public void run() {
        try (Interpreter modele = new Interpreter(charger(), new Interpreter.Options().setNumThreads(1))) {
            while (!arrete) {
                try {
                    ecouter(modele);
                } catch (RuntimeException e) {
                    dire("micro indisponible");
                }
                // Le micro s'est arrêté : on réessaie tant qu'on n'a pas été arrêté.
                for (int i = 0; i < 50 && !arrete; i++) SystemClock.sleep(100);
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            dire("reconnaissance impossible sur ce téléphone");
        }
    }

    private void dire(String probleme) {
        if (!arrete) suivi.micro(probleme);
    }

    private MappedByteBuffer charger() throws IOException {
        try (AssetFileDescriptor f = contexte.getAssets().openFd("yamnet.tflite"); FileInputStream i = new FileInputStream(f.getFileDescriptor())) {
            return i.getChannel().map(FileChannel.MapMode.READ_ONLY, f.getStartOffset(), f.getDeclaredLength());
        }
    }

    @SuppressLint("MissingPermission") // vérifiée par le service avant de démarrer
    private void ecouter(Interpreter modele) {
        int min = AudioRecord.getMinBufferSize(Detecteur.FREQUENCE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        // VOICE_RECOGNITION : la source qu'Android modifie le moins.
        AudioRecord micro = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Detecteur.FREQUENCE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Detecteur.PAS * 8));
        try {
            if (micro.getState() != AudioRecord.STATE_INITIALIZED) {
                dire("micro indisponible");
                return;
            }
            micro.startRecording();
            Detecteur detecteur = new Detecteur(suivi::finesse);
            short[] bloc = new short[Detecteur.PAS];
            float[][] notes = new float[1][Detecteur.NOTES];
            int muets = 0;
            while (!arrete) {
                for (int n = 0; n < bloc.length; ) {
                    int lu = micro.read(bloc, n, bloc.length - n);
                    if (lu <= 0) {
                        dire("micro indisponible");
                        return;
                    }
                    n += lu;
                }
                muets = vide(bloc) ? muets + 1 : 0;
                AudioRecordingConfiguration c = micro.getActiveRecordingConfiguration();
                if (c != null && c.isClientSilenced() || muets >= MUET_MAX) {
                    dire(BLOQUE);
                    detecteur.oublier();
                    continue;
                }
                dire(null);
                modele.run(detecteur.glisser(bloc), notes); // formes du modèle : [15600] puis [1, 521]
                for (Son s : detecteur.choisir(notes[0], bruit(), SystemClock.elapsedRealtime())) if (!arrete) suivi.entendu(s);
            }
        } finally {
            micro.release();
        }
    }

    private static boolean vide(short[] bloc) {
        for (short v : bloc) if (v != 0) return false;
        return true;
    }

    private Detecteur.Bruit bruit() {
        Detecteur.Bruit nous = suivi.bruit();
        long t = SystemClock.elapsedRealtime();
        for (AudioPlaybackConfiguration p : contexte.getSystemService(AudioManager.class).getActivePlaybackConfigurations()) {
            int u = p.getAudioAttributes().getUsage();
            boolean reveil = u == AudioAttributes.USAGE_ALARM && nous == Detecteur.Bruit.AUCUN; // sinon, c'est notre sonnerie
            if (reveil || u == AudioAttributes.USAGE_NOTIFICATION || u == AudioAttributes.USAGE_NOTIFICATION_RINGTONE || u == AudioAttributes.USAGE_NOTIFICATION_EVENT)
                bruitJusqua = t + APRES_BRUIT;
        }
        return t < bruitJusqua ? Detecteur.Bruit.AUTRE : nous;
    }
}
