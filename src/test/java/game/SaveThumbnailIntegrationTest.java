package game;

import game.save.SaveStore;
import game.save.Thumbnail;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 0.3.4: SaveGame zapisuje miniature z sesji (takze w tle) i wczytanie dziala z miniatura i bez niej. */
public class SaveThumbnailIntegrationTest {
    private Path root;

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); }
    @AfterEach void tearDown() { TestSupport.cleanup(root); }

    private static Thumbnail.Image gray() {
        int[] px = new int[Thumbnail.W * Thumbnail.H];
        java.util.Arrays.fill(px, 0xFF808080);
        return new Thumbnail.Image(Thumbnail.W, Thumbnail.H, px);
    }

    @Test void saveWithoutAndWithThumbnail() throws Exception {
        Settings st = new Settings();
        Session s = new Session(7L, st, Float.NaN, Float.NaN);
        assertTrue(SaveGame.save(s, null));
        SaveStore.Info i = SaveStore.list().get(0);
        assertFalse(i.hasThumbnail, "brak klatki = brak miniatury");

        s.thumbnail = gray();
        java.util.concurrent.CompletableFuture<Boolean> done = new java.util.concurrent.CompletableFuture<>();
        SaveGame.saveAsync(s, null, done::complete);
        assertTrue(done.get(30, java.util.concurrent.TimeUnit.SECONDS));
        i = SaveStore.list().get(0);
        assertTrue(i.hasThumbnail);
        Thumbnail.Image back = Thumbnail.read(i.dir);
        assertNotNull(back);
        assertEquals(0xFF808080, back.argb[123]);

        Session loaded = SaveGame.load(st, s.saveId);
        assertNotNull(loaded, SaveGame.consumeError());
        assertEquals(7L, loaded.seed);
    }
}
