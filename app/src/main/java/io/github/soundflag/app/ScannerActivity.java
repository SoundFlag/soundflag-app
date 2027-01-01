package io.github.soundflag.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.Settings;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.ByteBuffer;
import java.util.List;

/** Lit le QR code d'un téléphone déjà relié, ou celui d'un relais (RELAIS), rendu à l'écran qui l'a demandé. Les images sont lues sur place et aussitôt oubliées. */
public class ScannerActivity extends Ecran implements TextureView.SurfaceTextureListener {
    static final String RELAIS = "relais";
    private static final int CAMERA = 2;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Object verrou = new Object();
    private TextureView vue;
    private TextView etat;
    private Button autoriser;
    private HandlerThread fil;
    private ImageReader images; // protégé par verrou
    private CameraDevice appareil;
    private Surface ecran;
    private Size taille;
    private int angle;
    private boolean visible, demande, relais;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        demande = b != null;
        relais = getIntent().getBooleanExtra(RELAIS, false);
        entete("Scanner un QR code", true);
        page.addView(texte(relais ? "Sur le serveur du relais, affiche son QR code : docker compose exec relais /relais qr" : "Sur un téléphone déjà relié : Réglages, «\u00a0Ajouter un téléphone\u00a0».", 17, R.color.encre, false));
        LinearLayout c = carte();
        c.setPadding(0, 0, 0, 0);
        c.setClipToOutline(true);
        vue = new TextureView(this);
        vue.setContentDescription("Image de l'appareil photo");
        vue.setSurfaceTextureListener(this);
        c.addView(vue, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(340)));
        etat = texte("", 16, R.color.discret, false);
        etat.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(etat, large(12));
        autoriser = bouton("Autoriser l'appareil photo", this::autoriser);
        montrer(autoriser, false);
    }

    private boolean permis() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void autoriser() {
        if (memoire.lireOption("demande-camera", false) && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
        memoire.option("demande-camera", true);
        requestPermissions(new String[] {Manifest.permission.CAMERA}, CAMERA);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        montrer(autoriser, !permis());
        if (permis()) {
            etat.setText("Vise le QR code.");
            ouvrir();
        } else {
            etat.setText("SoundFlag a besoin de l'appareil photo pour lire le QR code. Aucune image n'est gardée.");
            if (!demande) {
                demande = true;
                requestPermissions(new String[] {Manifest.permission.CAMERA}, CAMERA);
                memoire.option("demande-camera", true);
            }
        }
    }

    /** L'appareil photo est rendu dès qu'un autre écran passe devant, surtout une alerte : elle a besoin du flash. */
    @Override
    protected void onPause() {
        visible = false;
        fermer();
        super.onPause();
    }

    @SuppressLint("MissingPermission") // vérifié par permis()
    private void ouvrir() {
        if (!visible || fil != null || !permis() || !vue.isAvailable()) return;
        CameraManager m = getSystemService(CameraManager.class);
        try {
            String choisi = null;
            for (String id : m.getCameraIdList()) {
                Integer cote = m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (choisi == null) choisi = id;
                if (cote != null && cote == CameraCharacteristics.LENS_FACING_BACK) {
                    choisi = id;
                    break;
                }
            }
            if (choisi == null) {
                etat.setText("Ce téléphone n'a pas d'appareil photo.");
                return;
            }
            CameraCharacteristics infos = m.getCameraCharacteristics(choisi);
            taille = taille(infos.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.YUV_420_888));
            Integer a = infos.get(CameraCharacteristics.SENSOR_ORIENTATION);
            angle = a == null ? 90 : a;
            fil = new HandlerThread("qr");
            fil.start();
            ImageReader r = ImageReader.newInstance(taille.getWidth(), taille.getHeight(), ImageFormat.YUV_420_888, 2);
            QRCodeReader lecteur = new QRCodeReader();
            r.setOnImageAvailableListener(x -> lire(x, lecteur), new Handler(fil.getLooper()));
            synchronized (verrou) {
                images = r;
            }
            cadrer();
            HandlerThread moi = fil;
            m.openCamera(choisi, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice d) {
                    if (fil != moi) { // déjà refermé entre-temps
                        d.close();
                        return;
                    }
                    appareil = d;
                    filmer(d, r, infos);
                }

                @Override
                public void onDisconnected(CameraDevice d) {
                    d.close();
                    if (fil == moi) panne();
                }

                @Override
                public void onError(CameraDevice d, int erreur) {
                    d.close();
                    if (fil == moi) panne();
                }
            }, h);
        } catch (CameraAccessException | RuntimeException e) {
            panne();
        }
    }

    /** Assez fine pour lire le code, assez petite pour aller vite. */
    static Size taille(Size[] toutes) {
        Size bonne = null, petite = toutes[0];
        for (Size s : toutes) {
            long n = (long) s.getWidth() * s.getHeight();
            if (n < (long) petite.getWidth() * petite.getHeight()) petite = s;
            if (s.getWidth() <= 1280 && s.getHeight() <= 960 && (bonne == null || n > (long) bonne.getWidth() * bonne.getHeight())) bonne = s;
        }
        return bonne == null ? petite : bonne;
    }

    private void filmer(CameraDevice d, ImageReader r, CameraCharacteristics infos) {
        try {
            SurfaceTexture t = vue.getSurfaceTexture();
            if (t == null) return;
            t.setDefaultBufferSize(taille.getWidth(), taille.getHeight());
            ecran = new Surface(t);
            CaptureRequest.Builder q = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            q.addTarget(ecran);
            q.addTarget(r.getSurface());
            int[] nettete = infos.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (nettete != null) for (int n : nettete) if (n == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) q.set(CaptureRequest.CONTROL_AF_MODE, n);
            d.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR, List.of(new OutputConfiguration(ecran), new OutputConfiguration(r.getSurface())), h::post,
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession s) {
                            if (appareil != d) return;
                            try {
                                s.setRepeatingRequest(q.build(), null, h);
                            } catch (CameraAccessException | RuntimeException e) {
                                panne();
                            }
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession s) {
                            if (appareil == d) panne();
                        }
                    }));
        } catch (CameraAccessException | RuntimeException e) {
            panne();
        }
    }

    private void panne() {
        fermer();
        etat.setText("L'appareil photo ne répond pas. Ferme les autres applis qui s'en servent, puis reviens ici.");
    }

    private void fermer() {
        if (appareil != null) appareil.close();
        appareil = null;
        synchronized (verrou) {
            if (images != null) images.close();
            images = null;
        }
        if (ecran != null) ecran.release();
        ecran = null;
        if (fil != null) fil.quitSafely();
        fil = null;
    }

    /** Remplit le cadre sans déformer, quel que soit le sens du téléphone. */
    private void cadrer() {
        if (taille == null || vue.getWidth() == 0) return;
        int sens = getWindowManager().getDefaultDisplay().getRotation() * 90;
        float l = vue.getWidth(), k = vue.getHeight();
        boolean debout = angle % 180 != 0;
        float w = debout ? taille.getHeight() : taille.getWidth(), t = debout ? taille.getWidth() : taille.getHeight();
        Matrix m = new Matrix();
        m.setScale(w / l, t / k, l / 2, k / 2);
        m.postRotate(-sens, l / 2, k / 2);
        float s = sens % 180 == 0 ? Math.max(l / w, k / t) : Math.max(l / t, k / w);
        m.postScale(s, s, l / 2, k / 2);
        vue.setTransform(m);
    }

    private void lire(ImageReader r, QRCodeReader lecteur) {
        byte[] gris;
        int ligne, w, t;
        synchronized (verrou) {
            if (images != r) return;
            try (Image i = r.acquireLatestImage()) {
                if (i == null) return;
                ByteBuffer b = i.getPlanes()[0].getBuffer();
                ligne = i.getPlanes()[0].getRowStride();
                w = i.getWidth();
                t = i.getHeight();
                gris = new byte[ligne * t];
                b.get(gris, 0, Math.min(b.remaining(), gris.length));
            }
        }
        String trouve = decoder(gris, ligne, w, t, lecteur);
        if (trouve != null) h.post(() -> recu(trouve));
    }

    static String decoder(byte[] gris, int ligne, int w, int t, QRCodeReader lecteur) {
        try {
            return lecteur.decode(new BinaryBitmap(new HybridBinarizer(new PlanarYUVLuminanceSource(gris, ligne, t, 0, 0, w, t, false)))).getText();
        } catch (ReaderException e) {
            return null; // pas de QR code sur cette image
        }
    }

    void recu(String t) {
        if (!visible) return;
        if (relais) {
            if (!t.trim().matches("https?://[^/?#@\\s]+/?#[\\w-]{20,100}")) {
                etat.setText("Ce n'est pas le QR code d'un relais.");
                return;
            }
            visible = false;
            setResult(RESULT_OK, new Intent().putExtra(RELAIS, t.trim()));
            finish();
            return;
        }
        Uri u = lien(t);
        if (u == null) {
            etat.setText("Ce n'est pas un QR code SoundFlag.");
            return;
        }
        visible = false;
        startActivity(new Intent(this, RejoindreActivity.class).setData(u)); // elle vérifie tout, et attend un appui
        finish();
    }

    /** Lien d'un boîtier (soundflag://rejoindre?…) ou d'un serveur (https://adresse/rejoindre#invitation). Sinon null. */
    static Uri lien(String t) {
        Uri u = Uri.parse(t.trim());
        if ("soundflag".equals(u.getScheme()) && "rejoindre".equals(u.getHost())) return u;
        int n = t.indexOf("/rejoindre#");
        String serveur = n < 0 || !t.contains("://") ? null : Adresse.verifier(t.substring(0, n));
        return serveur == null ? null : new Uri.Builder().scheme("soundflag").authority("rejoindre").appendQueryParameter("serveur", serveur).appendQueryParameter("invitation", t.trim().substring(t.trim().indexOf('#') + 1)).build();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture s, int l, int k) {
        ouvrir();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture s, int l, int k) {
        cadrer();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        fermer();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture s) {}
}
