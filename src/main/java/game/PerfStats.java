package game;

import java.util.Arrays;

/** Statystyki czasu klatek: srednia, percentyl 99 ("1% low") i najgorsza klatka w oknie ostatnich N klatek. */
public final class PerfStats {
    private final float[] ms;
    private int n, head;
    private float sum;

    public float avgMs, p99Ms, maxMs;

    public PerfStats(int capacity) { ms = new float[capacity]; }

    public void add(float dtSeconds) {
        float v = dtSeconds * 1000f;
        if (n == ms.length) sum -= ms[head]; else n++;
        ms[head] = v;
        sum += v;
        head = (head + 1) % ms.length;
    }

    public int count() { return n; }

    public void reset() { n = 0; head = 0; sum = 0f; avgMs = p99Ms = maxMs = 0f; }

    /** Przelicza wyniki (sortowanie - wolac rzadko, np. co 0.5 s). */
    public void snapshot() {
        if (n == 0) return;
        float[] c = Arrays.copyOf(ms, n);
        Arrays.sort(c);
        avgMs = sum / n;
        p99Ms = c[Math.min(n - 1, (int) Math.ceil(n * 0.99) - 1)];
        maxMs = c[n - 1];
    }

    public float avgFps() { return avgMs > 0f ? 1000f / avgMs : 0f; }

    public float lowFps() { return p99Ms > 0f ? 1000f / p99Ms : 0f; }
}
