package io.github.soundflag.app;

import android.os.Bundle;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Licence de SoundFlag et de tout ce qu'il contient, lisibles sans internet. */
public class LicencesActivity extends Ecran {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        entete("Licences", true);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream i = getAssets().open("licences.txt")) {
            byte[] m = new byte[8192];
            for (int n; (n = i.read(m)) > 0; ) o.write(m, 0, n);
            TextView t = note(o.toString("UTF-8"));
            t.setTextIsSelectable(true);
            carte().addView(t);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
