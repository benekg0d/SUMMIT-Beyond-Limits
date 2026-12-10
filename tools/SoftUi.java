package game;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;

/** Programowy renderer interfejsu (Java2D) do podgladu HUD bez OpenGL - tylko testy. */
public class SoftUi extends Ui {
    public final BufferedImage img;
    final Graphics2D g;
    final int W, H;
    final Font base;
    final float ratio;
    static final Map<Texture, BufferedImage> images = new IdentityHashMap<>();

    public SoftUi(int w, int h) {
        W = w; H = h;
        img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        base = Ui.loadFont();
        FontMetrics fm = g.getFontMetrics(base);
        ratio = Ui.FONT_SCALE;
    }

    @Override public float vw() { return W; }
    @Override public float vh() { return H; }
    @Override public float scale() { return 1f; }

    private void col(int argb) { g.setColor(new Color(argb, true)); }

    @Override public void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        col(color);
        Path2D p = new Path2D.Float();
        p.moveTo(x0, y0); p.lineTo(x1, y1); p.lineTo(x2, y2); p.closePath();
        g.fill(p);
    }

    @Override public void triangleGradient(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        triangle(x0, y0, x1, y1, x2, y2, c0);
    }

    @Override public void rect(float x, float y, float w, float h, int color) {
        col(color);
        g.fill(new Rectangle2D.Float(x, y, w, h));
    }

    @Override public void rectGradient(float x, float y, float w, float h, int top, int bottom) {
        g.setPaint(new GradientPaint(x, y, new Color(top, true), x, y + h, new Color(bottom, true)));
        g.fill(new Rectangle2D.Float(x, y, w, h));
    }

    @Override public void rectGradientH(float x, float y, float w, float h, int left, int right) {
        g.setPaint(new GradientPaint(x, y, new Color(left, true), x + w, y, new Color(right, true)));
        g.fill(new Rectangle2D.Float(x, y, w, h));
    }

    private Font font(float size) { return base.deriveFont(size * ratio); }

    @Override public float textWidth(String s, float size) {
        return (float) font(size).getStringBounds(s, g.getFontRenderContext()).getWidth();
    }

    @Override public void textSpaced(String s, float x, float y, float size, int color, float spacing) {
        col(color);
        g.setFont(font(size));
        FontMetrics fm = g.getFontMetrics();
        // (x, y) = lewy gorny rog pola tekstu
        g.drawString(s, x, y + fm.getAscent());
    }

    @Override public void text(String s, float x, float y, float size, int color) { textSpaced(s, x, y, size, color, 0f); }

    @Override public void image(Texture tex, float x, float y, float w, float h, int tint) {
        BufferedImage bi = images.get(tex);
        if (bi == null) return;
        g.drawImage(bi, Math.round(x), Math.round(y), Math.round(w), Math.round(h), null);
    }

    @Override public void clipBegin(float x, float y, float w, float h) { g.setClip(new Rectangle2D.Float(x, y, w, h)); }
    @Override public void clipEnd() { g.setClip(null); }
    @Override public void begin(int a, int b, float c) {}
    @Override public void end() {}
}
