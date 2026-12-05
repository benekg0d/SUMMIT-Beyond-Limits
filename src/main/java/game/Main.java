package game;

public class Main {

    public static void main(String[] args) {
        // czcionki do UI generujemy przez Java AWT bez otwierania okna AWT
        System.setProperty("java.awt.headless", "true");

        Long seed = null;
        if (args.length > 0) {
            try {
                seed = Long.parseLong(args[0]);
            } catch (NumberFormatException e) {
                seed = (long) args[0].hashCode(); // slowo tez moze byc ziarnem
            }
        }
        new Game(seed).run();
    }
}
