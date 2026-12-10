package game;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Dziennik gry: logs/latest.log (poprzedni uruchomiony zapis trafia do logs/previous.log).
 * Wszystko, co gra wypisuje na System.out / System.err (w tym wyjatki i bledy shaderow),
 * trafia rowniez do pliku, a nieprzechwycone wyjatki sa zapisywane ze stosem wywolan.
 * Tester dolacza logs/latest.log do zgloszenia.
 */
public final class Log {
    private Log() {}

    private static Path dir() { return game.util.GameDirs.logs(); }
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static boolean ready;

    private static final class Tee extends OutputStream {
        private final OutputStream a, b;
        Tee(OutputStream a, OutputStream b) { this.a = a; this.b = b; }
        @Override public void write(int v) throws IOException { a.write(v); b.write(v); }
        @Override public void write(byte[] buf, int off, int len) throws IOException { a.write(buf, off, len); b.write(buf, off, len); }
        @Override public void flush() throws IOException { a.flush(); b.flush(); }
    }

    public static synchronized void init(String[] args) {
        if (ready) return;
        try {
            Files.createDirectories(dir());
            Path latest = dir().resolve("latest.log");
            if (Files.exists(latest)) Files.move(latest, dir().resolve("previous.log"), StandardCopyOption.REPLACE_EXISTING);
            PrintStream file = new PrintStream(Files.newOutputStream(latest), true, "UTF-8");
            System.setOut(new PrintStream(new Tee(System.out, file), true, "UTF-8"));
            System.setErr(new PrintStream(new Tee(System.err, file), true, "UTF-8"));
            ready = true;
        } catch (IOException e) {
            System.err.println("Nie mozna utworzyc logs/latest.log: " + e.getMessage());
        }
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> error("Nieprzechwycony wyjatek w watku \"" + t.getName() + "\"", e));

        info("SUMMIT: Beyond Limits " + Version.GAME + " (generator swiata " + Version.WORLD_GEN + ", format zapisu " + Version.SAVE_FORMAT + ")");
        info("Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + "), "
                + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
        info("Pamiec JVM: max " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB, procesory: " + Runtime.getRuntime().availableProcessors());
        info("Katalog roboczy: " + Paths.get("").toAbsolutePath() + ", argumenty: " + String.join(" ", args));
    }

    public static void info(String msg) { line("INFO ", msg); }

    public static void warn(String msg) { line("WARN ", msg); }

    public static void error(String msg) { line("ERROR", msg); }

    /** Komunikat walidacji danych w formacie dziennika: {@code [czas] [WARN ] [KATEGORIA] zrodlo: pole: przyczyna}. */
    public static void diag(game.util.Diagnostic d) {
        String text = "[" + d.category + "] " + d.message();
        switch (d.level) {
            case ERROR: error(text); break;
            case WARNING: warn(text); break;
            default: info(text);
        }
    }

    public static void error(String msg, Throwable t) {
        line("ERROR", msg + ": " + t);
        t.printStackTrace(System.err);
    }

    private static void line(String level, String msg) {
        String text = "[" + LocalDateTime.now().format(TIME) + "] [" + level + "] " + msg;
        if (level.startsWith("ERROR") || level.startsWith("WARN")) System.err.println(text);
        else System.out.println(text);
    }

    /** Zapisuje raport awarii (crash-reports/crash-DATA.txt) i zwraca jego sciezke albo null. */
    public static Path crashReport(Throwable t) {
        try {
            Path d = game.util.GameDirs.crashReports();
            Files.createDirectories(d);
            Path f = d.resolve("crash-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            String text = "SUMMIT: Beyond Limits " + Version.GAME + "\nJava " + System.getProperty("java.version") + ", "
                    + System.getProperty("os.name") + "\nMody: " + game.modding.ModManager.requiredMods() + "\n\n" + sw;
            Files.write(f, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return f;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Sciezka biezacego logu (do komunikatow w grze). */
    public static String path() { return dir().resolve("latest.log").toString(); }
}
