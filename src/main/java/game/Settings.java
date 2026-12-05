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

    private static final Path FILE = Paths.get("settings.properties");

    public void load() {
        if (!Files.exists(FILE)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(FILE)) {
            p.load(in);
        } catch (IOException e) {
            System.err.println("Nie mozna wczytac opcji: " + e.getMessage());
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
        try (OutputStream out = Files.newOutputStream(FILE)) {
            p.store(out, "SUMMIT: Beyond Limits - opcje");
        } catch (IOException e) {
            System.err.println("Nie mozna zapisac opcji: " + e.getMessage());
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
