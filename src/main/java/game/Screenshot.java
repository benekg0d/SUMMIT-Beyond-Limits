package game;

import org.lwjgl.BufferUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.lwjgl.opengl.GL33.*;

/**
 * Zrzut ekranu (F12): screenshots/summit_RRRRMMDD_GGMMSS_seed.png - razem z HUD, jak widzi gracz.
 * 0.3.4: katalog {@code screenshots/} w katalogu danych gry (jak zapisy i logi), a nie w katalogu roboczym.
 */
public final class Screenshot {
    private Screenshot() {}


    /** Zapisuje aktualny back buffer. Zwraca sciezke pliku albo null przy bledzie. */
    public static String save(int width, int height, String tag) {
        try {
            Path dir = game.util.GameDirs.screenshots();
            Files.createDirectories(dir);
            ByteBuffer buf = BufferUtils.createByteBuffer(width * height * 4);
            glPixelStorei(GL_PACK_ALIGNMENT, 1);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, buf);

            BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < height; y++) {                       // OpenGL liczy od dolu
                for (int x = 0; x < width; x++) {
                    int i = ((height - 1 - y) * width + x) * 4;
                    int r = buf.get(i) & 0xFF, g = buf.get(i + 1) & 0xFF, b = buf.get(i + 2) & 0xFF;
                    img.setRGB(x, y, (r << 16) | (g << 8) | b);
                }
            }
            String name = "summit_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
                    + (tag == null || tag.isEmpty() ? "" : "_" + tag) + ".png";
            File out = dir.resolve(name).toFile();
            ImageIO.write(img, "png", out);
            return out.getPath();
        } catch (IOException | RuntimeException e) {
            Log.error("Nie mozna zapisac zrzutu ekranu", e);
            return null;
        }
    }
}
