package game;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Ekran ladowania zasobow w stylu ekspedycji: tlo z gorami i sniegiem, logo, pasek postepu pokazujacy
 * RZECZYWISTY postep {@link Loader}, nazwa biezacej operacji, procent i wskazowka. Wartosc na pasku jest tylko
 * wygladzana w czasie (nigdy nie wyprzedza prawdziwego postepu).
 */
public final class LoadingScreen {

    private static final int ACCENT = Ui.argb(255, 120, 190, 255);
    private static final int ORANGE = Ui.argb(255, 255, 140, 40);
    private static final int TEXT = Ui.argb(255, 236, 242, 248);
    private static final int DIM = Ui.argb(255, 140, 158, 182);
    private static final int BAD = Ui.argb(255, 240, 95, 85);
    private static final int TIPS = 6;

    private final Assets assets;
    private final Backdrop backdrop;
    private Loader loader;
    private String titleKey = "loading.title";
    private float time, fadeIn, display, doneHold;
    private float fadeFrom;                  // 1 = start z czerni
    private int tip;
    private float tipTimer;

    public LoadingScreen(Assets assets, Backdrop backdrop) {
        this.assets = assets;
        this.backdrop = backdrop;
    }

    /** Szerokosc i pozycja logo - wspolne z intro, zeby przejscie bylo plynne. */
    public static float logoWidth(float vw, float vh) { return Math.min(vw * 0.30f, vh * 0.58f); }

    public static float logoY(float vh) { return vh * 0.08f; }

    public void start(Loader l, String titleKey, boolean fromBlack) {
        this.loader = l;
        this.titleKey = titleKey;
        time = 0f;
        display = 0f;
        doneHold = 0f;
        fadeFrom = fromBlack ? 1f : 0f;
        fadeIn = fromBlack ? 0f : 1f;
        tip = (int) (System.nanoTime() % TIPS);
        tipTimer = 0f;
    }

    public void update(float dt) {
        backdrop.update(dt);
        time += dt;
        fadeIn = Math.min(1f, fadeIn + dt / 0.45f);
        tipTimer += dt;
        if (tipTimer > 6f) { tipTimer = 0f; tip = (tip + 1) % TIPS; }
        float real = loader.progress();
        display = Math.min(real, display + (real - display) * Math.min(1f, dt * 9f) + dt * 0.02f);
        if (loader.isFinished() && display >= real - 0.002f) doneHold += dt;
    }

    /** Czy mozna opuscic ekran: wszystko zaladowane, pasek dobil do 100% i chwila na odczytanie. */
    public boolean readyToLeave() {
        return loader.isFinished() && doneHold > 0.35f;
    }

    public boolean failed() { return loader.hasFailed(); }

    public boolean escapePressed(Input input) { return input.wasPressed(GLFW_KEY_ESCAPE); }

    public void draw(Ui ui) {
        float vw = ui.vw(), vh = ui.vh();
        backdrop.draw(ui, 0f, 1f);

        float lw = logoWidth(vw, vh);
        float lh = assets.drawLogo(ui, (vw - lw) / 2f, logoY(vh), lw, 1f);

        // naglowek
        float ty = logoY(vh) + lh + vh * 0.05f;
        String title = Lang.t(titleKey);
        ui.textSpaced(title, (vw - ui.textWidthSpaced(title, 15f, 6f)) / 2f, ty, 15f, DIM, 6f);

        // pasek postepu
        float bw = Math.min(vw * 0.52f, 680f), bh = 12f;
        float bx = (vw - bw) / 2f, by = vh * 0.80f;
        boolean fail = loader.hasFailed();

        String label = fail ? Lang.t("loading.error") : Lang.t(loader.labelKey());
        String det = fail ? "" : loader.detail();
        ui.textShadow(label, bx, by - 34f, 18f, fail ? BAD : TEXT);
        if (!det.isEmpty()) {
            ui.textShadow(det, bx + ui.textWidth(label, 18f) + 10f, by - 31f, 14f, DIM);
        }
        String pct = Math.round(display * 100f) + "%";
        ui.textRight(pct, bx + bw, by - 34f, 18f, fail ? BAD : TEXT);

        float skew = bh * 0.9f;
        ui.quad(bx + skew, by, bx + bw + skew, by, bx + bw, by + bh, bx, by + bh, Ui.argb(170, 10, 18, 30));
        float fw = bw * display;
        if (fw > 1f) {
            ui.quad(bx + skew, by, bx + fw + skew, by, bx + fw, by + bh, bx, by + bh, fail ? BAD : ACCENT);
            ui.quad(bx + skew, by, bx + fw + skew, by, bx + fw + skew - bh * 0.4f, by + bh * 0.45f, bx + skew - bh * 0.4f, by + bh * 0.45f,
                    Ui.argb(110, 255, 255, 255));
            // chorągiewka-szczyt na koncu paska
            float fx = bx + fw + skew * 0.5f;
            ui.triangle(fx - 6f, by - 3f, fx + 6f, by - 3f, fx, by - 16f, ORANGE);
        }
        ui.rectOutline(bx, by - 1f, bw + skew, bh + 2f, 1f, Ui.argb(70, 190, 215, 240));

        if (fail) {
            String msg = loader.errorMessage();
            ui.textCentered(msg, vw / 2f, by + 30f, 14f, BAD);
            ui.textCentered(Lang.t("loading.error.hint"), vw / 2f, by + 52f, 13f, DIM);
        } else {
            float ta = Math.min(1f, Math.min(tipTimer / 0.6f, (6f - tipTimer) / 0.6f));
            ui.textCentered(Lang.t("tip." + (tip + 1)), vw / 2f, by + 34f, 14f, Ui.withAlpha(DIM, Math.max(0f, ta)));
        }

        if (fadeIn < 1f) ui.rect(0, 0, vw, vh, Ui.argb(Math.round(255 * (1f - fadeIn)), 0, 0, 0));
    }
}
