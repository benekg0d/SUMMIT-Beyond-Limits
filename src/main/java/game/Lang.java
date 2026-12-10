package game;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * Lokalizacja interfejsu (0.2.4). Teksty leza w resources/lang/pl.properties, en.properties i ru.properties (UTF-8),
 * wiec polskie znaki nie zaleza od kodowania pliku zrodlowego. Jezyk domyslny: polski.
 * Brakujacy klucz w jezyku aktywnym jest szukany w polskim, na koncu zwracany jest sam klucz.
 * <p>0.3.4: rosyjski ({@code ru}) znow jest utrzymywany - pelny zestaw kluczy (pilnuje tego LangConsistencyTest),
 * cyrylica rysowana czcionka zapasowa ({@code summit:fonts/ui_fallback.ttf}).
 */
public final class Lang {

    public static final String[] CODES = {"pl", "en", "ru"};

    /** Kod jezyka z listy {@link #CODES} albo "pl" dla nieznanego. */
    public static String normalize(String languageCode) {
        if (languageCode != null) for (String c : CODES) if (c.equalsIgnoreCase(languageCode.trim())) return c;
        return "pl";
    }

    private static Properties active = new Properties();
    private static Properties fallback = new Properties();
    private static String code = "pl";
    private static final Set<String> reported = new HashSet<>();

    private Lang() {}

    /** Ladowanie jezyka; bezpieczne do wywolania wielokrotnie (zmiana jezyka w opcjach). */
    public static synchronized void load(String languageCode) {
        String c = normalize(languageCode);
        Properties pl = read("pl");
        fallback = pl;
        active = c.equals("pl") ? pl : read(c);
        code = c;
    }

    private static Properties read(String c) {
        Properties p = new Properties();
        String path = "/lang/" + c + ".properties";
        try (InputStream in = Lang.class.getResourceAsStream(path)) {
            if (in == null) {
                Log.error("Brak pliku jezykowego: " + path);
                return p;
            }
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.error("Nie mozna wczytac " + path, e);
        }
        return p;
    }

    public static String code() { return code; }

    // Dodatkowe teksty z modow i z katalogu uzytkownika (localization/<jezyk>.properties) - nie nadpisuja tekstow gry.
    private static final java.util.Map<String, Properties> EXTRAS = new java.util.HashMap<>();

    /** Dodaje teksty (np. z moda) dla jezyka; istniejace klucze gry maja pierwszenstwo. */
    public static synchronized void addExtra(String languageCode, Properties p) {
        EXTRAS.computeIfAbsent(languageCode, k -> new Properties()).putAll(p);
    }

    public static synchronized void clearExtras() { EXTRAS.clear(); }

    private static String raw(String key) {
        String v = active.getProperty(key);
        if (v == null) { Properties e = EXTRAS.get(code); if (e != null) v = e.getProperty(key); }
        if (v == null) v = fallback.getProperty(key);
        if (v == null) { Properties e = EXTRAS.get("pl"); if (e != null) v = e.getProperty(key); }
        if (v == null) { Properties e = EXTRAS.get("en"); if (e != null) v = e.getProperty(key); }
        return v;
    }

    public static String t(String key) {
        String v = raw(key);
        if (v == null) {
            if (reported.add(key)) Log.warn("Brak tekstu w lokalizacji: " + key);
            return key;
        }
        return v;
    }

    public static String f(String key, Object... args) {
        return String.format(Locale.ROOT, t(key), args);
    }

    /** Tekst zalezny od wyliczenia (np. pogoda); gdy brak klucza - podany tekst zapasowy. */
    public static String enumText(String prefix, Enum<?> e, String fallbackText) {
        String key = prefix + "." + e.name();
        String v = raw(key);
        return v != null ? v : fallbackText;
    }

    /** Tekst o podanym kluczu albo tekst zapasowy (bez ostrzezenia w logu). */
    public static String opt(String key, String fallbackText) {
        String v = raw(key);
        return v != null ? v : fallbackText;
    }

    /** Nastepny jezyk z listy (przelacznik w opcjach). */
    public static String next(String current) {
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(current)) return CODES[(i + 1) % CODES.length];
        }
        return CODES[0];
    }

    /** Nazwa jezyka w nim samym. */
    public static String nativeName(String c) {
        switch (c) {
            case "en": return "English";
            case "ru": return "Русский";
            default: return "Polski";
        }
    }
}
