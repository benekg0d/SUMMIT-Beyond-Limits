package game;

import game.util.GameDirs;
import game.util.SafeFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Wspolne narzedzia testow: izolowany katalog danych, bez dostepu do prawdziwych zapisow uzytkownika. */
public final class TestSupport {
    private TestSupport() {}

    public static Path tempRoot() {
        try {
            Path p = Files.createTempDirectory("summit-test");
            GameDirs.setRoot(p);
            GameDirs.ensure();
            return p;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void cleanup(Path p) {
        try { if (p != null) SafeFiles.deleteRecursive(p); } catch (IOException ignored) { }
    }

    public static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
