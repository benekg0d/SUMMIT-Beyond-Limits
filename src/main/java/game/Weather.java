package game;

import java.util.Random;

/**
 * Pogoda: automat stanow (bezchmurnie -> zamiec) z plynnymi przejsciami.
 * Wiatr, zachmurzenie, opady i widocznosc sa plynnie interpolowane do wartosci docelowych.
 */
public class Weather {

    public enum Type {
        CLEAR("Bezchmurnie", 0.05f, 0f, 4f, 1.00f),
        PARTLY("Zachmurzenie", 0.45f, 0f, 8f, 0.92f),
        CLOUDY("Pochmurno", 0.85f, 0f, 11f, 0.75f),
        SNOW("Opady śniegu", 0.92f, 0.6f, 12f, 0.45f),
        BLIZZARD("Zamieć", 1.00f, 1.0f, 24f, 0.14f);

        public final String label;
        final float cloud, snow, wind, visibility;

        Type(String label, float cloud, float snow, float wind, float visibility) {
            this.label = label;
            this.cloud = cloud;
            this.snow = snow;
            this.wind = wind;
            this.visibility = visibility;
        }
    }

    private final Random rng;
    private Type type = Type.CLEAR;
    private float timeLeft = 120f;
    private float time;

    private float cloud = 0.05f, snow = 0f, windBase = 4f, visibility = 1f;
    private float windFrom = 300f;          // skad wieje (azymut, 0 = polnoc)
    private float windSpeed = 4f;           // m/s, z podmuchami
    private float altitudeM = 3500f;
    private float exposureTarget = 1f, exposure = 1f;   // ekspozycja miejsca na wiatr (0.3 oslonieto .. 1.4 grań)
    private float gust = 0.5f;                         // 0..1, chwilowy podmuch

    public Weather(long seed) {
        this.rng = new Random(seed * 7919L + 17L);
        this.windFrom = rng.nextFloat() * 360f;
    }

    /** Ustawia lokalna ekspozycje na wiatr (patrz {@link Wind}); wygladzana w update(). */
    public void setExposure(float e) { exposureTarget = Math.max(0.25f, Math.min(1.5f, e)); }

    public void update(float dt, float altitudeMeters) {
        time += dt;
        altitudeM = altitudeMeters;
        timeLeft -= dt;
        if (timeLeft <= 0f) pickNext();

        float k = Math.min(1f, dt * 0.25f);   // ~4 s do zmiany; wolniej dla chmur
        cloud += (type.cloud - cloud) * Math.min(1f, dt * 0.08f);
        snow += (type.snow - snow) * Math.min(1f, dt * 0.10f);
        visibility += (type.visibility - visibility) * Math.min(1f, dt * 0.10f);
        windBase += (type.wind - windBase) * Math.min(1f, dt * 0.06f);

        windFrom = (windFrom + dt * (0.6f + 0.4f * (float) Math.sin(time * 0.05f))) % 360f;

        float altFactor = 1f + Math.max(0f, (altitudeM - 3500f) / 1000f) * 0.13f;
        exposure += (exposureTarget - exposure) * Math.min(1f, dt * 0.8f);
        float g = 0.55f + 0.45f * (float) (Math.sin(time * 0.37) * Math.sin(time * 0.91 + 2.0));
        gust = Math.max(0f, Math.min(1f, g));
        float target = windBase * altFactor * (0.75f + 0.5f * g) * exposure;
        windSpeed += (target - windSpeed) * k;
    }

    private void pickNext() {
        double r = rng.nextDouble();
        Type next;
        switch (type) {
            case CLEAR:    next = r < 0.65 ? Type.PARTLY : (r < 0.9 ? Type.CLEAR : Type.CLOUDY); break;
            case PARTLY:   next = r < 0.50 ? Type.CLEAR : (r < 0.75 ? Type.CLOUDY : Type.PARTLY); break;
            case CLOUDY:   next = r < 0.25 ? Type.SNOW : (r < 0.65 ? Type.PARTLY : Type.CLOUDY); break;
            case SNOW:     next = r < 0.22 ? Type.BLIZZARD : (r < 0.70 ? Type.CLOUDY : Type.SNOW); break;
            default:       next = r < 0.7 ? Type.SNOW : Type.CLOUDY; break;
        }
        type = next;
        timeLeft = 90f + rng.nextFloat() * 120f;
    }

    // ------------------------------------------------------------ zapytania

    public Type getType() { return type; }
    public float getCloud() { return cloud; }
    public float getSnow() { return snow; }
    public float getVisibility() { return visibility; }
    /** Lokalna predkosc wiatru (m/s): wiatr ogolny x ekspozycja miejsca, z podmuchami. */
    public float getWindSpeedMs() { return windSpeed; }
    public float getExposure() { return exposure; }
    /** Chwilowy podmuch 0..1 (do efektow kamery i czastek). */
    public float getGust() { return gust; }
    public float getWindSpeedKmh() { return windSpeed * 3.6f; }
    public float getWindFromDeg() { return windFrom; }
    public float getTimeLeft() { return timeLeft; }
    public float getTime() { return time; }

    /** Kierunek, DOKAD wieje wiatr, jako wektor (x, z); polnoc = -Z, wschod = +X. */
    public float windToX() { return -(float) Math.sin(Math.toRadians(windFrom)); }
    public float windToZ() { return (float) Math.cos(Math.toRadians(windFrom)); }

    /** Temperatura powietrza (°C): spadek ok. 6,5°C na 1000 m + wplyw pogody. */
    public float ambientC(float altMeters) {
        float t = 7f - 6.5f * (altMeters - 3500f) / 1000f;
        t += 4f * (1f - cloud) - 5f * snow;
        return t;
    }

    /** Temperatura odczuwalna (wind chill). */
    public float feelsLikeC(float altMeters) {
        return ambientC(altMeters) - 0.55f * windSpeed;
    }

    // ------------------------------------------------------------ zapis

    public void load(Type t, float left, float windFromDeg) {
        type = t;
        timeLeft = left;
        windFrom = windFromDeg;
        cloud = t.cloud;
        snow = t.snow;
        visibility = t.visibility;
        windBase = t.wind;
        windSpeed = t.wind;
    }
}
