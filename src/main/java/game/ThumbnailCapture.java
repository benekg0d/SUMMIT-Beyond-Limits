package game;

import game.save.Thumbnail;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33.*;

/**
 * Przechwycenie klatki do miniatury zapisu (0.3.4). Wywolywac na watku renderujacym PO narysowaniu sceny 3D
 * (po post-processingu), a PRZED HUD/menu - wtedy miniatura nie zawiera interfejsu. Koszt: jeden glReadPixels
 * calego bufora (kilka ms) + zmniejszanie na CPU; robione tylko przy zapisie i przy wejsciu do pauzy.
 */
public final class ThumbnailCapture {
    private ByteBuffer buf;
    private byte[] bytes;

    /** Odczytuje biezacy bufor ramki (domyslny framebuffer) i zwraca miniature albo null przy bledzie. */
    public Thumbnail.Image capture(int width, int height) {
        if (width <= 0 || height <= 0) return null;
        try {
            int n = width * height * 4;
            if (buf == null || buf.capacity() < n) {
                buf = BufferUtils.createByteBuffer(n);
                bytes = new byte[n];
            }
            buf.clear();
            glPixelStorei(GL_PACK_ALIGNMENT, 1);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, buf);
            buf.get(bytes, 0, n);
            return Thumbnail.downscale(bytes, width, height, Thumbnail.W, Thumbnail.H);
        } catch (RuntimeException e) {
            Log.warn("Miniatura zapisu: nie mozna odczytac klatki: " + e.getMessage());
            return null;
        }
    }

    /** Zwalnia bufory (duze przy 4K). */
    public void release() {
        buf = null;
        bytes = null;
    }
}
