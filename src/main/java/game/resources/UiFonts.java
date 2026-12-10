package game.resources;

import game.Log;
import game.util.ResourceId;

import java.awt.Font;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Czcionki interfejsu (0.3.4) - wczytywane przez {@link ResourceManager}, wiec paczka zasobow moze je podmienic.
 * <ul>
 * <li>{@code summit:fonts/ui.ttf} - czcionka glowna (domyslnie Barlow Condensed SemiBold). Musi zawierac
 *     ASCII i wszystkie polskie znaki ({@link #REQUIRED}); inaczej gra odrzuca plik z paczki i bierze czcionke bazowa.</li>
 * <li>{@code summit:fonts/ui_fallback.ttf} - czcionka zapasowa dla znakow spoza czcionki glownej (domyslnie Fira Sans
 *     SemiBold, cyrylica dla jezyka rosyjskiego). Musi zawierac cyrylice ({@link #FALLBACK_REQUIRED}).</li>
 * </ul>
 * Bez OpenGL - tylko AWT (dziala w testach i w walidatorze danych).
 */
public final class UiFonts {
    private UiFonts() {}

    public static final ResourceId PRIMARY = ResourceId.of("summit", "fonts/ui.ttf");
    public static final ResourceId FALLBACK = ResourceId.of("summit", "fonts/ui_fallback.ttf");

    /** Znaki, ktore czcionka glowna MUSI zawierac (ASCII + polskie). */
    public static final String REQUIRED;
    /** Cyrylica (jezyk rosyjski) - wymagana od czcionki zapasowej. */
    public static final String CYRILLIC = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя";
    public static final String FALLBACK_REQUIRED = CYRILLIC;

    static {
        StringBuilder sb = new StringBuilder();
        for (char c = 32; c < 127; c++) sb.append(c);
        sb.append("ąćęłńóśźżĄĆĘŁŃÓŚŹŻ");
        REQUIRED = sb.toString();
    }

    /** Wynik wczytania: obie czcionki (nigdy null) i skad pochodza. */
    public static final class Loaded {
        public Font primary, fallback;
        public String primarySource = "system", fallbackSource = "system";
        public final List<String> problems = new ArrayList<>();
    }

    /** Pierwszy znak z {@code chars}, ktorego czcionka nie potrafi narysowac, albo -1. */
    public static int firstMissing(Font f, String chars) {
        for (int i = 0; i < chars.length(); i++) if (!f.canDisplay(chars.charAt(i))) return i;
        return -1;
    }

    /** Parsuje TTF/OTF z bajtow i sprawdza pokrycie znakow. Rzuca wyjatek z opisem przy bledzie. */
    public static Font parse(byte[] data, String required, float px) throws Exception {
        if (data == null || data.length == 0) throw new IllegalArgumentException("pusty plik");
        if (data.length > ResourceManager.MAX_FONT_BYTES) throw new IllegalArgumentException("plik czcionki za duzy");
        Font f;
        try {
            f = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(data));
        } catch (java.awt.FontFormatException e) {
            throw new IllegalArgumentException("niepoprawny plik TTF/OTF: " + e.getMessage());
        }
        f = f.deriveFont(Font.PLAIN, px);
        int miss = firstMissing(f, required);
        if (miss >= 0) {
            char c = required.charAt(miss);
            throw new IllegalArgumentException("brak znaku '" + c + "' (U+" + String.format("%04X", (int) c) + ")");
        }
        return f;
    }

    /** Wczytuje obie czcionki wg priorytetow ResourceManager, z kontrola znakow i powrotem do wersji bazowej. */
    public static Loaded load(float px) {
        Loaded l = new Loaded();
        Font p = resolve(PRIMARY, REQUIRED, px, l, true);
        l.primary = p != null ? p : new Font(Font.SANS_SERIF, Font.BOLD, Math.round(px));
        Font f = resolve(FALLBACK, FALLBACK_REQUIRED, px, l, false);
        l.fallback = f != null ? f : new Font(Font.SANS_SERIF, Font.BOLD, Math.round(px));
        return l;
    }

    private static Font resolve(ResourceId id, String required, float px, Loaded l, boolean primary) {
        String[] src = new String[1];
        byte[] data = ResourceManager.load(id, src);
        if (data != null && !"base".equals(src[0])) {
            try {
                Font f = parse(data, required, px);
                if (primary) l.primarySource = src[0]; else l.fallbackSource = src[0];
                return f;
            } catch (Exception e) {
                String msg = "Czcionka " + id + " (" + src[0] + ") odrzucona: " + e.getMessage() + " - uzyto czcionki gry";
                l.problems.add(msg);
                ResourceManager.report(msg);
            }
        }
        byte[] base = ResourceManager.loadBase(id);
        if (base == null) {
            String msg = "Brak czcionki bazowej " + id + " - uzyto systemowego sans-serif";
            l.problems.add(msg);
            Log.error(msg);
            return null;
        }
        try {
            Font f = parse(base, required, px);
            if (primary) l.primarySource = "base"; else l.fallbackSource = "base";
            return f;
        } catch (Exception e) {
            String msg = "Czcionka bazowa " + id + " niepoprawna: " + e.getMessage() + " - uzyto systemowego sans-serif";
            l.problems.add(msg);
            Log.error(msg);
            return null;
        }
    }
}
