package game;

public class Main {

    public static void main(String[] args) {
        // czcionki do UI generujemy przez Java AWT bez otwierania okna AWT
        System.setProperty("java.awt.headless", "true");
        boolean safeMode = false;
        for (String a : args) if (a.equals("--safe-mode")) safeMode = true;
        game.util.GameDirs.ensure();
        Log.init(args);
        Log.info("Katalog danych: " + game.util.GameDirs.root() + (game.util.GameDirs.portable() ? " (tryb przenosny)" : ""));
        try {
            game.modding.Bootstrap.init(safeMode);
        } catch (RuntimeException e) {
            Log.error("Inicjalizacja modow/zasobow nieudana - gra startuje z zasobami bazowymi", e);
        }

        Long seed = null;
        boolean benchmark = false;
        boolean skipIntro = false;
        for (String arg : args) {
            if (arg.equals("--benchmark")) {
                benchmark = true;
            } else if (arg.equals("--no-intro")) {
                skipIntro = true;
            } else if (arg.equals("--safe-mode") || arg.equals("--portable")) {
                // obsluzone wczesniej (--portable: patrz GameDirs / plik portable.flag)
            } else if (seed == null) {
                try {
                    seed = Long.parseLong(arg);
                } catch (NumberFormatException e) {
                    seed = (long) arg.hashCode(); // slowo tez moze byc ziarnem
                }
            }
        }
        try {
            new Game(seed, benchmark, skipIntro).run();
        } catch (Throwable t) {
            Log.error("Krytyczny blad - gra zostanie zamknieta. Dolacz " + Log.path() + " do zgloszenia", t);
            java.nio.file.Path crash = Log.crashReport(t);
            if (crash != null) Log.error("Raport awarii: " + crash);
            System.exit(1);
        }
    }
}
