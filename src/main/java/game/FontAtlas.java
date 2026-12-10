package game;

import game.resources.UiFonts;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Atlas glifow interfejsu budowany przez AWT (0.3.4 - wydzielony z {@link Ui}, bez OpenGL, testowalny).
 * Znaki spoza czcionki glownej (np. cyrylica) sa brane z czcionki zapasowej, przeskalowanej tak, by wysokosc
 * wersalikow i szerokosc pasowaly do czcionki glownej; linia bazowa jest wspolna.
 */
public final class FontAtlas {

    /** Znaki atlasu: ASCII, polskie, typograficzne i cyrylica (jezyk rosyjski). */
    public static final String DEFAULT_CHARS;

    static {
        StringBuilder sb = new StringBuilder();
        for (char c = 32; c < 127; c++) sb.append(c);
        sb.append("ąćęłńóśźżĄĆĘŁŃÓŚŹŻ°±·•–—…«»№×÷½↑↓←→");
        sb.append(UiFonts.CYRILLIC);
        DEFAULT_CHARS = sb.toString();
    }

    public static final class Glyph {
        public float u0, v0, u1, v1, w, h, advance;
        /** true = glif z czcionki zapasowej. */
        public boolean fallback;
    }

    public static final int WIDTH = 1024;
    private static final int PAD = 3;

    public final int width, height;
    public final BufferedImage image;
    public final Map<Character, Glyph> glyphs = new HashMap<>();
    public final float ascent, lineHeight;
    /** Mnozniki zastosowane do czcionki zapasowej (rozmiar, zwezenie) - diagnostyka. */
    public final float fallbackSize, fallbackCondense;
    public int fallbackGlyphs, missingGlyphs;

    private FontAtlas(int w, int h, BufferedImage img, float ascent, float lineHeight, float fs, float fc) {
        this.width = w;
        this.height = h;
        this.image = img;
        this.ascent = ascent;
        this.lineHeight = lineHeight;
        this.fallbackSize = fs;
        this.fallbackCondense = fc;
    }

    private static float capHeight(Font f, FontRenderContext frc) {
        Rectangle2D b = f.createGlyphVector(frc, "H").getVisualBounds();
        return (float) b.getHeight();
    }

    private static float widthOf(FontMetrics fm, String s) {
        float w = 0f;
        for (int i = 0; i < s.length(); i++) w += fm.charWidth(s.charAt(i));
        return w;
    }

    /** Dopasowuje czcionke zapasowa do glownej: ta sama wysokosc wersalikow, podobna szerokosc liter. */
    static Font matchFallback(Font primary, Font fallback, Graphics2D g, float[] outScale) {
        FontRenderContext frc = g.getFontRenderContext();
        float capP = capHeight(primary, frc), capF = capHeight(fallback.deriveFont(primary.getSize2D()), frc);
        float size = capF > 0.1f ? primary.getSize2D() * capP / capF : primary.getSize2D();
        size = Math.max(primary.getSize2D() * 0.6f, Math.min(primary.getSize2D() * 1.6f, size));
        Font sized = fallback.deriveFont(Font.PLAIN, size);
        String probe = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
        float wp = widthOf(g.getFontMetrics(primary), probe), wf = widthOf(g.getFontMetrics(sized), probe);
        float condense = wf > 1f ? Math.max(0.6f, Math.min(1f, wp / wf)) : 1f;
        outScale[0] = size / primary.getSize2D();
        outScale[1] = condense;
        return condense < 0.999f ? sized.deriveFont(AffineTransform.getScaleInstance(condense, 1.0)) : sized;
    }

    /** Buduje atlas (bialy tekst z kanalem alfa; piksel 4x4 w rogu = biale pole dla prostokatow). */
    public static FontAtlas build(Font primary, Font fallback, String chars) {
        BufferedImage probe = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        hints(pg);
        FontMetrics fm = pg.getFontMetrics(primary);
        float[] sc = {1f, 1f};
        Font fb = fallback != null ? matchFallback(primary, fallback, pg, sc) : null;
        FontMetrics fbm = fb != null ? pg.getFontMetrics(fb) : null;

        // rozmiar atlasu: tyle wierszy, ile trzeba (potega dwojki, 256..2048)
        int rowH = fm.getHeight() + PAD * 2;
        int x = 8, rows = 1;
        for (int i = 0; i < chars.length(); i++) {
            char c = chars.charAt(i);
            FontMetrics m = useFallback(primary, fb, c) ? fbm : fm;
            int cellW = m.charWidth(c) + PAD * 2;
            if (x + cellW >= WIDTH) { x = 8; rows++; }
            x += cellW;
        }
        pg.dispose();
        int need = 4 + rows * rowH + 4;
        int h = 256;
        while (h < need && h < 2048) h *= 2;

        BufferedImage img = new BufferedImage(WIDTH, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        hints(g);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 4, 4);
        FontAtlas a = new FontAtlas(WIDTH, h, img, fm.getAscent(), fm.getHeight(), sc[0], sc[1]);
        x = 8;
        int y = 4;
        for (int i = 0; i < chars.length(); i++) {
            char c = chars.charAt(i);
            boolean fbk = useFallback(primary, fb, c);
            Font f = fbk ? fb : primary;
            FontMetrics m = fbk ? fbm : fm;
            if (!f.canDisplay(c)) a.missingGlyphs++;
            int adv = m.charWidth(c);
            int cellW = adv + PAD * 2;
            if (x + cellW >= WIDTH) { x = 8; y += rowH; }
            if (y + rowH > h) break;                                       // nie powinno sie zdarzyc (rozmiar liczony wyzej)
            g.setFont(f);
            g.drawString(String.valueOf(c), x + PAD, y + PAD + fm.getAscent());   // wspolna linia bazowa
            Glyph gl = new Glyph();
            gl.u0 = (float) (x + PAD) / WIDTH;
            gl.v0 = (float) (y + PAD) / h;
            gl.u1 = (float) (x + PAD + adv) / WIDTH;
            gl.v1 = (float) (y + PAD + fm.getHeight()) / h;
            gl.w = adv;
            gl.h = fm.getHeight();
            gl.advance = adv;
            gl.fallback = fbk;
            if (fbk) a.fallbackGlyphs++;
            a.glyphs.put(c, gl);
            x += cellW;
        }
        g.dispose();
        return a;
    }

    private static boolean useFallback(Font primary, Font fb, char c) {
        return fb != null && !primary.canDisplay(c) && fb.canDisplay(c);
    }

    private static void hints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    /** Wartosci alfa atlasu jako RGBA8 (bialy kolor) - do wyslania na GPU. */
    public byte[] rgba() {
        int[] px = new int[width * height];
        image.getRGB(0, 0, width, height, px, 0, width);
        byte[] out = new byte[px.length * 4];
        for (int i = 0; i < px.length; i++) {
            out[i * 4] = (byte) 255;
            out[i * 4 + 1] = (byte) 255;
            out[i * 4 + 2] = (byte) 255;
            out[i * 4 + 3] = (byte) (px[i] >>> 24);
        }
        return out;
    }
}
