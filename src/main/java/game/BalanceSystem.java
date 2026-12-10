package game;

/**
 * Rownowaga ciala (0.2.3): utrata rownowagi pod wplywem podmuchow wiatru, zmeczenia, zimna,
 * niedotlenienia i waskiego/chwiejnego podloza (most z drabin).
 *
 * Model: dwuwymiarowa sprezyna tlumiona (przechyl w prawo i do przodu wzgledem kamery).
 * Sila zewnetrzna to wiatr (kwadrat predkosci, modulowany podmuchem) plus drzenie ciala.
 * Gdy wychylenie przekroczy limit stabilnosci, nastepuje UTRATA ROWNOWAGI (potkniecie):
 * gracz dostaje impuls w strone wiatru, traci sily, a na stoku rosnie ryzyko poslizgu.
 * Pozycja zabezpieczona (Ctrl) zmniejsza sile wiatru i podnosi limit, wiec w zamieci
 * trzeba sie schylac. Wychylenie steruje tez kamera (przechyl, pochylenie).
 *
 * Klasa nie zna swiata - dostaje kontekst {@link Ctx}.
 */
public final class BalanceSystem {

    /** Dane wejsciowe na klatke (wypelnia Player). */
    public static final class Ctx {
        public float windX, windZ;       // wiatr: predkosc w swiecie [m/s] (DOKAD wieje)
        public float gust;               // 0..1
        public float yawRad;             // kierunek patrzenia kamery
        public SurfaceType surface = SurfaceType.HARD_SNOW;
        public boolean onGround = true;
        public boolean brace;
        public boolean climbing;         // trzymamy sie rekoma
        public boolean onBridge;
        public boolean moving;
        public float fatigue;            // 0..1
        public float hypoxia;            // 0..1
        public float cold;               // 0..1
        public float slopeTan;
    }

    private static final float STIFFNESS = 9f;
    private static final float DAMPING = 4.2f;
    private static final float WIND_GAIN = 5.4f;

    private float swayR, swayF, velR, velF;
    private float limit = 1f;
    private float cooldown;
    private float time;

    private boolean stumbleFlag;
    private float stumbleStrength, stumbleWorldX, stumbleWorldZ, stumbleDirR, stumbleDirF;

    // ------------------------------------------------------------ odczyt

    /** Przechyl w prawo (+) / w lewo (-) wzgledem kamery, w jednostkach limitu (1 = utrata rownowagi). */
    public float getSwayRight() { return swayR; }

    /** Przechyl do przodu (+) / do tylu (-). */
    public float getSwayForward() { return swayF; }

    public float getLimit() { return limit; }

    /** 0..1: 1 = stabilnie, 0 = na granicy utraty rownowagi. */
    public float getBalance01() {
        float mag = (float) Math.sqrt(swayR * swayR + swayF * swayF);
        return 1f - Math.max(0f, Math.min(1f, mag / limit));
    }

    public boolean consumeStumble() { boolean b = stumbleFlag; stumbleFlag = false; return b; }
    public float getStumbleStrength() { return stumbleStrength; }
    public float getStumbleWorldX() { return stumbleWorldX; }
    public float getStumbleWorldZ() { return stumbleWorldZ; }
    public float getStumbleDirRight() { return stumbleDirR; }
    public float getStumbleDirForward() { return stumbleDirF; }

    public void reset() {
        swayR = swayF = velR = velF = 0f;
        cooldown = 0f;
        stumbleFlag = false;
    }

    // ------------------------------------------------------------ symulacja

    public void update(float dt, Ctx c) {
        time += dt;
        if (cooldown > 0f) cooldown -= dt;

        float rightX = (float) Math.cos(c.yawRad), rightZ = (float) Math.sin(c.yawRad);
        float fwdX = (float) Math.sin(c.yawRad), fwdZ = -(float) Math.cos(c.yawRad);

        // --- sila wiatru: ~ v^2, podmuch zmienia ja 0.55..1.45 raza
        float ws = (float) Math.sqrt(c.windX * c.windX + c.windZ * c.windZ);
        float wf = 0f, fr = 0f, ff = 0f;
        if (ws > 0.1f) {
            wf = (ws / 18f) * (ws / 18f) * (0.55f + 0.9f * c.gust);
            float ux = c.windX / ws, uz = c.windZ / ws;
            fr = wf * (ux * rightX + uz * rightZ);
            ff = wf * (ux * fwdX + uz * fwdZ);
        }

        // --- drzenie ciala (zmeczenie, niedotlenienie, zimno, chwiejny most, wspinaczka)
        float micro = 0.10f + 0.60f * c.fatigue + 0.50f * c.hypoxia + 0.35f * c.cold
                + (c.onBridge ? 0.50f : 0f) + (c.climbing ? 0.20f : 0f) + (c.moving ? 0.10f : 0f);
        fr += noise(time * 5.3f, 1f) * micro * 0.35f;
        ff += noise(time * 4.1f, 9f) * micro * 0.22f;

        float gain = WIND_GAIN;
        if (c.brace) gain *= 0.6f;
        if (c.onBridge) gain *= 1.3f;
        if (!c.onGround) gain *= 1.5f;

        // --- sprezyna tlumiona (pol-niejawny Euler)
        velR += (fr * gain - STIFFNESS * swayR - DAMPING * velR) * dt;
        velF += (ff * gain - STIFFNESS * swayF - DAMPING * velF) * dt;
        swayR += velR * dt;
        swayF += velF * dt;

        // --- limit stabilnosci
        float stab = c.surface.balanceMul;
        if (c.brace) stab *= 1.45f;
        if (c.climbing) stab *= 1.20f;
        if (c.onBridge) stab *= 0.90f;
        if (!c.onGround) stab *= 0.50f;
        stab *= 1f - 0.35f * c.fatigue;
        stab *= 1f - 0.25f * c.hypoxia;
        limit = Math.max(0.25f, Math.min(2f, stab));

        float mag = (float) Math.sqrt(swayR * swayR + swayF * swayF);
        if (mag > limit) {
            if (cooldown <= 0f) {
                triggerStumble(mag, limit, rightX, rightZ, fwdX, fwdZ);
            } else {                                    // w trakcie "oglupienia" wychylenie nie rosnie bez konca
                float k = limit * 1.2f / mag;
                if (k < 1f) { swayR *= k; swayF *= k; }
            }
        }
    }

    private void triggerStumble(float mag, float lim, float rightX, float rightZ, float fwdX, float fwdZ) {
        stumbleStrength = Math.max(1f, Math.min(1.8f, mag / lim));
        stumbleDirR = swayR / mag;
        stumbleDirF = swayF / mag;
        stumbleWorldX = stumbleDirR * rightX + stumbleDirF * fwdX;
        stumbleWorldZ = stumbleDirR * rightZ + stumbleDirF * fwdZ;
        stumbleFlag = true;
        cooldown = 2.2f;                  // po potkniecie chwila na odzyskanie rownowagi
        swayR *= 0.10f;
        swayF *= 0.10f;
        velR *= 0.1f;
        velF *= 0.1f;
    }

    /** Gladki pseudo-szum 1D (suma sinusow) w [-1, 1]. */
    private static float noise(float t, float seed) {
        return (float) (Math.sin(t + seed) * 0.6 + Math.sin(t * 2.17 + seed * 1.7) * 0.3 + Math.sin(t * 4.9 + seed * 0.3) * 0.1);
    }
}
