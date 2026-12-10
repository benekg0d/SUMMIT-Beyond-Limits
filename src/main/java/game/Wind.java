package game;

/**
 * Lokalny model wiatru (0.2.1): ten sam wiatr ogolny (Weather) wieje inaczej na grani, a inaczej
 * w zawietrznym kotle. Wspolczynnik ekspozycji skaluje predkosc wiatru odczuwana przez gracza,
 * czastki sniegu, drzenie kamery i parametry wspinaczki.
 */
public final class Wind {

    private Wind() {}

    /**
     * Ekspozycja miejsca (x, z) na wiatr wiejacy w kierunku (toX, toZ):
     * - teren NAWIETRZNY wyzszy od stojacego (zaslona) obniza wspolczynnik do ok. 0.3,
     * - szczyt / grań (teren ponizej ze wszystkich stron) podnosi go do ok. 1.4.
     */
    public static float exposure(World world, float x, float z, float y, float toX, float toZ) {
        // zaslona: teren pod wiatr (z kierunku, skad wieje)
        float shelter = 0f;
        float[] dist = {6f, 14f, 28f};
        float[] weight = {1.0f, 0.8f, 0.6f};
        for (int i = 0; i < dist.length; i++) {
            float up = world.groundHeight(x - toX * dist[i], z - toZ * dist[i]);
            shelter = Math.max(shelter, (up - y - 0.5f) * weight[i]);
        }
        float shelterK = 1f - Math.min(0.7f, shelter / 14f);

        // grań/szczyt: teren z obu stron i z zawietrznej wyraznie nizej
        float sxn = -toZ, szn = toX;
        float lowest = Float.MAX_VALUE;
        float[][] probes = {{sxn, szn}, {-sxn, -szn}, {toX, toZ}};
        for (float[] pr : probes) {
            float h = world.groundHeight(x + pr[0] * 14f, z + pr[1] * 14f);
            lowest = Math.min(lowest, y - h);
        }
        float ridgeK = Math.max(0f, Math.min(1f, lowest / 12f));   // 0 = zbocze, 1 = grań
        return shelterK * (1f + 0.4f * ridgeK);
    }
}
