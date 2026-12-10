package game.save;

import game.TestSupport;
import game.util.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 0.3.4: miniatura zapisu - zmniejszanie klatki, zapis/odczyt, kopie zapasowe, odpornosc na uszkodzenia. */
public class ThumbnailTest {
    private Path root;

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); }
    @AfterEach void tearDown() { TestSupport.cleanup(root); }

    /** Klatka RGBA od dolu: gorna polowa obrazu czerwona, dolna niebieska. */
    private static byte[] frame(int w, int h) {
        byte[] b = new byte[w * h * 4];
        for (int y = 0; y < h; y++) {               // y = wiersz od dolu (jak glReadPixels)
            boolean top = y >= h / 2;
            for (int x = 0; x < w; x++) {
                int i = (y * w + x) * 4;
                b[i] = (byte) (top ? 255 : 0);
                b[i + 1] = 0;
                b[i + 2] = (byte) (top ? 0 : 255);
                b[i + 3] = (byte) 255;
            }
        }
        return b;
    }

    @Test void downscaleFlipsRowsAndKeepsColors() {
        Thumbnail.Image t = Thumbnail.downscale(frame(1280, 720), 1280, 720, Thumbnail.W, Thumbnail.H);
        assertEquals(320, t.w);
        assertEquals(180, t.h);
        assertEquals(0xFFFF0000, t.argb[0], "gora obrazu = gorna polowa klatki");
        assertEquals(0xFF0000FF, t.argb[t.argb.length - 1], "dol obrazu = dolna polowa klatki");
    }

    @Test void downscaleCropsOtherAspectRatios() {
        // 4:3 -> przyciecie wierszy (gora i dol), srodek kadru zostaje
        Thumbnail.Image t = Thumbnail.downscale(frame(800, 600), 800, 600, 320, 180);
        assertEquals(320 * 180, t.argb.length);
        // 21:9 -> przyciecie kolumn; tez dziala dla bardzo malych klatek
        Thumbnail.Image s = Thumbnail.downscale(frame(7, 3), 7, 3, 320, 180);
        assertEquals(320 * 180, s.argb.length);
        assertThrows(IllegalArgumentException.class, () -> Thumbnail.downscale(new byte[10], 100, 100, 320, 180));
    }

    private static Map<String, Map<String, Object>> docs() {
        Map<String, Map<String, Object>> d = new LinkedHashMap<>();
        d.put("world.json", Json.obj("seed", "1"));
        return d;
    }

    @Test void thumbnailIsWrittenKeptAndBackedUp() throws Exception {
        Path d = SaveStore.dir("expedition_001");
        Thumbnail.Image img = Thumbnail.downscale(frame(640, 360), 640, 360, Thumbnail.W, Thumbnail.H);
        byte[] png = Thumbnail.encodePng(img);
        assertTrue(png.length < Thumbnail.MAX_BYTES);
        Map<String, Object> meta = new LinkedHashMap<>(Json.obj("name", "Test", "savedAt", "2026-12-10 20:00:00"));
        SaveStore.write(d, docs(), meta, png);

        SaveStore.Info info = SaveStore.info("expedition_001", d);
        assertTrue(info.hasThumbnail);
        Thumbnail.Image back = Thumbnail.read(d);
        assertNotNull(back);
        assertEquals(320, back.w);
        assertEquals(0xFFFF0000, back.argb[0]);

        // zapis bez nowej miniatury: poprzednia zostaje, zapis wczytuje sie poprawnie, kopia zawiera miniature
        SaveStore.write(d, docs(), meta, null);
        assertTrue(Thumbnail.exists(d));
        assertEquals(SaveStore.Status.OK, SaveStore.read(d).status);
        assertTrue(Files.exists(d.resolve("backups/gen-1/" + Thumbnail.FILE)));
        Json.Obj m = new Json.Obj(Json.parseObject(Files.readString(d.resolve(SaveStore.META))));
        assertEquals(1, m.obj("thumbnail").lng("generation", -1), "miniatura z generacji 1");
    }

    @Test void brokenOrOversizedThumbnailDoesNotBreakTheSave() throws Exception {
        Path d = SaveStore.dir("expedition_002");
        SaveStore.write(d, docs(), new LinkedHashMap<>(Json.obj("name", "X")), "nie png".getBytes());
        assertNull(Thumbnail.read(d), "uszkodzona miniatura = brak miniatury");
        assertEquals(SaveStore.Status.OK, SaveStore.read(d).status, "zapis wczytuje sie mimo zlej miniatury");

        Files.write(d.resolve(Thumbnail.FILE), new byte[(int) Thumbnail.MAX_BYTES + 10]);
        assertFalse(SaveStore.info("expedition_002", d).hasThumbnail);
        assertNull(Thumbnail.read(d));

        // za duze wymiary (np. podmieniony plik 1000x10)
        java.awt.image.BufferedImage big = new java.awt.image.BufferedImage(1000, 10, java.awt.image.BufferedImage.TYPE_INT_RGB);
        javax.imageio.ImageIO.write(big, "png", d.resolve(Thumbnail.FILE).toFile());
        assertNull(Thumbnail.read(d));
    }
}
