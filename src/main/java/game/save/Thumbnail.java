package game.save;

import game.resources.ResourceManager;
import game.util.SafeFiles;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Miniatura zapisu {@code thumbnail.png} (0.3.4): klatka sceny 3D (bez HUD) zmniejszona do {@value #W}x{@value #H}.
 * Ta klasa nie uzywa OpenGL - dostaje piksele odczytane z bufora ramki (RGBA, wiersze od dolu, jak glReadPixels).
 * Miniatura nie jest czescia sum kontrolnych zapisu: jej brak lub uszkodzenie nie blokuje wczytania gry.
 */
public final class Thumbnail {
    private Thumbnail() {}

    public static final int W = 320, H = 180;
    public static final String FILE = "thumbnail.png";
    /** Limity przy odczycie (plik jest w katalogu uzytkownika - traktujemy go jak niezaufany). */
    public static final long MAX_BYTES = 1024 * 1024;
    public static final int MAX_DIM = 640;

    /** Obraz ARGB (wiersze od gory). */
    public static final class Image {
        public final int w, h;
        public final int[] argb;
        public Image(int w, int h, int[] argb) { this.w = w; this.h = h; this.argb = argb; }
    }

    /**
     * Zmniejsza klatke RGBA (wiersze od dolu) do {@code dw}x{@code dh} z przycieciem do proporcji docelowych
     * (srodek kadru) i usrednianiem blokow pikseli (bez aliasingu). Kanal alfa ignorowany.
     */
    public static Image downscale(byte[] rgba, int sw, int sh, int dw, int dh) {
        if (sw <= 0 || sh <= 0 || rgba == null || rgba.length < sw * sh * 4) throw new IllegalArgumentException("zly rozmiar klatki");
        // przyciecie do proporcji dw:dh
        float target = (float) dw / dh, src = (float) sw / sh;
        int cw = sw, ch = sh, cx = 0, cy = 0;
        if (src > target) { cw = Math.max(1, Math.round(sh * target)); cx = (sw - cw) / 2; }
        else if (src < target) { ch = Math.max(1, Math.round(sw / target)); cy = (sh - ch) / 2; }
        int[] out = new int[dw * dh];
        for (int y = 0; y < dh; y++) {
            // wiersz docelowy y (od gory) = wiersze zrodla od dolu: odwracamy
            int y0 = cy + (int) ((long) y * ch / dh), y1 = Math.max(y0 + 1, cy + (int) ((long) (y + 1) * ch / dh));
            for (int x = 0; x < dw; x++) {
                int x0 = cx + (int) ((long) x * cw / dw), x1 = Math.max(x0 + 1, cx + (int) ((long) (x + 1) * cw / dw));
                long r = 0, g = 0, b = 0;
                int n = 0;
                for (int yy = y0; yy < y1; yy++) {
                    int row = (sh - 1 - yy) * sw;
                    for (int xx = x0; xx < x1; xx++) {
                        int i = (row + xx) * 4;
                        r += rgba[i] & 0xFF;
                        g += rgba[i + 1] & 0xFF;
                        b += rgba[i + 2] & 0xFF;
                        n++;
                    }
                }
                out[y * dw + x] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            }
        }
        return new Image(dw, dh, out);
    }

    /** Koduje miniature do PNG. */
    public static byte[] encodePng(Image img) throws IOException {
        BufferedImage bi = new BufferedImage(img.w, img.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, img.w, img.h, img.argb, 0, img.w);
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        if (!ImageIO.write(bi, "png", out)) throw new IOException("brak kodera PNG");
        return out.toByteArray();
    }

    /** Odczytuje miniature z katalogu zapisu (z limitami). Null, gdy brak albo plik niepoprawny. */
    public static Image read(Path saveDir) {
        Path f = saveDir.resolve(FILE);
        if (!Files.isRegularFile(f)) return null;
        try {
            if (Files.size(f) > MAX_BYTES) return null;
            ResourceManager.Image im = ResourceManager.decodeImage(SafeFiles.readLimited(f, MAX_BYTES));
            if (im.w > MAX_DIM || im.h > MAX_DIM) return null;
            return new Image(im.w, im.h, im.argb);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Czy katalog zapisu ma miniature (plik w limicie rozmiaru). */
    public static boolean exists(Path saveDir) {
        Path f = saveDir.resolve(FILE);
        try { return Files.isRegularFile(f) && Files.size(f) <= MAX_BYTES; } catch (IOException e) { return false; }
    }
}
