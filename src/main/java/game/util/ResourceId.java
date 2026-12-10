package game.util;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Identyfikator zasobu "przestrzen:sciezka", np. {@code summit:ice_axe} (przedmiot) albo
 * {@code summit:textures/items/ice_axe.png} (tekstura). Brak przestrzeni = "summit".
 * Walidacja chroni przed path traversal i dziwnymi znakami: tylko a-z 0-9 _ - . / oraz brak ".." i "//".
 */
public final class ResourceId {
    public static final String DEFAULT_NS = "summit";
    private static final Pattern NS = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]{1,128}");

    public final String namespace;
    public final String path;

    private ResourceId(String ns, String path) {
        this.namespace = ns;
        this.path = path;
    }

    /** Parsuje identyfikator albo zwraca null, gdy jest niepoprawny. */
    public static ResourceId parse(String s) {
        return parse(s, DEFAULT_NS);
    }

    public static ResourceId parse(String s, String defaultNs) {
        if (s == null || s.isEmpty() || s.length() > 170) return null;
        String ns = defaultNs, p = s;
        int c = s.indexOf(':');
        if (c >= 0) { ns = s.substring(0, c); p = s.substring(c + 1); }
        if (!NS.matcher(ns).matches() || !PATH.matcher(p).matches()) return null;
        if (p.startsWith("/") || p.endsWith("/") || p.contains("..") || p.contains("//") || p.startsWith(".")) return null;
        return new ResourceId(ns, p);
    }

    public static boolean valid(String s) { return parse(s) != null; }

    public static ResourceId of(String ns, String path) {
        ResourceId r = parse(ns + ":" + path);
        if (r == null) throw new IllegalArgumentException("Niepoprawny identyfikator: " + ns + ":" + path);
        return r;
    }

    @Override public String toString() { return namespace + ":" + path; }
    @Override public boolean equals(Object o) {
        return o instanceof ResourceId && ((ResourceId) o).namespace.equals(namespace) && ((ResourceId) o).path.equals(path);
    }
    @Override public int hashCode() { return Objects.hash(namespace, path); }
}
