package game;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;

/** Zapis i odczyt gry: saves/slot1.properties (czytelny plik tekstowy). */
public final class SaveGame {

    private static final Path DIR = Paths.get("saves");
    private static final Path FILE = DIR.resolve("slot1.properties");
    private static final int VERSION = 1;

    private SaveGame() {}

    public static boolean exists() {
        return Files.exists(FILE);
    }

    public static boolean save(Session s, Camera cam) {
        Properties p = new Properties();
        p.setProperty("version", String.valueOf(VERSION));
        p.setProperty("seed", String.valueOf(s.seed));
        p.setProperty("x", String.valueOf(s.player.getX()));
        p.setProperty("z", String.valueOf(s.player.getZ()));
        p.setProperty("yaw", String.valueOf(cam.getYaw()));
        p.setProperty("pitch", String.valueOf(cam.getPitch()));
        p.setProperty("playTime", String.valueOf(s.playTime));
        p.setProperty("savedAt", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        p.setProperty("altitude", String.valueOf(Math.round(s.player.getAltitudeMeters())));

        Vitals v = s.vitals;
        p.setProperty("stamina", String.valueOf(v.getStamina()));
        p.setProperty("oxygen", String.valueOf(v.getOxygen()));
        p.setProperty("bodyTemp", String.valueOf(v.getBodyTemp()));
        p.setProperty("hydration", String.valueOf(v.getHydration()));
        p.setProperty("calories", String.valueOf(v.getCalories()));
        p.setProperty("acclimatization", String.valueOf(v.getAcclimatization()));
        p.setProperty("waterSips", String.valueOf(v.getWaterSips()));
        p.setProperty("foodBars", String.valueOf(v.getFoodBars()));

        p.setProperty("weather", s.weather.getType().name());
        p.setProperty("weatherLeft", String.valueOf(s.weather.getTimeLeft()));
        p.setProperty("windFrom", String.valueOf(s.weather.getWindFromDeg()));

        try {
            Files.createDirectories(DIR);
            try (OutputStream out = Files.newOutputStream(FILE)) {
                p.store(out, "SUMMIT: Beyond Limits - zapis gry");
            }
            return true;
        } catch (IOException e) {
            System.err.println("Blad zapisu: " + e.getMessage());
            return false;
        }
    }

    private static Properties read() {
        if (!exists()) return null;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(FILE)) {
            p.load(in);
            return p;
        } catch (IOException e) {
            System.err.println("Blad odczytu zapisu: " + e.getMessage());
            return null;
        }
    }

    /** Krotki opis zapisu do menu, np. "5 120 m | 1h 05m | 2026-12-04 18:30" (albo null). */
    public static String describe() {
        Properties p = read();
        if (p == null) return null;
        try {
            int t = Math.round(Float.parseFloat(p.getProperty("playTime", "0")));
            String time = t >= 3600 ? (t / 3600) + "h " + String.format("%02d", (t / 60) % 60) + "m"
                    : (t / 60) + "m " + String.format("%02d", t % 60) + "s";
            return p.getProperty("altitude", "?") + " m n.p.m.  |  " + time + "  |  " + p.getProperty("savedAt", "");
        } catch (NumberFormatException e) {
            return "Uszkodzony zapis";
        }
    }

    /** Wczytuje sesje z pliku albo zwraca null przy bledzie. Kamera dostaje yaw/pitch z Session. */
    public static Session load(Settings settings) {
        Properties p = read();
        if (p == null) return null;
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
                    Integer.parseInt(p.getProperty("foodBars", "3")));
            Weather.Type type = Weather.Type.valueOf(p.getProperty("weather", "CLEAR"));
            s.weather.load(type, Float.parseFloat(p.getProperty("weatherLeft", "120")),
                    Float.parseFloat(p.getProperty("windFrom", "300")));
            return s;
        } catch (RuntimeException e) {     // NumberFormatException, IllegalArgumentException, NPE
            System.err.println("Uszkodzony zapis: " + e);
            return null;
        }
    }
}
