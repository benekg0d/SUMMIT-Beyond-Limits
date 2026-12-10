package game;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Sekwencja startowa (0.2.4): ciemnosc -> prezentacja studia -> logo gry -> przejscie do ekranu ladowania.
 * Czysta logika czasu + rysowanie przez {@link Ui}; nie wykonuje zadnych ciezkich operacji. Czas zalezy od delta
 * time, a etapy czekaja na tekstury (jesli dysk jest wolny), zamiast pokazywac pusty ekran.
 * Pomijanie: Esc / Spacja / Enter / klikniecie myszy - szybkie wygaszenie do czerni (0.35 s).
 */
public final class Intro {

    // os czasu (sekundy)
    private static final float STUDIO_START = 1.5f, STUDIO_IN = 0.7f, STUDIO_HOLD_END = 3.7f, STUDIO_END = 4.4f;
    private static final float LOGO_START = 4.5f, LOGO_IN = 1.3f, TRANSITION_START = 7.0f, END = 7.8f;
    private static final float SKIP_FADE = 0.35f;

    private final Assets assets;
    private final Backdrop backdrop;
    private float t;
    private float skipT = -1f;
    private boolean finished;

    public Intro(Assets assets, Backdrop backdrop) {
        this.assets = assets;
        this.backdrop = backdrop;
    }

    public boolean isFinished() { return finished; }
    public boolean wasSkipped() { return skipT >= 0f; }
    public float time() { return t; }

    /** Poziom glosnosci ambientu w intro 0..1 (narastanie na starcie, wyciszenie przy pominieciu). */
    public float audioGain() {
        float g = Math.min(1f, t / 2.6f) * 0.8f;
        if (skipT >= 0f) g *= Math.max(0f, 1f - skipT / SKIP_FADE);
        return g;
    }

    public void update(float dt, Input input) {
        backdrop.update(dt);
        if (finished) return;

        if (skipT < 0f && (input.wasPressed(GLFW_KEY_ESCAPE) || input.wasPressed(GLFW_KEY_SPACE)
                || input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_KP_ENTER)
                || input.mouseClicked(GLFW_MOUSE_BUTTON_LEFT))) {
            skipT = 0f;
        }
        if (skipT >= 0f) {
            skipT += dt;
            if (skipT >= SKIP_FADE) finished = true;
            return;
        }

        // czekamy na tekstury, zeby kazdy etap faktycznie sie pokazal
        float next = t + dt;
        if (t < STUDIO_START && next >= STUDIO_START && !assets.studioSettled()) next = STUDIO_START - 0.001f;
        if (t < LOGO_START && next >= LOGO_START && !assets.logoSettled()) next = LOGO_START - 0.001f;
        t = next;
        if (t >= END) finished = true;
    }

    private static float ease(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }

    private float darkness() {
        if (t < STUDIO_START) return 1f - 0.55f * ease(t / STUDIO_START);                 // wylanianie gor z ciemnosci
        if (t < LOGO_START - 0.4f) {                                                       // przyciemnione tlo pod studiem
            return 0.45f + 0.42f * ease((t - STUDIO_START) / 0.6f);
        }
        return 0.87f * (1f - ease((t - (LOGO_START - 0.4f)) / 1.4f));                      // rozjasnienie pod logo
    }

    private float snow() {
        return t < LOGO_START ? 0.35f : 0.35f + 0.65f * ease((t - LOGO_START) / 2.5f);
    }

    public void draw(Ui ui) {
        float vw = ui.vw(), vh = ui.vh();
        backdrop.draw(ui, darkness(), snow());

        // ---- etap 2: studio
        if (t > STUDIO_START - 0.01f && t < STUDIO_END + 0.01f) {
            float a = ease((t - STUDIO_START) / STUDIO_IN) * (1f - ease((t - STUDIO_HOLD_END) / (STUDIO_END - STUDIO_HOLD_END)));
            if (a > 0.003f) drawStudio(ui, vw, vh, a);
        }

        // ---- etap 3: logo gry (+ przejscie na pozycje z ekranu ladowania)
        if (t > LOGO_START) {
            float a = ease((t - LOGO_START) / LOGO_IN);
            float scale = 1.08f - 0.08f * ease((t - LOGO_START) / (LOGO_IN * 1.6f));
            float drift = (1f - a) * 14f;
            float tr = ease((t - TRANSITION_START) / (END - TRANSITION_START));

            float bigW = Math.min(vw * 0.50f, vh * 1.0f) * scale;
            float bigH = bigW / logoAspect();
            float bigX = (vw - bigW) / 2f, bigY = vh * 0.42f - bigH / 2f + drift;
            float sw = LoadingScreen.logoWidth(vw, vh);
            float sx = (vw - sw) / 2f, sy = LoadingScreen.logoY(vh);
            float w = bigW + (sw - bigW) * tr, x = bigX + (sx - bigX) * tr, y = bigY + (sy - bigY) * tr;
            float h = w / logoAspect();

            // miekka poswiata za logo
            float gcx = x + w / 2f, gcy = y + h / 2f;
            for (int i = 0; i < 6; i++) {
                float rr = h * (0.9f - i * 0.12f);
                ui.disc(gcx, gcy, rr, Ui.argb(Math.round(7f * a * (1f - tr * 0.7f)), 140, 190, 255));
            }
            assets.drawLogo(ui, x, y, w, a);
        }

        // ---- podpowiedz o pomijaniu
        if (skipT < 0f && t > 1.0f) {
            float a = ease((t - 1.0f) / 0.8f) * 0.7f;
            ui.textRight(Lang.t("intro.skip"), vw - 24f, vh - 30f, 13f, Ui.argb(Math.round(255 * a), 170, 190, 215));
        }
        if (skipT >= 0f) {
            ui.rect(0, 0, vw, vh, Ui.argb(Math.round(255 * Math.min(1f, skipT / SKIP_FADE)), 0, 0, 0));
        }
    }

    private float logoAspect() {
        return assets.logo != null ? assets.logo.aspect() : 2.0f;
    }

    private void drawStudio(Ui ui, float vw, float vh, float a) {
        float cx = vw / 2f, cy = vh * 0.47f;
        float s = Math.min(vw * 0.30f, vh * 0.56f) * (0.97f + 0.03f * a);
        int alpha = Math.round(255 * a);
        if (assets.studio != null) {
            ui.image(assets.studio, cx - s / 2f, cy - s / 2f, s, s, Ui.argb(alpha, 255, 255, 255));
        } else {
            float size = Math.min(58f, vw * 0.045f);
            String name = "STIFF SOCKS STUDIO";
            float sp = 8f;
            ui.textSpaced(name, cx - ui.textWidthSpaced(name, size, sp) / 2f, cy - size / 2f, size, Ui.argb(alpha, 236, 242, 250), sp);
        }
        float pa = Math.max(0f, a - 0.25f) / 0.75f;
        String presents = Lang.t("intro.presents");
        float ps = 18f;
        ui.textSpaced(presents, cx - ui.textWidthSpaced(presents, ps, 6f) / 2f, cy + s / 2f + 12f, ps,
                Ui.argb(Math.round(220 * pa), 170, 195, 225), 6f);
    }
}
