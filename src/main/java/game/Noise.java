package game;

import java.util.Random;

/**
 * Szum Perlina 2D (ziarno = powtarzalny swiat) + fBm (kilka oktaw).
 */
public final class Noise {

    private final int[] p = new int[512];

    public Noise(long seed) {
        int[] perm = new int[256];
        for (int i = 0; i < 256; i++) perm[i] = i;
        Random rnd = new Random(seed);
        for (int i = 255; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = perm[i];
            perm[i] = perm[j];
            perm[j] = t;
        }
        for (int i = 0; i < 512; i++) p[i] = perm[i & 255];
    }

    private static float fade(float t) { return t * t * t * (t * (t * 6 - 15) + 10); }

    private static float lerp(float t, float a, float b) { return a + t * (b - a); }

    private static float grad(int h, float x, float y) {
        switch (h & 7) {
            case 0:  return  x + y;
            case 1:  return -x + y;
            case 2:  return  x - y;
            case 3:  return -x - y;
            case 4:  return  x;
            case 5:  return -x;
            case 6:  return  y;
            default: return -y;
        }
    }

    /** Wynik w przyblizeniu [-1, 1]. */
    public float perlin(float x, float y) {
        float fx = (float) Math.floor(x);
        float fy = (float) Math.floor(y);
        int xi = (int) fx & 255;
        int yi = (int) fy & 255;
        float xf = x - fx;
        float yf = y - fy;
        float u = fade(xf);
        float v = fade(yf);

        int aa = p[p[xi] + yi];
        int ab = p[p[xi] + yi + 1];
        int ba = p[p[xi + 1] + yi];
        int bb = p[p[xi + 1] + yi + 1];

        float x1 = lerp(u, grad(aa, xf, yf), grad(ba, xf - 1, yf));
        float x2 = lerp(u, grad(ab, xf, yf - 1), grad(bb, xf - 1, yf - 1));
        return lerp(v, x1, x2);
    }

    /** Fractal Brownian Motion, znormalizowany do ok. [-1, 1]. */
    public float fbm(float x, float y, int octaves) {
        float sum = 0, amp = 1, freq = 1, ampSum = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amp * perlin(x * freq + i * 17.3f, y * freq - i * 9.1f);
            ampSum += amp;
            amp *= 0.5f;
            freq *= 2.0f;
        }
        return sum / ampSum;
    }
}
