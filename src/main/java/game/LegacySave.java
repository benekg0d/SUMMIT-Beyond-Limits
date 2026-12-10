package game;

import game.save.SaveStore;
import game.util.GameDirs;
import game.util.SafeFiles;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Import zapisu z 0.3.1 ({@code saves/slot1.properties}) do formatu JSON 0.3.2.
 * Oryginal NIGDY nie jest usuwany: po udanym imporcie jest kopiowany do {@code backups/slot1.properties.0.3.1}
 * nowego zapisu i przemianowywany na {@code slot1.properties.imported}. Zapis z innym generatorem swiata
 * (inny teren) nie jest wczytywany na sile - zostaje nietkniety.
 */
public final class LegacySave {
    private LegacySave() {}

    private static String lastError;
    public static String consumeError() { String e = lastError; lastError = null; return e; }

    /** Szuka plikow slot1.properties w katalogu uzytkownika i (stara lokalizacja) w ./saves. */
    public static List<Path> find() {
        List<Path> out = new ArrayList<>();
        Path a = GameDirs.saves().resolve("slot1.properties");
        Path b = Paths.get("saves", "slot1.properties").toAbsolutePath().normalize();
        if (Files.isRegularFile(a)) out.add(a);
        if (Files.isRegularFile(b) && !b.equals(a.toAbsolutePath().normalize())) out.add(b);
        return out;
    }

    public static Properties read(Path file) throws IOException {
        Properties p = new Properties();
        byte[] data = SafeFiles.readLimited(file, 8L * 1024 * 1024);
        try (InputStream in = new java.io.ByteArrayInputStream(data)) { p.load(in); }
        return p;
    }

    /** Opis do menu (np. "5 120 m | 2026-12-04 18:30") albo komunikat o niezgodnosci. */
    public static String describe(Path file) {
        try {
            Properties p = read(file);
            int gen = genOf(p);
            String s = p.getProperty("altitude", "?") + " m n.p.m.  |  " + p.getProperty("savedAt", "") + "  |  wersja " + p.getProperty("gameVersion", "0.3.x");
            if (gen != Version.WORLD_GEN) s += "  |  INNY GENERATOR ŚWIATA (" + gen + ") - nie do wczytania";
            return s;
        } catch (IOException | RuntimeException e) {
            return "Uszkodzony zapis 0.3.1";
        }
    }

    private static int genOf(Properties p) {
        try { return Integer.parseInt(p.getProperty("worldGen", "1")); } catch (NumberFormatException e) { return -1; }
    }

    /** Buduje sesje z zapisu 0.3.1 (bez zapisywania). Null przy bledzie - powod w {@link #consumeError()}. */
    public static Session load(Path file, Settings settings) {
        Properties p;
        try {
            p = read(file);
        } catch (IOException e) {
            lastError = "Nie mozna odczytac " + file.getFileName() + ": " + e.getMessage();
            return null;
        }
        int gen = genOf(p);
        if (gen != Version.WORLD_GEN) {
            lastError = "Zapis 0.3.1 ma inny generator swiata (" + gen + ", obecny " + Version.WORLD_GEN + ") - import pominiety, plik zostaje nietkniety.";
            Log.warn(lastError);
            return null;
        }
        try {
            long seed = Long.parseLong(p.getProperty("seed"));
            float x = Float.parseFloat(p.getProperty("x"));
            float z = Float.parseFloat(p.getProperty("z"));
            Session s = new Session(seed, settings, x, z);
            s.startYaw = Float.parseFloat(p.getProperty("yaw", "0"));
            s.startPitch = Float.parseFloat(p.getProperty("pitch", "0"));
            s.playTime = Float.parseFloat(p.getProperty("playTime", "0"));
            s.vitals.load(
                    Float.parseFloat(p.getProperty("stamina", "100")),
                    Float.parseFloat(p.getProperty("oxygen", "95")),
                    Float.parseFloat(p.getProperty("bodyTemp", "36.6")),
                    Float.parseFloat(p.getProperty("hydration", "100")),
                    Float.parseFloat(p.getProperty("calories", "2400")),
                    Float.parseFloat(p.getProperty("acclimatization", "0")),
                    Integer.parseInt(p.getProperty("waterSips", "5")),
                    Integer.parseInt(p.getProperty("foodBars", "3")),
                    Float.parseFloat(p.getProperty("arms", "100")));
            s.vitals.loadSickness(Float.parseFloat(p.getProperty("acclimAlt", String.valueOf(Vitals.ACCLIM_BASE_M + s.vitals.getAcclimatization() * 4100f))),
                    Float.parseFloat(p.getProperty("ams", "0")));
            s.lastCampX = Float.parseFloat(p.getProperty("lastCampX", String.valueOf(s.baseX)));
            s.lastCampZ = Float.parseFloat(p.getProperty("lastCampZ", String.valueOf(s.baseZ)));
            s.exp.loadLegacy(p, s.world);
            Weather.Type type = Weather.Type.valueOf(p.getProperty("weather", "CLEAR"));
            s.weather.load(type, Float.parseFloat(p.getProperty("weatherLeft", "120")), Float.parseFloat(p.getProperty("windFrom", "300")));
            return s;
        } catch (RuntimeException e) {
            lastError = "Uszkodzony zapis 0.3.1 (" + e + ").";
            Log.warn(lastError);
            return null;
        }
    }

    /**
     * Importuje: wczytuje, zapisuje w nowym formacie jako nowy slot, a oryginal przenosi do kopii.
     * Zwraca sesje albo null.
     */
    public static Session importFile(Path file, Settings settings) {
        Session s = load(file, settings);
        if (s == null) return null;
        s.saveName = "Import 0.3.1";
        if (!SaveGame.save(s, null)) { lastError = "Nie udalo sie zapisac zaimportowanej wyprawy."; return null; }
        try {
            Path backups = SaveStore.dir(s.saveId).resolve("backups");
            Files.createDirectories(backups);
            Files.copy(file, backups.resolve("slot1.properties.0.3.1"), StandardCopyOption.REPLACE_EXISTING);
            Files.move(file, file.resolveSibling("slot1.properties.imported"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Log.warn("Import: nie mozna przeniesc oryginalu (zostaje na miejscu): " + e.getMessage());
        }
        Log.info("Zaimportowano zapis 0.3.1 jako " + s.saveId);
        return s;
    }
}
