package io.github.soundflag.app;

import java.net.URI;

/** Adresse du serveur, saisie par la personne. Il n'y en a aucune par défaut. */
final class Adresse {
    private Adresse() {}

    /** Renvoie l'adresse propre, ou null si elle est mauvaise. Sans https, seulement un serveur de la maison. */
    static String verifier(String saisie) {
        String s = saisie.trim();
        if (!s.contains("://")) s = "https://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        try {
            URI u = new URI(s);
            String h = u.getHost();
            boolean permis = "https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()) && h != null && maison(h);
            return permis && h != null && u.getUserInfo() == null && u.getPath().isEmpty() && u.getQuery() == null && u.getFragment() == null ? s : null;
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    private static boolean maison(String h) {
        return h.equals("localhost") || h.endsWith(".local")
                || h.matches("(10|127)(\\.\\d{1,3}){3}|192\\.168(\\.\\d{1,3}){2}|172\\.(1[6-9]|2\\d|3[01])(\\.\\d{1,3}){2}");
    }
}
