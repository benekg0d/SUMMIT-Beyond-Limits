package game.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Katalogi danych uzytkownika (0.3.2). Domyslnie:
 * <ul>
 * <li>Windows: %APPDATA%/StiffSocksStudio/SUMMIT</li>
 * <li>macOS: ~/Library/Application Support/StiffSocksStudio/SUMMIT</li>
 * <li>Linux: $XDG_DATA_HOME (lub ~/.local/share)/StiffSocksStudio/SUMMIT</li>
 * </ul>
 * Tryb przenosny: plik {@code portable.flag} w katalogu roboczym albo {@code -Dsummit.portable=true}
 * (dane w ./SUMMIT). {@code -Dsummit.home=SCIEZKA} wymusza dowolny katalog (testy). Aktualizacja i
 * reinstalacja gry nie dotykaja tego katalogu - leza w nim zapisy, ustawienia i mody.
 */
public final class GameDirs {
    private GameDirs() {}

    private static Path root;

    public static synchronized Path root() {
        if (root == null) root = resolve();
        return root;
    }

    /** Tylko dla testow: ustawia katalog glowny. */
    public static synchronized void setRoot(Path p) { root = p.toAbsolutePath().normalize(); }

    private static Path resolve() {
        String forced = System.getProperty("summit.home");
        if (forced != null && !forced.isEmpty()) return Paths.get(forced).toAbsolutePath().normalize();
        if (Boolean.getBoolean("summit.portable") || Files.exists(Paths.get("portable.flag"))) {
            return Paths.get("SUMMIT").toAbsolutePath().normalize();
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        String home = System.getProperty("user.home", ".");
        if (os.contains("win")) {
            String appdata = System.getenv("APPDATA");
            Path base = appdata != null && !appdata.isEmpty() ? Paths.get(appdata) : Paths.get(home, "AppData", "Roaming");
            return base.resolve("StiffSocksStudio").resolve("SUMMIT");
        }
        if (os.contains("mac")) return Paths.get(home, "Library", "Application Support", "StiffSocksStudio", "SUMMIT");
        String xdg = System.getenv("XDG_DATA_HOME");
        Path base = xdg != null && !xdg.isEmpty() ? Paths.get(xdg) : Paths.get(home, ".local", "share");
        return base.resolve("StiffSocksStudio").resolve("SUMMIT");
    }

    public static boolean portable() {
        return Boolean.getBoolean("summit.portable") || Files.exists(Paths.get("portable.flag"));
    }

    public static Path data() { return root().resolve("data"); }
    public static Path assets() { return root().resolve("assets"); }
    public static Path localization() { return root().resolve("localization"); }
    public static Path mods() { return root().resolve("mods"); }
    public static Path resourcePacks() { return root().resolve("resourcepacks"); }
    public static Path config() { return root().resolve("config"); }
    public static Path saves() { return root().resolve("saves"); }
    public static Path screenshots() { return root().resolve("screenshots"); }
    public static Path logs() { return root().resolve("logs"); }
    public static Path crashReports() { return root().resolve("crash-reports"); }

    /** Tworzy pelna strukture katalogow (bezpieczne do wielokrotnego wywolania). */
    public static void ensure() {
        String[] dirs = {"data/items", "data/equipment", "data/survival", "data/recipes", "data/regions",
                "assets/textures", "assets/models", "assets/sounds", "assets/fonts",
                "localization", "mods", "resourcepacks", "config", "saves", "screenshots", "logs", "crash-reports"};
        for (String d : dirs) {
            try { Files.createDirectories(root().resolve(d)); }
            catch (IOException e) { System.err.println("Nie mozna utworzyc katalogu " + d + ": " + e.getMessage()); }
        }
    }

    /** Otwiera katalog w menedzerze plikow systemu (Windows: explorer, macOS: open, Linux: xdg-open). Zwraca false przy bledzie. */
    public static boolean open(Path dir) {
        try {
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase();
            String cmd = os.contains("win") ? "explorer" : os.contains("mac") ? "open" : "xdg-open";
            new ProcessBuilder(cmd, dir.toString()).redirectErrorStream(true).start();
            return true;
        } catch (IOException | RuntimeException e) {
            System.err.println("Nie mozna otworzyc katalogu " + dir + ": " + e.getMessage());
            return false;
        }
    }
}
