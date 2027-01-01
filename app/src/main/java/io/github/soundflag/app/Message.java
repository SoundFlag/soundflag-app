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
    /** Appareil qui a entendu, 0 si inconnu. « moi » : c'était ce téléphone. */
    final long appareil;
    final boolean moi;
    /** Entendu là où ce téléphone n'est pas. */
    final boolean loin;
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
        appareil = o.optLong("appareil");
        moi = o.optBoolean("moi");
        loin = o.optBoolean("loin");
        brut = o.toString();
    }

    /** Alerte née sur ce téléphone. Numéro négatif tant que le serveur ne lui en a pas donné un. */
    static Message locale(long id, Son s, boolean essai) {
        try {
            return new Message(new JSONObject().put("id", id).put("type", "alerte").put("heure", System.currentTimeMillis() / 1000)
                    .put("de", "Ce téléphone").put("cle", s.cle()).put("titre", s.nom).put("texte", essai ? "essai" : JSONObject.NULL));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    Message numerotee(long id) {
        try {
            return new Message(new JSONObject(brut).put("id", id));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static Message lire(String ligne) throws JSONException {
        return lire(new JSONObject(ligne));
    }

    /** Le serveur donne l'âge : son horloge, ou celle du téléphone, peut être fausse. */
    private static void dater(JSONObject o) throws JSONException {
        if (!o.has("age")) return;
        o.put("heure", System.currentTimeMillis() / 1000 - o.getLong("age"));
        o.remove("age");
    }

    /** null si la ligne n'est ni une alerte ni un « vu » (signe de vie, nouveauté future…). */
    static Message lire(JSONObject o) throws JSONException {
        String t = o.optString("type");
        dater(o);
        return "alerte".equals(t) || "vu".equals(t) ? new Message(o) : null;
    }

    /** « Entendu par Salon ». Vide pour une panne : le titre nomme déjà l'appareil. */
    String origine() {
        if (de.isEmpty() || son == Son.PANNE && !essai || son == Son.RETOUR) return essai ? "Essai" : "";
        return (essai ? "Essai lancé par " : "Entendu par ") + (ici() ? "ce téléphone" : de);
    }

    /** Entendu par ce téléphone. */
    boolean ici() {
        return moi || "Ce téléphone".equals(de);
    }

    /** Peut-on dire que c'était une fausse alerte ? */
    boolean corrigeable() {
        return !essai && Detecteur.connait(son);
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
