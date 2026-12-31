package io.github.soundflag.app;

import org.json.JSONException;
import org.json.JSONObject;

/** Un message du serveur : une alerte, ou « vu » quand quelqu'un a répondu. */
final class Message {
    /** Au-delà (secondes), un son manqué est montré sans déclencher l'alerte continue. */
    static final long TROP_VIEUX = 3600;

    final long id, heure, jusqua;
    final String type, titre, de;
    final Son son;
    final boolean essai;
    private final String brut;

    private Message(JSONObject o) throws JSONException {
        id = o.getLong("id");
        heure = o.getLong("heure");
        type = o.getString("type");
        jusqua = o.optLong("jusqua");
        titre = o.isNull("titre") ? "Alerte" : o.getString("titre");
        de = o.optString("de");
        son = Son.de(o.optString("cle"));
        essai = "essai".equals(o.optString("texte"));
        brut = o.toString();
    }

    static Message lire(String ligne) throws JSONException {
        return lire(new JSONObject(ligne));
    }

    /** null si la ligne n'est ni une alerte ni un « vu » (signe de vie, nouveauté future…). */
    static Message lire(JSONObject o) throws JSONException {
        String t = o.optString("type");
        return "alerte".equals(t) || "vu".equals(t) ? new Message(o) : null;
    }

    boolean estVu() {
        return "vu".equals(type);
    }

    boolean tropVieux(long maintenant) {
        return maintenant - heure >= TROP_VIEUX;
    }

    @Override
    public String toString() {
        return brut;
    }
}
