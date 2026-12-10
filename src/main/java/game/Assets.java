package game;

import java.io.IOException;

/**
 * Tekstury interfejsu (logo gry, godlo studia, godlo gry). PNG sa dekodowane w watku tla zaraz po starcie,
 * a wysylane do GPU w watku renderujacym ({@link #pump()}), dzieki czemu intro startuje bez czekania na dysk.
 */
public final class Assets {

    public static final String LOGO = "/game/summit.png";
    public static final String STUDIO = "/game/dev.png";
    public static final String EMBLEM = "/game/emblem.png";

    private volatile Texture.Decoded dLogo, dStudio, dEmblem;
    private volatile boolean logoFailed, studioFailed, emblemFailed;
    private volatile boolean decodeDone;

    public Texture logo, studio, emblem;

    public void startDecoding() {
        Thread t = new Thread(() -> {
            // kolejnosc = kolejnosc uzycia w intro (studio -> logo gry -> godlo)
            try { dStudio = Texture.decode(STUDIO); } catch (IOException | RuntimeException e) { studioFailed = true; Log.error("Tekstura studia", e); }
            try { dLogo = Texture.decode(LOGO); } catch (IOException | RuntimeException e) { logoFailed = true; Log.error("Tekstura logo", e); }
            try { dEmblem = Texture.decode(EMBLEM); } catch (IOException | RuntimeException e) { emblemFailed = true; Log.error("Tekstura godla", e); }
            decodeDone = true;
        }, "asset-decoder");
        t.setDaemon(true);
        t.start();
    }

    /** Wysyla gotowe tekstury do GPU (watek renderujacy). Tanie, gdy nic nie czeka. */
    public void pump() {
        Texture.Decoded d;
        if (studio == null && (d = dStudio) != null) { studio = d.upload(); dStudio = null; }
        if (logo == null && (d = dLogo) != null) { logo = d.upload(); dLogo = null; }
        if (emblem == null && (d = dEmblem) != null) { emblem = d.upload(); dEmblem = null; }
    }

    public boolean studioSettled() { return studio != null || studioFailed; }
    public boolean logoSettled() { return logo != null || logoFailed; }
    public boolean allSettled() { return studioSettled() && logoSettled() && (emblem != null || emblemFailed) && decodeDone && dStudio == null && dLogo == null && dEmblem == null; }

    /**
     * Rysuje logo gry (szerokosc w, proporcje zachowane) i zwraca jego wysokosc. Gdy plik nie dal sie wczytac,
     * rysuje zapasowy napis, zeby ekran nadal wygladal sensownie.
     */
    public float drawLogo(Ui ui, float x, float y, float w, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        if (logo != null) {
            return ui.imageFitWidth(logo, x, y, w, Ui.argb(a, 255, 255, 255));
        }
        float size = w * 0.30f;
        ui.textOutlined("SUMMIT:", x + w * 0.04f, y, size, Ui.argb(a, 238, 244, 252), Ui.argb(Math.round(a * 0.8f), 8, 20, 40), Math.max(1f, size * 0.04f));
        ui.textOutlined("Beyond Limits", x + w * 0.04f, y + size * 1.1f, size * 0.75f, Ui.argb(a, 255, 140, 40), Ui.argb(Math.round(a * 0.8f), 40, 14, 0), Math.max(1f, size * 0.03f));
        return size * 2f;
    }

    public void dispose() {
        if (logo != null) logo.dispose();
        if (studio != null) studio.dispose();
        if (emblem != null) emblem.dispose();
        logo = studio = emblem = null;
    }
}
