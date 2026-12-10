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
    /** Barlow Condensed ma mniejszy kadr glifow niz sans-serif - powiekszenie, by tekst miał te same proporcje. */
    public static final float FONT_SCALE = 1.12f;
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
    private float cr, cg, cb, ca;                       // ostatnio ustawiony kolor (bez alokacji tablic w kazdej klatce)
    private float dr, dg, db, da;                       // drugi kolor (gradienty)
    private Texture boundTexture;                       // tekstura obrazu aktualnie podpieta (null = atlas czcionki)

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

    /** Barlow Condensed SemiBold (SIL OFL, resources/fonts); gdy brak pliku - systemowy sans-serif. */
    public static Font loadFont() {
        try (java.io.InputStream in = Ui.class.getResourceAsStream("/fonts/BarlowCondensed-SemiBold.ttf")) {
            if (in != null) {
                Font f = Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(Font.PLAIN, FONT_PX * FONT_SCALE);
                boolean ok = true;
                for (int i = 0; i < CHARS.length() && ok; i++) ok = f.canDisplay(CHARS.charAt(i));
                if (!ok) Log.warn("Barlow Condensed nie zawiera wszystkich znakow atlasu - brakujace beda zastapione");
                return f;
            }
            Log.error("Brak czcionki /fonts/BarlowCondensed-SemiBold.ttf - uzywam sans-serif");
        } catch (Exception e) {
            Log.error("Nie mozna wczytac czcionki Barlow Condensed", e);
        }
        return new Font(Font.SANS_SERIF, Font.BOLD, FONT_PX);
    }

    private void buildAtlas() {
        BufferedImage img = new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        Font font = loadFont();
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

    private void setColor(int argb) {
        cr = ((argb >> 16) & 0xFF) / 255f;
        cg = ((argb >> 8) & 0xFF) / 255f;
        cb = (argb & 0xFF) / 255f;
        ca = ((argb >>> 24) & 0xFF) / 255f;
    }

    private void setColor2(int argb) {
        dr = ((argb >> 16) & 0xFF) / 255f;
        dg = ((argb >> 8) & 0xFF) / 255f;
        db = (argb & 0xFF) / 255f;
        da = ((argb >>> 24) & 0xFF) / 255f;
    }

    public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        setColor(color);
        v(x0, y0, whiteU, whiteV, cr, cg, cb, ca);
        v(x1, y1, whiteU, whiteV, cr, cg, cb, ca);
        v(x2, y2, whiteU, whiteV, cr, cg, cb, ca);
    }

    /** Trojkat z osobnym kolorem w kazdym wierzcholku (plynny gradient, low-poly). */
    public void triangleGradient(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        setColor(c0);
        v(x0, y0, whiteU, whiteV, cr, cg, cb, ca);
        setColor(c1);
        v(x1, y1, whiteU, whiteV, cr, cg, cb, ca);
        setColor(c2);
        v(x2, y2, whiteU, whiteV, cr, cg, cb, ca);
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
        setColor(top);
        setColor2(bottom);
        v(x, y, whiteU, whiteV, cr, cg, cb, ca);
        v(x + w, y, whiteU, whiteV, cr, cg, cb, ca);
        v(x + w, y + h, whiteU, whiteV, dr, dg, db, da);
        v(x, y, whiteU, whiteV, cr, cg, cb, ca);
        v(x + w, y + h, whiteU, whiteV, dr, dg, db, da);
        v(x, y + h, whiteU, whiteV, dr, dg, db, da);
    }

    /** Prostokat z gradientem poziomym (lewo -> prawo). */
    public void rectGradientH(float x, float y, float w, float h, int left, int right) {
        setColor(left);
        setColor2(right);
        v(x, y, whiteU, whiteV, cr, cg, cb, ca);
        v(x + w, y, whiteU, whiteV, dr, dg, db, da);
        v(x + w, y + h, whiteU, whiteV, dr, dg, db, da);
        v(x, y, whiteU, whiteV, cr, cg, cb, ca);
        v(x + w, y + h, whiteU, whiteV, dr, dg, db, da);
        v(x, y + h, whiteU, whiteV, cr, cg, cb, ca);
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
        textSpaced(s, x, y, size, color, 0f);
    }

    /** Tekst z dodatkowym odstepem miedzy literami (jednostki wirtualne) - tytuly, logo studia. */
    public void textSpaced(String s, float x, float y, float size, int color, float spacing) {
        float k = size / FONT_PX;
        setColor(color);
        float cx = x;
        for (int i = 0; i < s.length(); i++) {
            Glyph g = glyphs.get(s.charAt(i));
            if (g == null) g = glyphs.get('?');
            float x1 = cx + g.w * k, y1 = y + g.h * k;
            v(cx, y, g.u0, g.v0, cr, cg, cb, ca);
            v(x1, y, g.u1, g.v0, cr, cg, cb, ca);
            v(x1, y1, g.u1, g.v1, cr, cg, cb, ca);
            v(cx, y, g.u0, g.v0, cr, cg, cb, ca);
            v(x1, y1, g.u1, g.v1, cr, cg, cb, ca);
            v(cx, y1, g.u0, g.v1, cr, cg, cb, ca);
            cx = x1 + spacing;
        }
    }

    public float textWidthSpaced(String s, float size, float spacing) {
        return textWidth(s, size) + spacing * Math.max(0, s.length() - 1);
    }

    /** Tekst z ciemnym obrysem (czytelny na dowolnym tle - menu glowne). */
    public void textOutlined(String s, float x, float y, float size, int color, int outline, float t) {
        float d = t * 0.7071f;
        text(s, x - t, y, size, outline);
        text(s, x + t, y, size, outline);
        text(s, x, y - t, size, outline);
        text(s, x, y + t, size, outline);
        text(s, x - d, y - d, size, outline);
        text(s, x + d, y - d, size, outline);
        text(s, x - d, y + d, size, outline);
        text(s, x + d, y + d, size, outline);
        text(s, x, y, size, color);
    }

    /** Wysokosc linii tekstu dla danego rozmiaru (pelna wysokosc glifu). */
    public float lineHeight(float size) {
        return size * lineHeight / FONT_PX;
    }

    // ------------------------------------------------------------ obrazy i przycinanie

    /** Rysuje teksture PNG w prostokacie (x, y, w, h); tint = mnoznik koloru/alfa (np. 0xFFFFFFFF). */
    public void image(Texture tex, float x, float y, float w, float h, int tint) {
        if (tex == null || tex.id() == 0) return;
        flush();
        glBindTexture(GL_TEXTURE_2D, tex.id());
        boundTexture = tex;
        setColor(tint);
        v(x, y, 0f, 0f, cr, cg, cb, ca);
        v(x + w, y, 1f, 0f, cr, cg, cb, ca);
        v(x + w, y + h, 1f, 1f, cr, cg, cb, ca);
        v(x, y, 0f, 0f, cr, cg, cb, ca);
        v(x + w, y + h, 1f, 1f, cr, cg, cb, ca);
        v(x, y + h, 0f, 1f, cr, cg, cb, ca);
        flush();
        glBindTexture(GL_TEXTURE_2D, texture);
        boundTexture = null;
    }

    /** Obraz o zachowanej proporcji, wpasowany w szerokosc w; zwraca wysokosc. */
    public float imageFitWidth(Texture tex, float x, float y, float w, int tint) {
        if (tex == null) return 0f;
        float h = w / tex.aspect();
        image(tex, x, y, w, h, tint);
        return h;
    }

    /** Przycina rysowanie do prostokata (wspolrzedne wirtualne), np. przewijana lista opcji. */
    public void clipBegin(float x, float y, float w, float h) {
        flush();
        glEnable(GL_SCISSOR_TEST);
        int px = Math.max(0, Math.round(x * scale));
        int pw = Math.max(0, Math.round(w * scale));
        int ph = Math.max(0, Math.round(h * scale));
        int py = Math.max(0, fbH - Math.round((y + h) * scale));
        glScissor(px, py, pw, ph);
    }

    public void clipEnd() {
        flush();
        glDisable(GL_SCISSOR_TEST);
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
