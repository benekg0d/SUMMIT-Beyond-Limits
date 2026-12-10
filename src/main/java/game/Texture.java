package game;

import org.lwjgl.BufferUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33.*;

/**
 * Tekstura 2D z zasobow PNG. Dekodowanie (CPU, mozna w watku tla) jest oddzielone od wysylania
 * do GPU (tylko watek renderujacy): {@link #decode} -> {@link Decoded#upload}.
 */
public final class Texture {

    /** Zdekodowany obraz RGBA w pamieci (bez kontekstu OpenGL). */
    public static final class Decoded {
        final int w, h;
        final ByteBuffer pixels;
        final String name;

        Decoded(String name, int w, int h, ByteBuffer pixels) {
            this.name = name;
            this.w = w;
            this.h = h;
            this.pixels = pixels;
        }

        /** Tworzy teksture - wywolywac wylacznie na watku z kontekstem OpenGL. */
        public Texture upload() {
            int id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            glGenerateMipmap(GL_TEXTURE_2D);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            return new Texture(id, w, h);
        }
    }

    private int id;
    private final int width, height;

    private Texture(int id, int width, int height) {
        this.id = id;
        this.width = width;
        this.height = height;
    }

    public int id() { return id; }
    public int width() { return width; }
    public int height() { return height; }
    public float aspect() { return height == 0 ? 1f : (float) width / height; }

    /** Buduje obraz do wyslania na GPU z pikseli ARGB (bezpieczne w dowolnym watku). */
    public static Decoded fromArgb(String name, int w, int h, int[] px) {
        ByteBuffer bb = BufferUtils.createByteBuffer(w * h * 4);
        for (int p : px) {
            bb.put((byte) ((p >> 16) & 0xFF)).put((byte) ((p >> 8) & 0xFF)).put((byte) (p & 0xFF)).put((byte) ((p >>> 24) & 0xFF));
        }
        bb.flip();
        return new Decoded(name, w, h, bb);
    }

    /** Dekoduje PNG z classpath do bufora RGBA (bezpieczne w dowolnym watku). */
    public static Decoded decode(String resource) throws IOException {
        try (InputStream in = Texture.class.getResourceAsStream(resource)) {
            if (in == null) throw new IOException("Brak zasobu: " + resource);
            BufferedImage img = ImageIO.read(in);
            if (img == null) throw new IOException("Nieznany format obrazu: " + resource);
            int w = img.getWidth(), h = img.getHeight();
            int[] px = img.getRGB(0, 0, w, h, null, 0, w);
            ByteBuffer bb = BufferUtils.createByteBuffer(w * h * 4);
            for (int p : px) {
                bb.put((byte) ((p >> 16) & 0xFF)).put((byte) ((p >> 8) & 0xFF)).put((byte) (p & 0xFF)).put((byte) ((p >>> 24) & 0xFF));
            }
            bb.flip();
            return new Decoded(resource, w, h, bb);
        }
    }

    public void dispose() {
        if (id != 0) {
            glDeleteTextures(id);
            id = 0;
        }
    }
}
