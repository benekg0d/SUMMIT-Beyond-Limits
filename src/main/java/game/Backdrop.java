package game;

import java.util.Random;

/**
 * Wspolne tlo ekranow startowych (intro, ladowanie): zmierzchowe niebo, kilka warstw szczytow w stylu
 * low-poly (jasna i cienista sciana + czapa sniegu), padajacy snieg i smugi wiatru. Cala geometria jest
 * generowana raz w konstruktorze (wspolrzedne znormalizowane do ekranu), wiec rysowanie nie alokuje pamieci
 * i skaluje sie z rozdzielczoscia. Animacja zalezy tylko od delta time.
 */
public final class Backdrop {

    private static final int LAYERS = 4;
    private static final int FLAKES = 150;
    private static final int STREAKS = 6;
    private static final int STARS = 42;

    // paleta (ARGB) - warstwy od najdalszej do najblizszej
    private static final int SKY_TOP = 0xFF050A14, SKY_MID = 0xFF0E1F36, SKY_LOW = 0xFF2B4A74, GLOW = 0xFFB98A62;
    private static final int[] LIT = {0xFF5A7BA3, 0xFF46668F, 0xFF33506F, 0xFF1F334C};
    private static final int[] SHADE = {0xFF3A5578, 0xFF2B4466, 0xFF1D3350, 0xFF101E32};
    private static final int[] SNOW_LIT = {0xFFBCD4F0, 0xFFA5C4E6, 0xFF8EB1D8, 0xFF7096C0};
    private static final int[] SNOW_SHADE = {0xFF8199C4, 0xFF6E8FBA, 0xFF5A7AA5, 0xFF47658E};
    private static final float[] BASE_Y = {0.60f, 0.70f, 0.80f, 0.92f};

    private final float[][] px = new float[LAYERS][], py = new float[LAYERS][];
    private final float[][] lx = new float[LAYERS][], rx = new float[LAYERS][], bx = new float[LAYERS][];
    private final float[][] capL = new float[LAYERS][], capM = new float[LAYERS][], capR = new float[LAYERS][];

    private final float[] flakeX = new float[FLAKES], flakeY = new float[FLAKES], flakeV = new float[FLAKES];
    private final float[] flakeS = new float[FLAKES], flakePh = new float[FLAKES];
    private final float[] starX = new float[STARS], starY = new float[STARS], starPh = new float[STARS];
    private final float[] stX = new float[STREAKS], stY = new float[STREAKS], stLen = new float[STREAKS], stV = new float[STREAKS];

    private float time;
    private float wind = 0.035f;       // znormalizowana predkosc dryfu sniegu / s

    public Backdrop(long seed) {
        Random r = new Random(seed);
        for (int l = 0; l < LAYERS; l++) {
            int n = 5 + l * 2;
            px[l] = new float[n]; py[l] = new float[n];
            lx[l] = new float[n]; rx[l] = new float[n]; bx[l] = new float[n];
            capL[l] = new float[n]; capM[l] = new float[n]; capR[l] = new float[n];
            float depth = l / (float) (LAYERS - 1);
            float hMin = 0.10f + 0.10f * depth, hMax = 0.20f + 0.20f * depth;
            float span = 1.4f / n;
            for (int i = 0; i < n; i++) {
                float cx = -0.2f + (i + 0.5f) * span + (r.nextFloat() - 0.5f) * span * 0.6f;
                float h = hMin + r.nextFloat() * (hMax - hMin);
                float w = span * (0.9f + r.nextFloat() * 0.7f) * (0.6f + 0.5f * (1f - depth));
                px[l][i] = cx;
                py[l][i] = BASE_Y[l] - h;
                lx[l][i] = cx - w * (0.8f + r.nextFloat() * 0.5f);
                rx[l][i] = cx + w * (0.8f + r.nextFloat() * 0.5f);
                bx[l][i] = cx + (r.nextFloat() - 0.35f) * w * 0.45f;
                capL[l][i] = 0.30f + r.nextFloat() * 0.18f;
                capM[l][i] = 0.45f + r.nextFloat() * 0.22f;
                capR[l][i] = 0.30f + r.nextFloat() * 0.18f;
            }
        }
        for (int i = 0; i < FLAKES; i++) {
            flakeX[i] = r.nextFloat();
            flakeY[i] = r.nextFloat();
            float d = r.nextFloat();
            flakeS[i] = 1f + d * 2.2f;
            flakeV[i] = 0.05f + d * 0.11f;
            flakePh[i] = r.nextFloat() * 6.283f;
        }
        for (int i = 0; i < STARS; i++) {
            starX[i] = r.nextFloat();
            starY[i] = r.nextFloat() * 0.45f;
            starPh[i] = r.nextFloat() * 6.283f;
        }
        for (int i = 0; i < STREAKS; i++) respawnStreak(i, r, true);
    }

    private void respawnStreak(int i, Random r, boolean initial) {
        stX[i] = initial ? r.nextFloat() * 1.2f - 0.1f : -0.3f - r.nextFloat() * 0.3f;
        stY[i] = 0.12f + r.nextFloat() * 0.75f;
        stLen[i] = 0.10f + r.nextFloat() * 0.18f;
        stV[i] = 0.35f + r.nextFloat() * 0.35f;
    }

    private final Random streakRandom = new Random(7);

    public void update(float dt) {
        time += dt;
        for (int i = 0; i < FLAKES; i++) {
            flakeY[i] += flakeV[i] * dt;
            flakeX[i] += (wind * (0.6f + flakeS[i] * 0.3f) + 0.012f * (float) Math.sin(time * 0.7f + flakePh[i])) * dt;
            if (flakeY[i] > 1.02f) { flakeY[i] = -0.02f; }
            if (flakeX[i] > 1.02f) flakeX[i] -= 1.04f;
            if (flakeX[i] < -0.02f) flakeX[i] += 1.04f;
        }
        for (int i = 0; i < STREAKS; i++) {
            stX[i] += stV[i] * dt;
            if (stX[i] > 1.2f) respawnStreak(i, streakRandom, false);
        }
    }

    /**
     * @param darkness 0 = pelna scena, 1 = czern (wejscie z ciemnosci w intro)
     * @param snow     gestosc sniegu i wiatru 0..1
     */
    public void draw(Ui ui, float darkness, float snow) {
        float vw = ui.vw(), vh = ui.vh();

        // niebo
        ui.rectGradient(0, 0, vw, vh * 0.45f, SKY_TOP, SKY_MID);
        ui.rectGradient(0, vh * 0.45f, vw, vh * 0.55f, SKY_MID, SKY_LOW);
        ui.rectGradient(0, vh * 0.50f, vw, vh * 0.20f, Ui.withAlpha(GLOW, 0f), Ui.withAlpha(GLOW, 0.22f));

        // gwiazdy
        for (int i = 0; i < STARS; i++) {
            float tw = 0.35f + 0.35f * (float) Math.sin(time * 1.3f + starPh[i]);
            ui.rect(starX[i] * vw, starY[i] * vh, 1.4f, 1.4f, Ui.argb(Math.round(120 * tw), 220, 232, 255));
        }

        // szczyty
        for (int l = 0; l < LAYERS; l++) {
            float drift = (float) Math.sin(time * 0.045f * (l + 1) + l) * 0.010f * (l + 1);
            float baseY = BASE_Y[l] * vh;
            ui.rectGradient(0, baseY - 1f, vw, vh - baseY + 2f, SHADE[l], Ui.lerp(SHADE[l], 0xFF050A14, 0.55f));
            int n = px[l].length;
            for (int i = 0; i < n; i++) {
                float p = (px[l][i] + drift) * vw, py_ = py[l][i] * vh;
                float xl = (lx[l][i] + drift) * vw, xr = (rx[l][i] + drift) * vw, xb = (bx[l][i] + drift) * vw;
                ui.triangle(xl, baseY, p, py_, xb, baseY, LIT[l]);
                ui.triangle(p, py_, xr, baseY, xb, baseY, SHADE[l]);
                float tl = capL[l][i], tm = capM[l][i], tr = capR[l][i];
                float ax = p + (xl - p) * tl, ay = py_ + (baseY - py_) * tl;
                float mx = p + (xb - p) * tm, my = py_ + (baseY - py_) * tm;
                float cx = p + (xr - p) * tr, cy = py_ + (baseY - py_) * tr;
                ui.triangle(p, py_, ax, ay, mx, my, SNOW_LIT[l]);
                ui.triangle(p, py_, mx, my, cx, cy, SNOW_SHADE[l]);
            }
            if (l < LAYERS - 1) {   // mgla miedzy warstwami
                ui.rectGradient(0, baseY - vh * 0.10f, vw, vh * 0.10f, Ui.argb(0, 150, 185, 225), Ui.argb(46, 150, 185, 225));
            }
        }

        // wiatr
        float k = Math.max(0f, Math.min(1f, snow));
        for (int i = 0; i < STREAKS; i++) {
            float x = stX[i] * vw, y = stY[i] * vh, len = stLen[i] * vw;
            float fade = Math.min(1f, Math.max(0f, 1f - Math.abs(stX[i] - 0.5f) * 1.3f));
            ui.rectGradientH(x - len, y, len, 1.2f, Ui.argb(0, 220, 235, 255), Ui.argb(Math.round(60 * fade * k), 220, 235, 255));
        }

        // snieg
        int count = Math.round(FLAKES * (0.35f + 0.65f * k));
        for (int i = 0; i < count; i++) {
            float s = flakeS[i];
            int a = Math.round(70 + 40 * s);
            ui.rect(flakeX[i] * vw, flakeY[i] * vh, s, s, Ui.argb(Math.min(230, a), 236, 244, 255));
        }

        // winieta
        ui.rectGradientH(0, 0, vw * 0.22f, vh, Ui.argb(120, 2, 6, 12), Ui.argb(0, 2, 6, 12));
        ui.rectGradientH(vw * 0.78f, 0, vw * 0.22f, vh, Ui.argb(0, 2, 6, 12), Ui.argb(120, 2, 6, 12));
        ui.rectGradient(0, vh * 0.75f, vw, vh * 0.25f, Ui.argb(0, 2, 6, 12), Ui.argb(110, 2, 6, 12));

        if (darkness > 0.001f) ui.rect(0, 0, vw, vh, Ui.argb(Math.round(255 * Math.min(1f, darkness)), 0, 0, 0));
    }
}
