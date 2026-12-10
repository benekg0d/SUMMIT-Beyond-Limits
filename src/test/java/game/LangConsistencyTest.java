package game;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.3.4: wszystkie jezyki ({@link Lang#CODES}) maja ten sam zestaw kluczy co polski, te same znaczniki formatu
 * (%s, %d, %%) w tej samej kolejnosci, brak pustych tekstow i kazdy znak ma glif w atlasie czcionki
 * ({@link FontAtlas#DEFAULT_CHARS}) - inaczej w grze pojawilby sie '?'. Ten test pilnuje, by np. rosyjski
 * nie przestal byc utrzymywany przy dodawaniu nowych tekstow.
 */
public class LangConsistencyTest {

    private static final Pattern FMT = Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]");

    static Properties read(String code) throws Exception {
        Properties p = new Properties();
        try (InputStream in = Lang.class.getResourceAsStream("/lang/" + code + ".properties")) {
            assertNotNull(in, "brak pliku jezyka " + code);
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }

    static List<String> formats(String s) {
        List<String> l = new ArrayList<>();
        Matcher m = FMT.matcher(s);
        while (m.find()) l.add(m.group());
        return l;
    }

    @Test void everyLanguageHasTheSameKeysAndFormats() throws Exception {
        Properties pl = read("pl");
        assertTrue(pl.size() > 300);
        for (String code : Lang.CODES) {
            Properties p = read(code);
            TreeSet<String> missing = new TreeSet<>(pl.stringPropertyNames());
            missing.removeAll(p.stringPropertyNames());
            TreeSet<String> extra = new TreeSet<>(p.stringPropertyNames());
            extra.removeAll(pl.stringPropertyNames());
            assertTrue(missing.isEmpty(), code + ": brak kluczy " + missing);
            assertTrue(extra.isEmpty(), code + ": nadmiarowe klucze " + extra);
            for (String k : pl.stringPropertyNames()) {
                String v = p.getProperty(k);
                assertFalse(v.trim().isEmpty(), code + ": pusty tekst " + k);
                assertEquals(formats(pl.getProperty(k)), formats(v), code + ": znaczniki formatu w " + k);
            }
        }
    }

    @Test void everyCharacterHasAGlyph() throws Exception {
        for (String code : Lang.CODES) {
            Properties p = read(code);
            for (String k : p.stringPropertyNames()) {
                String v = p.getProperty(k);
                for (int i = 0; i < v.length(); i++) {
                    char c = v.charAt(i);
                    assertTrue(FontAtlas.DEFAULT_CHARS.indexOf(c) >= 0,
                            code + ": znak '" + c + "' (U+" + String.format("%04X", (int) c) + ") w " + k + " nie ma glifu w atlasie");
                }
            }
        }
    }

    @Test void languageSwitchCyclesThroughAllLanguages() {
        assertEquals("en", Lang.next("pl"));
        assertEquals("ru", Lang.next("en"));
        assertEquals("pl", Lang.next("ru"));
        assertEquals("pl", Lang.normalize("xx"));
        assertEquals("ru", Lang.normalize("RU"));
        assertEquals("Русский", Lang.nativeName("ru"));
        try {
            Lang.load("ru");
            assertEquals("ru", Lang.code());
            assertEquals("Ледоруб", Lang.t("item.ICE_AXE.name"));
            assertEquals("Сохранение переименовано", Lang.t("saves.renamed"));
        } finally {
            Lang.load("pl");
        }
    }
}
