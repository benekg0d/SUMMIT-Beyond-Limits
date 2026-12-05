package game;

/** Kolory nieba, mgly i swiatla wyliczane z pogody i wysokosci. Wspolne dla gry i menu. */
public class Atmosphere {

    public final float[] horizon = new float[3];
    public final float[] zenith = new float[3];
    public final float[] fog = new float[3];
    public final float[] tint = {1f, 1f, 1f};
    public float fogEndScale = 1f;
    public float cloud = 0.1f;
    public float sunStrength = 1f;

    public void compute(Weather w, float altMeters) {
        float cloud = w.getCloud();
        float snow = w.getSnow();
        // im wyzej, tym ciemniejsze, bardziej granatowe niebo (cienkie powietrze)
        float high = Math.min(1f, Math.max(0f, (altMeters - 3500f) / 5500f));

        float[] clearZ = {0.20f - 0.10f * high, 0.42f - 0.18f * high, 0.82f - 0.28f * high};
        float[] clearH = {0.66f, 0.80f, 0.94f};
        float[] grey = {0.62f, 0.66f, 0.72f};
        float[] storm = {0.80f, 0.84f, 0.88f};

        for (int i = 0; i < 3; i++) {
            float z = clearZ[i] + (grey[i] * 0.85f - clearZ[i]) * cloud;
            float h = clearH[i] + (grey[i] - clearH[i]) * cloud;
            z += (storm[i] - z) * snow * 0.8f;
            h += (storm[i] - h) * snow * 0.85f;
            zenith[i] = z;
            horizon[i] = h;
            fog[i] = h;
        }
        float dim = 1f - 0.25f * cloud - 0.1f * snow;
        tint[0] = dim;
        tint[1] = dim;
        tint[2] = dim * (1f + 0.04f * cloud);
        fogEndScale = Math.max(0.12f, w.getVisibility());
        this.cloud = cloud;
        sunStrength = Math.max(0f, 1f - cloud * 1.15f);
    }
}
