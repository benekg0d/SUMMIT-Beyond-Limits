package game;

import org.lwjgl.BufferUtils;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL33.*;

/**
 * Renderer 2D: kolorowe prostokaty, linie, luki, kola oraz tekst z atlasu czcionki
 * generowanego przez Java AWT (pelne polskie znaki). Wspolrzedne sa "wirtualne"
 * (wysokosc 720 * skala uzytkownika), lewy gorny rog = (0, 0).
 */
public class Ui {

    private static final int FLOATS = 8;                 // x y u v r g b a
    private static final int MAX_VERTS = 12000;
    private static final int ATLAS_W = 1024, ATLAS_H = 512;
    private static final int FONT_PX = 44;
    private static final String CHARS;

    static {
        StringBuilder sb = new StringBuilder();
        for (char c = 32; c < 127; c++) sb.append(c);
        sb.append("ąćęłńóśźżĄĆĘŁŃÓŚŹŻ°±·•–—…");
        CHARS = sb.toString();
    }

    private static final class Glyph {
        float u0, v0, u1, v1, w, h, advance, yOff;
    }

    private final Map<Character, Glyph> glyphs = new HashMap<>();
    private float lineHeight;
    private float ascent;

    private Shader shader;
    private int vao, vbo, texture;
    private final FloatBuffer buffer = BufferUtils.createFloatBuffer(MAX_VERTS * FLOATS);
    private int verts = 0;
    private float whiteU, whiteV;

    private int fbW = 1280, fbH = 720;
    private float scale = 1f;

    public void init() {
        buildAtlas();
        shader = new Shader("/shaders/ui.vert", "/shaders/ui.frag");

        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, (long) MAX_VERTS * FLOATS * Float.BYTES, GL_STREAM_DRAW);
        int stride = FLOATS * Float.BYTES;
        glVertexAttribPointer(0, 2, GL_FLOAT, false, stride, 0L);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, stride, 2L * Float.BYTES);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(2, 4, GL_FLOAT, false, stride, 4L * Float.BYTES);
        glEnableVertexAttribArray(2);
        glBindVertexArray(0);
    }

    // ------------------------------------------------------------ atlas czcionki

    private void buildAtlas() {
        BufferedImage img = new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, FONT_PX);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        ascent = fm.getAscent();
        lineHeight = fm.getHeight();

        // biale pole 4x4 w rogu - do prostokatow bez tekstury
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 4, 4);
        whiteU = 2f / ATLAS_W;
        whiteV = 2f / ATLAS_H;

        int pad = 3;
        int x = 8, y = 4;
        int rowH = fm.getHeight() + pad * 2;
        for (int i = 0; i < CHARS.length(); i++) {
            char c = CHARS.charAt(i);
            int adv = fm.charWidth(c);
            int cellW = adv + pad * 2;
            if (x + cellW >= ATLAS_W) {
                x = 8;
                y += rowH;
            }
            g.setColor(Color.WHITE);
            g.drawString(String.valueOf(c), x + pad, y + pad + fm.getAscent());
            Glyph gl = new Glyph();
            gl.u0 = (float) (x + pad) / ATLAS_W;
            gl.v0 = (float) (y + pad) / ATLAS_H;
            gl.u1 = (float) (x + pad + adv) / ATLAS_W;
            gl.v1 = (float) (y + pad + fm.getHeight()) / ATLAS_H;
            gl.w = adv;
            gl.h = fm.getHeight();
            gl.advance = adv;
            glyphs.put(c, gl);
            x += cellW;
        }
        g.dispose();

        int[] pixels = new int[ATLAS_W * ATLAS_H];
        img.getRGB(0, 0, ATLAS_W, ATLAS_H, pixels, 0, ATLAS_W);
        ByteBuffer bb = BufferUtils.createByteBuffer(ATLAS_W * ATLAS_H * 4);
        for (int p : pixels) {
            int a = (p >>> 24) & 0xFF;
            bb.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) a);
        }
        bb.flip();

        texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, ATLAS_W, ATLAS_H, 0, GL_RGBA, GL_UNSIGNED_BYTE, bb);
        glGenerateMipmap(GL_TEXTURE_2D);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }

    // ------------------------------------------------------------ klatka

    /** Rozpoczyna rysowanie 2D. userScale = opcja "skala interfejsu". */
    public void begin(int fbWidth, int fbHeight, float userScale) {
        fbW = fbWidth;
        fbH = fbHeight;
        scale = fbHeight / 720f * userScale;
        verts = 0;
        buffer.clear();
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        shader.bind();
        shader.setVec2("uScreen", fbW, fbH);
        shader.setInt("uTex", 0);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    public void end() {
        flush();
        glDisable(GL_BLEND);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
    }

    /** Szerokosc/wysokosc ekranu w jednostkach wirtualnych. */
    public float vw() { return fbW / scale; }
    public float vh() { return fbH / scale; }
    public float scale() { return scale; }

    private void flush() {
        if (verts == 0) return;
        buffer.flip();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0L, buffer);
        glDrawArrays(GL_TRIANGLES, 0, verts);
        glBindVertexArray(0);
        buffer.clear();
        verts = 0;
    }

    private void v(float x, float y, float u, float vv, float r, float g, float b, float a) {
        if (verts >= MAX_VERTS) flush();
        buffer.put(x * scale).put(y * scale).put(u).put(vv).put(r).put(g).put(b).put(a);
        verts++;
    }

    // ------------------------------------------------------------ kolory

    public static float[] rgba(int argb) {
        return new float[]{((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f,
                (argb & 0xFF) / 255f, ((argb >>> 24) & 0xFF) / 255f};
    }

    /** Pakuje kolor: alfa 0..255 w najwyzszym bajcie. */
    public static int argb(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(((color >>> 24) & 0xFF) * alpha)));
        return (a << 24) | (color & 0xFFFFFF);
    }

    public static int lerp(int c0, int c1, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = Math.round(((c0 >>> 24) & 0xFF) * (1 - t) + ((c1 >>> 24) & 0xFF) * t);
        int r = Math.round(((c0 >> 16) & 0xFF) * (1 - t) + ((c1 >> 16) & 0xFF) * t);
        int g = Math.round(((c0 >> 8) & 0xFF) * (1 - t) + ((c1 >> 8) & 0xFF) * t);
        int b = Math.round((c0 & 0xFF) * (1 - t) + (c1 & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ------------------------------------------------------------ prymitywy

    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        float[] c = rgba(color);
        v(x0, y0, whiteU, whiteV, c[0], c[1], c[2], c[3]);
        v(x1, y1, whiteU, whiteV, c[0], c[1], c[2], c[3]);
        v(x2, y2, whiteU, whiteV, c[0], c[1], c[2], c[3]);
    }

    public void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        triangle(x0, y0, x1, y1, x2, y2, color);
        triangle(x0, y0, x2, y2, x3, y3, color);
    }

    public void rect(float x, float y, float w, float h, int color) {
        quad(x, y, x + w, y, x + w, y + h, x, y + h, color);
    }

    /** Prostokat z gradientem pionowym (gora -> dol). */
    public void rectGradient(float x, float y, float w, float h, int top, int bottom) {
        float[] a = rgba(top), b = rgba(bottom);
        v(x, y, whiteU, whiteV, a[0], a[1], a[2], a[3]);
        v(x + w, y, whiteU, whiteV, a[0], a[1], a[2], a[3]);
        v(x + w, y + h, whiteU, whiteV, b[0], b[1], b[2], b[3]);
        v(x, y, whiteU, whiteV, a[0], a[1], a[2], a[3]);
        v(x + w, y + h, whiteU, whiteV, b[0], b[1], b[2], b[3]);
        v(x, y + h, whiteU, whiteV, b[0], b[1], b[2], b[3]);
    }

    public void rectOutline(float x, float y, float w, float h, float t, int color) {
        rect(x, y, w, t, color);
        rect(x, y + h - t, w, t, color);
        rect(x, y + t, t, h - 2 * t, color);
        rect(x + w - t, y + t, t, h - 2 * t, color);
    }

    public void line(float x0, float y0, float x1, float y1, float thickness, int color) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) return;
        float nx = -dy / len * thickness * 0.5f, ny = dx / len * thickness * 0.5f;
        quad(x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, color);
    }

    public void disc(float cx, float cy, float r, int color) {
        int seg = Math.max(8, Math.min(40, (int) (r * 1.5f) + 8));
        for (int i = 0; i < seg; i++) {
            float a0 = (float) (2 * Math.PI * i / seg), a1 = (float) (2 * Math.PI * (i + 1) / seg);
            triangle(cx, cy, cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r,
                    cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r, color);
        }
    }

    /** Luk: kat 0 = gora, rosnie zgodnie z ruchem wskazowek zegara (stopnie). */
    public void arc(float cx, float cy, float r, float thickness, float deg0, float deg1, int color) {
        int seg = Math.max(6, (int) (Math.abs(deg1 - deg0) / 8f));
        float ri = r - thickness * 0.5f, ro = r + thickness * 0.5f;
        for (int i = 0; i < seg; i++) {
            float a0 = (float) Math.toRadians(deg0 + (deg1 - deg0) * i / seg);
            float a1 = (float) Math.toRadians(deg0 + (deg1 - deg0) * (i + 1) / seg);
            float s0 = (float) Math.sin(a0), c0 = (float) Math.cos(a0);
            float s1 = (float) Math.sin(a1), c1 = (float) Math.cos(a1);
            quad(cx + s0 * ri, cy - c0 * ri, cx + s0 * ro, cy - c0 * ro,
                    cx + s1 * ro, cy - c1 * ro, cx + s1 * ri, cy - c1 * ri, color);
        }
    }

    // ------------------------------------------------------------ tekst

    /** Szerokosc tekstu dla danej wysokosci czcionki (jednostki wirtualne). */
    public float textWidth(String s, float size) {
        float k = size / FONT_PX;
        float w = 0;
        for (int i = 0; i < s.length(); i++) {
            Glyph g = glyphs.get(s.charAt(i));
            if (g == null) g = glyphs.get('?');
            w += g.advance * k;
        }
        return w;
    }

    /** Rysuje tekst; (x, y) = lewy gorny rog, size = wysokosc czcionki. */
    public void text(String s, float x, float y, float size, int color) {
        float k = size / FONT_PX;
        float[] c = rgba(color);
        float cx = x;
        for (int i = 0; i < s.length(); i++) {
            Glyph g = glyphs.get(s.charAt(i));
            if (g == null) g = glyphs.get('?');
            float x1 = cx + g.w * k, y1 = y + g.h * k;
            v(cx, y, g.u0, g.v0, c[0], c[1], c[2], c[3]);
            v(x1, y, g.u1, g.v0, c[0], c[1], c[2], c[3]);
            v(x1, y1, g.u1, g.v1, c[0], c[1], c[2], c[3]);
            v(cx, y, g.u0, g.v0, c[0], c[1], c[2], c[3]);
            v(x1, y1, g.u1, g.v1, c[0], c[1], c[2], c[3]);
            v(cx, y1, g.u0, g.v1, c[0], c[1], c[2], c[3]);
            cx = x1;
        }
    }

    public void textShadow(String s, float x, float y, float size, int color) {
        text(s, x + size * 0.06f + 0.5f, y + size * 0.06f + 0.5f, size, argb(Math.round(((color >>> 24) & 0xFF) * 0.7f), 0, 0, 0));
        text(s, x, y, size, color);
    }

    public void textCentered(String s, float cx, float y, float size, int color) {
        textShadow(s, cx - textWidth(s, size) / 2f, y, size, color);
    }

    public void textRight(String s, float rx, float y, float size, int color) {
        textShadow(s, rx - textWidth(s, size), y, size, color);
    }

    public void dispose() {
        if (shader != null) shader.dispose();
        glDeleteBuffers(vbo);
        glDeleteVertexArrays(vao);
        glDeleteTextures(texture);
    }
}
