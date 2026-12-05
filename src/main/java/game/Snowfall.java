package game;

import java.util.Random;

/** Platki sniegu rysowane na ekranie (2D). Gestosc z pogody, znoszenie z wiatru wzgledem kamery. */
public class Snowfall {

    private static final int MAX = 520;
    private final float[] x = new float[MAX], y = new float[MAX], depth = new float[MAX];
    private final Random rng = new Random(5);
    private boolean seeded;

    public void update(float dt, Ui ui, float density, float windScreen, float windMs) {
        if (!seeded) {
            for (int i = 0; i < MAX; i++) {
                x[i] = rng.nextFloat() * 1400f;
                y[i] = rng.nextFloat() * 800f;
                depth[i] = 0.3f + 0.7f * rng.nextFloat();
            }
            seeded = true;
        }
        float vw = ui.vw(), vh = ui.vh();
        int count = (int) (MAX * Math.min(1f, density));
        float drift = windScreen * windMs * 9f;
        for (int i = 0; i < MAX; i++) {
            float fall = (70f + 150f * depth[i]) * (0.7f + 0.8f * density);
            y[i] += fall * dt;
            x[i] += (drift * depth[i] + (float) Math.sin(y[i] * 0.02f + i) * 12f) * dt;
            if (y[i] > vh + 10f) { y[i] = -10f; x[i] = rng.nextFloat() * vw; }
            if (x[i] > vw + 20f) x[i] -= vw + 40f;
            if (x[i] < -20f) x[i] += vw + 40f;
        }
        for (int i = 0; i < count; i++) {
            float size = 1.2f + 2.8f * depth[i];
            int a = Ui.argb((int) (90 + 150 * depth[i]), 245, 248, 255);
            if (density > 0.85f) {
                float fall = (70f + 150f * depth[i]) * 1.5f;
                float len = 0.03f * (6f + fall * 0.25f);
                ui.line(x[i], y[i], x[i] - drift * depth[i] * 0.03f, y[i] - len, size * 0.6f, a);
            } else {
                ui.rect(x[i], y[i], size, size, a);
            }
        }
    }
}
