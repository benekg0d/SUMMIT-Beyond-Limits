package game;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** Opcje gry zapisywane w settings.properties (obok pliku uruchomieniowego). */
public class Settings {

    public float mouseSensitivity = 0.10f;   // stopni / piksel
    public float fov = 75f;
    public int viewDistance = World.DEFAULT_LOAD_RADIUS;   // w chunkach
    public float cameraEffects = 1.0f;       // bujanie, wstrzasy, FOV (0 = wylaczone)
    public float screenEffects = 1.0f;       // winieta, szron, rozmycie, aberracja
    public float uiScale = 1.0f;
    public boolean vsync = true;
    public boolean fullscreen = false;
    public boolean showDebug = false;

    // --- interfejs (0.2.4)
    public String language = "pl";           // pl | en (domyslnie polski)
    public int autosaveMinutes = 5;          // 0 = wylaczony
    public boolean showIntro = true;         // sekwencja startowa (Esc ja pomija)

    // --- jakosc grafiki (0.2.2)
    public float particleDensity = 1.0f;     // 0 = bez czastek, 1 = standard, 1.5 = maks.
    public boolean windAnimation = true;     // ruch lin, flag, mostow i drzew na wietrze (vertex shader)
    public float iceDetail = 1.0f;           // zasieg wzoru lodu/sniegu w shaderze: 0 = wylaczony, 1 = standard

    public static final String[] PRESET_NAMES = {"Niska", "Średnia", "Wysoka", "Ultra"};
    private static final int[] PRESET_VIEW = {8, 11, 14, 20};
    private static final float[] PRESET_PARTICLES = {0.35f, 0.7f, 1.0f, 1.5f};
    private static final float[] PRESET_ICE = {0f, 0.6f, 1.0f, 1.5f};
    private static final boolean[] PRESET_WIND = {false, true, true, true};

    /** Indeks presetu pasujacego do biezacych opcji albo -1 (wlasne ustawienia). */
    public int presetIndex() {
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            if (viewDistance == PRESET_VIEW[i] && Math.abs(particleDensity - PRESET_PARTICLES[i]) < 0.03f
                    && Math.abs(iceDetail - PRESET_ICE[i]) < 0.05f && windAnimation == PRESET_WIND[i]) return i;
        }
        return -1;
    }

    public String presetName() {
        int i = presetIndex();
        return i < 0 ? "Własna" : PRESET_NAMES[i];
    }

    public void applyPreset(int i) {
        i = Math.floorMod(i, PRESET_NAMES.length);
        viewDistance = PRESET_VIEW[i];
        particleDensity = PRESET_PARTICLES[i];
        iceDetail = PRESET_ICE[i];
        windAnimation = PRESET_WIND[i];
    }

    /** Nastepny preset po biezacym (z "Wlasnej" przechodzi do Sredniej). */
    public void cyclePreset() {
        int i = presetIndex();
        applyPreset(i < 0 ? 1 : i + 1);
    }

    private static Path file() { return game.util.GameDirs.config().resolve("settings.properties"); }
    private static final Path LEGACY_FILE = Paths.get("settings.properties");

    public void load() {
        Path f = file();
        if (!Files.exists(f) && Files.exists(LEGACY_FILE)) f = LEGACY_FILE;     // opcje z wersji <= 0.3.1 (obok gry)
        if (!Files.exists(f)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(f)) {
            p.load(in);
        } catch (IOException e) {
            Log.warn("Nie mozna wczytac opcji: " + e.getMessage());
            return;
        }
        mouseSensitivity = f(p, "mouseSensitivity", mouseSensitivity, 0.02f, 0.4f);
        fov = f(p, "fov", fov, 55f, 110f);
        viewDistance = Math.round(f(p, "viewDistance", viewDistance, 6f, 20f));
        cameraEffects = f(p, "cameraEffects", cameraEffects, 0f, 1.5f);
        screenEffects = f(p, "screenEffects", screenEffects, 0f, 1.5f);
        uiScale = f(p, "uiScale", uiScale, 0.7f, 1.6f);
        vsync = Boolean.parseBoolean(p.getProperty("vsync", String.valueOf(vsync)));
        fullscreen = Boolean.parseBoolean(p.getProperty("fullscreen", String.valueOf(fullscreen)));
        showDebug = Boolean.parseBoolean(p.getProperty("showDebug", String.valueOf(showDebug)));
        particleDensity = f(p, "particleDensity", particleDensity, 0f, 1.5f);
        windAnimation = Boolean.parseBoolean(p.getProperty("windAnimation", String.valueOf(windAnimation)));
        iceDetail = f(p, "iceDetail", iceDetail, 0f, 1.5f);
        language = "en".equalsIgnoreCase(p.getProperty("language", language)) ? "en" : "pl";
        showIntro = Boolean.parseBoolean(p.getProperty("showIntro", String.valueOf(showIntro)));
        autosaveMinutes = Math.round(f(p, "autosaveMinutes", autosaveMinutes, 0f, 30f));
    }

    public void save() {
        Properties p = new Properties();
        p.setProperty("mouseSensitivity", String.valueOf(mouseSensitivity));
        p.setProperty("fov", String.valueOf(fov));
        p.setProperty("viewDistance", String.valueOf(viewDistance));
        p.setProperty("cameraEffects", String.valueOf(cameraEffects));
        p.setProperty("screenEffects", String.valueOf(screenEffects));
        p.setProperty("uiScale", String.valueOf(uiScale));
        p.setProperty("vsync", String.valueOf(vsync));
        p.setProperty("fullscreen", String.valueOf(fullscreen));
        p.setProperty("showDebug", String.valueOf(showDebug));
        p.setProperty("particleDensity", String.valueOf(particleDensity));
        p.setProperty("windAnimation", String.valueOf(windAnimation));
        p.setProperty("iceDetail", String.valueOf(iceDetail));
        p.setProperty("language", language);
        p.setProperty("showIntro", String.valueOf(showIntro));
        p.setProperty("autosaveMinutes", String.valueOf(autosaveMinutes));
        try {
            Files.createDirectories(file().getParent());
        } catch (IOException e) {
            Log.warn("Nie mozna utworzyc katalogu konfiguracji: " + e.getMessage());
        }
        try (OutputStream out = Files.newOutputStream(file())) {
            p.store(out, "SUMMIT: Beyond Limits - opcje");
        } catch (IOException e) {
            Log.warn("Nie mozna zapisac opcji: " + e.getMessage());
        }
    }

    private static float f(Properties p, String key, float def, float lo, float hi) {
        try {
            float v = Float.parseFloat(p.getProperty(key, String.valueOf(def)));
            return Math.max(lo, Math.min(hi, v));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
