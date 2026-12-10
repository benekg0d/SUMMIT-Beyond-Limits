package game;

import java.util.Random;

/**
 * System chwytow i punktow podparcia (0.2.3) - serce wspinaczki.
 *
 * Wspinacz ma cztery punkty kontaktu ze zboczem: lewa/prawa reka (LH, RH) i lewa/prawa stopa (LF, RF).
 * Kazdy ma jakosc 0..1. Co ok. 0.9 m przebytej drogi "chwytamy" kolejny punkt (w rytmie LH, RF, RH, LF).
 * Jakosc nowego chwytu zalezy od podloza (SurfaceType.holdQuality) i od deterministycznej mapy chwytow
 * w terenie (ten sam stok daje te same chwyty), a lina stala zawsze daje swietny chwyt.
 *
 *  - PODPARCIE = 0.55 * srednia z rak + 0.45 * srednia z nog. Dobre podparcie przyspiesza wspinaczke,
 *    obniza zuzycie rak i chroni przed poslizgiem. Trzy dobre punkty to POZYCJA ODPOCZYNKOWA - rece sie regeneruja.
 *  - CHWYTY SIE URYWAJA: sypiace sie od sniegu, pekajace od lodu, slabe z natury; szybciej w podmuchach
 *    i przy zmeczonych rekach. Utrata chwytu = szarpniecie + wzrost ryzyka poslizgu.
 *  - RECE (Vitals.arms) to osobna wytrzymalosc: wisza na stromym stoku kosztuja, a przy niskim stanie
 *    rosnie ryzyko PUSZCZENIA CHWYTU (rece 0 = spadasz).
 *
 * Klasa nie zna swiata - dostaje kontekst {@link Ctx}; deterministycznosc chwytow zapewnia hash generatora.
 */
public final class ClimbingSystem {

    public static final int LH = 0, RH = 1, LF = 2, RF = 3;
    private static final String[] NAMES = {"LR", "PR", "LN", "PN"};
    private static final int[] ORDER = {LH, RF, RH, LF};   // rytm wspinaczki: przeciwlegle konczyny
    private static final float REACH = 0.9f;               // co tyle metrow nowy chwyt
    public static final float ARMS_WARN = 28f;             // ponizej: ostrzezenie i drzenie rak
    public static final float ARMS_RISK = 18f;             // ponizej: rosnace ryzyko puszczenia

    /** Dane wejsciowe na klatke (wypelnia Player). */
    public static final class Ctx {
        public SurfaceType surface = SurfaceType.HARD_SNOW;
        public float x, z;                 // pozycja
        public float dirX, dirZ;           // kierunek ruchu / wspinaczki (jednostkowy)
        public float slopeTan;
        public boolean active;             // czy wisimy na zboczu (slope > prog marszu) albo schodzimy stromo
        public boolean moving;
        public boolean descending;
        public float movedDist;            // przebyta droga w tej klatce
        public boolean roped;              // lina stala w zasiegu
        public boolean brace;
        public float windK, gust;          // 0..1
        public float cold;                 // 0..1
        public float legStamina;           // 0..100
    }

    private final WorldGenerator gen;
    private final Random rng;
    private final float[] q = {1f, 1f, 1f, 1f};
    private boolean active;
    private float travelled;
    private int nextSlot;
    private float support = 1f;
    private float armDrain;                // aktualne zuzycie rak [/s]
    private boolean resting;

    private int failedSlot = -1;           // zdarzenie: urwany chwyt
    private boolean gripLost;              // zdarzenie: puszczenie chwytu (rece)
    private boolean warnedArms;

    public ClimbingSystem(WorldGenerator gen, long seed) {
        this.gen = gen;
        this.rng = new Random(seed * 7919L + 13L);
    }

    // ------------------------------------------------------------ odczyt

    public boolean isActive() { return active; }
    public float getSupport() { return active ? support : 0f; }
    public float getContact(int slot) { return q[slot]; }
    public boolean isResting() { return resting; }
    public float getArmDrain() { return armDrain; }
    public static String slotName(int slot) { return NAMES[slot]; }

    public float getHands() { return (q[LH] + q[RH]) * 0.5f; }
    public float getFeet() { return (q[LF] + q[RF]) * 0.5f; }

    public int goodContacts() {
        int n = 0;
        for (float v : q) if (v > 0.35f) n++;
        return n;
    }

    /** Numer urwanego chwytu albo -1. Odczyt zeruje. */
    public int consumeHoldFailed() { int s = failedSlot; failedSlot = -1; return s; }

    /** Rece puscily (zmeczenie). Odczyt zeruje. */
    public boolean consumeGripLost() { boolean b = gripLost; gripLost = false; return b; }

    public void reset() {
        for (int i = 0; i < 4; i++) q[i] = 1f;
        active = false;
        travelled = 0f;
        support = 1f;
        armDrain = 0f;
        resting = false;
        failedSlot = -1;
        gripLost = false;
        warnedArms = false;
    }

    // ------------------------------------------------------------ mapa chwytow

    /**
     * Jakosc chwytu w punkcie (x, z) na podlozu: komorki ~0.8 m, deterministyczny hash.
     * Zwraca 0..1; srednia zalezy od SurfaceType.holdQuality.
     */
    public float holdQualityAt(float x, float z, SurfaceType surface, boolean roped) {
        if (roped) return 1f;
        int cx = (int) Math.floor(x / 0.8f), cz = (int) Math.floor(z / 0.8f);
        float h = (gen.hash(cx, cz, 4242) >>> 8) / (float) (1 << 24);
        float v = surface.holdQuality * (0.45f + 0.75f * h);
        return Math.max(0f, Math.min(1f, v));
    }

    // ------------------------------------------------------------ symulacja

    public void update(float dt, Ctx c, Vitals v) {
        armDrain = 0f;
        failedSlot = -1;
        resting = false;

        if (!c.active) {
            // nie wisimy na zboczu: rece odpoczywaja (szybciej na postoju), chwyty "wracaja do normy"
            active = false;
            for (int i = 0; i < 4; i++) q[i] += (1f - q[i]) * Math.min(1f, dt * 2f);
            float regen = c.moving ? 4.5f : 9f;
            v.updateArms(dt, 0f, regen);
            warnedArms = v.getArms() > ARMS_WARN + 10f ? false : warnedArms;
            return;
        }
        if (!active) {                           // wejscie na zbocze: zaczynamy od sensownego ulozenia ciala
            active = true;
            travelled = 0f;
            for (int i = 0; i < 4; i++) q[i] = holdQualityAt(c.x + (i % 2 == 0 ? -0.25f : 0.25f), c.z, c.surface, c.roped);
        }

        // --- kolejne chwyty w rytmie wspinaczki
        if (c.moving) travelled += c.movedDist;
        while (travelled >= REACH) {
            travelled -= REACH;
            int slot = ORDER[nextSlot];
            nextSlot = (nextSlot + 1) % ORDER.length;
            boolean hand = slot == LH || slot == RH;
            float lateral = (slot == LH || slot == LF) ? -0.28f : 0.28f;
            float ahead = hand ? REACH : 0.15f;
            float sx = -c.dirZ, sz = c.dirX;
            float tx = c.x + c.dirX * ahead + sx * lateral;
            float tz = c.z + c.dirZ * ahead + sz * lateral;
            if (c.descending) {                  // schodzac, stopy szukaja chwytow z tylu (pod soba)
                tx = c.x + c.dirX * (hand ? 0.5f : REACH) + sx * lateral;
                tz = c.z + c.dirZ * (hand ? 0.5f : REACH) + sz * lateral;
            }
            q[slot] = holdQualityAt(tx, tz, c.surface, c.roped);
        }
        if (c.roped) for (int i = 0; i < 4; i++) q[i] = Math.max(q[i], i < 2 ? 0.95f : 0.8f);   // lina = dobry chwyt

        // zmeczone nogi drza - stopy trzymaja gorzej
        float legK = c.legStamina < 12f ? 0.6f + 0.4f * (c.legStamina / 12f) : 1f;
        float hands = getHands();
        float feet = getFeet() * legK;
        support = 0.55f * hands + 0.45f * feet;

        // --- urywanie sie chwytow
        float windFail = 1f + 1.2f * c.windK * (0.5f + c.gust);
        float armsLow = v.getArms() < ARMS_RISK ? 1f + (ARMS_RISK - v.getArms()) / ARMS_RISK * 2f : 1f;
        for (int i = 0; i < 4; i++) {
            if (q[i] <= 0f || c.roped) continue;
            float weak = (1f - q[i]);
            float rate = weak * weak * weak * 0.10f + (q[i] < 0.5f ? c.surface.brittle * 0.03f : 0f);
            if (i >= 2) rate *= 0.6f;            // stopy obciazone mniej, rzadziej sie urywaja
            rate *= windFail * armsLow;
            if (c.moving) rate *= 1.2f;
            if (rng.nextFloat() < rate * dt) {
                q[i] *= i >= 2 ? 0.25f : 0f;      // reka odpada calkiem, stopa tylko sie osuwa
                failedSlot = i;
            }
        }

        // --- rece: koszt wiszenia/wspinania albo regeneracja w pozycji odpoczynkowej
        float steepT = Math.max(0f, Math.min(1f, (c.slopeTan - Player.WALK_MAX_SLOPE) / 1.2f));
        float base = 1.2f + 1.8f * steepT;
        float holdFactor = 1.25f - 0.60f * hands;
        float drain = base * holdFactor * (1f + 0.8f * c.windK * (0.5f + c.gust)) * (1f + 0.5f * c.cold) * c.surface.effortMul;
        if (c.roped) drain *= 0.45f;
        if (c.descending) drain *= 0.5f;
        if (!c.moving) drain *= 0.55f;           // wiszenie bez ruchu kosztuje mniej

        boolean restStance = !c.moving && (c.roped || (goodContacts() >= 3 && feet >= 0.5f && c.slopeTan < 1.7f));
        if (restStance || c.brace && !c.moving && goodContacts() >= 3) {
            resting = true;
            v.updateArms(dt, 0f, c.roped ? 6f : 4f);
        } else {
            armDrain = drain;
            v.updateArms(dt, drain, 0f);
        }

        // --- puszczenie chwytu: niskie rece = rosnace ryzyko, zero = spadasz
        float arms = v.getArms();
        if (!c.roped) {
            if (arms <= 0.01f || v.isArmsExhausted() && arms < 5f) {
                gripLost = true;
            } else if (arms < ARMS_RISK) {
                float risk = (ARMS_RISK - arms) / ARMS_RISK;
                float p = risk * risk * 0.5f;     // do 0.5/s tuz przy zerze
                if (rng.nextFloat() < p * dt) gripLost = true;
            }
        }
    }

    /** Ostrzezenie, gdy rece zblizaja sie do wyczerpania (raz na odpoczynek). */
    public boolean consumeArmsWarning(Vitals v) {
        if (!warnedArms && v.getArms() < ARMS_WARN) {
            warnedArms = true;
            return true;
        }
        return false;
    }
}
