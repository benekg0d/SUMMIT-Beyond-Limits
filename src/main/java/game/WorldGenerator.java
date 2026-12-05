package game;

/**
 * Teren low poly: wysokosc to czysta funkcja (ziarno, x, z), siatka trojkatow o boku CELL.
 * Dzieki temu chunki nie potrzebuja danych - kazdy sasiad liczy identyczne wierzcholki,
 * wiec nie ma szwow, a gracz moze zapytac o wysokosc w dowolnym punkcie.
 */
public class WorldGenerator {

    /** Bok pola siatki terenu w jednostkach swiata. */
    public static final float CELL = 2f;
    /** Bok komorki, w ktorej losujemy maksymalnie jedno drzewo. */
    public static final int TREE_CELL = 6;

    /** Przelicznik wysokosci swiata (jednostki) na metry n.p.m. pokazywane w HUD. */
    public static final float ALT_BASE = 3500f;
    public static final float ALT_SCALE = 18f;

    private static final float TREE_LINE = 34f;    // ok. 4100 m n.p.m.
    private static final float MAX_TERRAIN = 340f;
    private static final float MIN_TERRAIN = 4f;

    private static final float PEAK_SCALE = 330f;  // maks. dodatek od grani (szczyty ~8800 m)

    // --- ksztalt terenu 0.2.1: wezsze i plytsze doliny wzgledem powierzchni szczytow
    private static final float VALLEY_MASK_LO = -0.16f;   // 0.2.0: -0.08
    private static final float VALLEY_MASK_HI = 0.26f;    // 0.2.0:  0.32
    private static final float VALLEY_FLOOR = 14f;        // 0.2.0:  8
    private static final float VALLEY_RELIEF = 16f;       // 0.2.0: 22

    // --- lodospady
    private static final float ICE_BAND_LO = 0.93f, ICE_BAND_HI = 0.985f;
    private static final float ICE_MIN_H = 38f;
    private static final float CREVASSE_LO = 0.86f, CREVASSE_HI = 0.965f, CREVASSE_DEPTH = 16f;

    private final long seed;
    private final Noise continental, warp, massif, ridge, detail, forest, glacier, crack;

    public WorldGenerator(long seed) {
        this.seed = seed;
        this.continental = new Noise(seed);
        this.warp = new Noise(seed * 31 + 7);
        this.massif = new Noise(seed * 131 + 13);
        this.ridge = new Noise(seed * 53 + 101);
        this.detail = new Noise(seed * 7 + 3);
        this.forest = new Noise(seed * 977 + 29);
        this.glacier = new Noise(seed * 211 + 41);
        this.crack = new Noise(seed * 389 + 67);
    }

    // ------------------------------------------------------------ wysokosc

    public static float altitudeMeters(float worldY) {
        return ALT_BASE + worldY * ALT_SCALE;
    }

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    /**
     * Surowa wysokosc terenu w punkcie swiata (uzywana tylko w wierzcholkach siatki).
     * Himalaje: doliny polodowcowe + maski masywow + wielooktawowy szum grzbietowy (ridged),
     * ktory daje ostre granie i wielkie szczyty.
     */
    public float heightAt(float wx, float wz) {
        // zaburzenie domeny - grzbiety nie sa proste
        float ox = warp.fbm(wx * 0.0035f, wz * 0.0035f, 2) * 90f;
        float oz = warp.fbm(wx * 0.0035f + 31.7f, wz * 0.0035f - 17.3f, 2) * 90f;
        float x = wx + ox, z = wz + oz;

        // maska masywu: 0 = dolina, 1 = serce pasma. Prog przesuniety w dol (0.2.1):
        // masywy zajmuja wieksza czesc swiata, doliny zostaja waskimi przeleczami.
        float m = smooth(VALLEY_MASK_LO, VALLEY_MASK_HI, massif.fbm(x * 0.0016f, z * 0.0016f, 3));

        // ridged multifractal
        float r = 0f, amp = 1f, freq = 1f, ampSum = 0f, w = 1f;
        for (int i = 0; i < 5; i++) {
            float v = 1f - Math.abs(ridge.perlin(x * 0.0038f * freq + i * 13.1f, z * 0.0038f * freq - i * 7.7f));
            v *= v;
            v *= w;
            w = Math.max(0f, Math.min(1f, v * 1.6f));
            r += v * amp;
            ampSum += amp;
            amp *= 0.5f;
            freq *= 2.1f;
        }
        r /= ampSum;

        float c = (continental.fbm(wx * 0.005f, wz * 0.005f, 3) + 1f) * 0.5f;
        float valley = VALLEY_FLOOR + c * VALLEY_RELIEF;          // plytsze doliny (0.2.0: 8 + c * 22)
        float peaks = (float) Math.pow(Math.max(0f, r), 1.12f) * PEAK_SCALE;

        float h = valley + m * (peaks * (0.62f + 0.38f * m) + 42f * m);
        if (h > 250f) h = 250f + (h - 250f) * 0.5f;           // lagodne sciecie najwyzszych szczytow

        // lodospad: popekany lod miedzy szczytami (serakowe bloki + szczeliny)
        float ice = icefallAt(wx, wz, h);
        if (ice > 0.02f) h = applyIcefall(h, wx, wz, ice);

        h += detail.fbm(wx * 0.3f, wz * 0.3f, 2) * (0.8f + h * 0.012f) * (1f - 0.6f * ice); // chropowatosc rosnie z wysokoscia
        return Math.max(MIN_TERRAIN, Math.min(MAX_TERRAIN, h));
    }

    // ------------------------------------------------------------ lodospady

    /** Plaska (niezalezna od wysokosci) maska lodospadu: wijace sie pasy wzdluz zer szumu. */
    public float icefallPlanar(float wx, float wz) {
        float n = glacier.fbm(wx * 0.0042f + 11.3f, wz * 0.0042f - 5.7f, 2);
        return smooth(ICE_BAND_LO, ICE_BAND_HI, 1f - Math.abs(n));
    }

    /**
     * Sila lodospadu 0..1 w punkcie. Lodospad lezy na srednich wysokosciach masywu
     * (miedzy dolina a graniami), dlatego maske przycinamy wysokoscia h.
     */
    public float icefallAt(float wx, float wz, float h) {
        float planar = icefallPlanar(wx, wz);
        if (planar <= 0f) return 0f;
        return planar * smooth(ICE_MIN_H, ICE_MIN_H + 32f, h) * (1f - smooth(190f, 250f, h));
    }

    private float applyIcefall(float h, float wx, float wz, float ice) {
        // serakowe bloki: schodkowy szum (tarasy lodu)
        float s = crack.perlin(wx * 0.11f, wz * 0.11f) * 0.5f + 0.5f;
        float steps = s * 4f;
        float fl = (float) Math.floor(steps);
        float terr = (fl + smooth(0.55f, 1f, steps - fl)) / 4f;
        h += ice * (terr * 9f - 3.5f);

        // szczeliny: waskie, gleboki rowy (bywaja przekraczane mostami z drabin)
        float cr = 1f - Math.abs(crack.perlin(wx * 0.045f + 40f, wz * 0.045f + 9f));
        h -= ice * smooth(CREVASSE_LO, CREVASSE_HI, cr) * CREVASSE_DEPTH;
        return h;
    }

    // ------------------------------------------------------------ siatka

    /** Wysokosc wierzcholka siatki (gx, gz) = punkt swiata (gx * CELL, gz * CELL). */
    public float vertexHeight(int gx, int gz) {
        return heightAt(gx * CELL, gz * CELL);
    }

    /** Ktora przekatna dzieli pole (gx, gz): true = od (0,0) do (1,1). */
    public boolean diagonalA(int gx, int gz) {
        return (hash(gx, gz, 5) & 1) == 0;
    }

    /**
     * Dokladna wysokosc powierzchni (ta sama co na narysowanych trojkatach) -
     * uzywana przez gracza do chodzenia po terenie.
     */
    public float groundHeight(float x, float z) {
        float fx = x / CELL;
        float fz = z / CELL;
        int gx = (int) Math.floor(fx);
        int gz = (int) Math.floor(fz);
        float u = fx - gx;
        float v = fz - gz;

        float h00 = vertexHeight(gx, gz);
        float h10 = vertexHeight(gx + 1, gz);
        float h01 = vertexHeight(gx, gz + 1);
        float h11 = vertexHeight(gx + 1, gz + 1);

        if (diagonalA(gx, gz)) {
            return u >= v
                ? h00 + (h10 - h00) * (u - v) + (h11 - h00) * v
                : h00 + (h01 - h00) * (v - u) + (h11 - h00) * u;
        }
        return u + v <= 1f
            ? h00 + (h10 - h00) * u + (h01 - h00) * v
            : h11 + (h01 - h11) * (1f - u) + (h10 - h11) * (1f - v);
    }

    // ------------------------------------------------------------ kolory

    /** Materialy powierzchni (kanal 3 wyniku terrainColor; trafia do shadera jako aMat). */
    public static final float MAT_NONE = 0f, MAT_SNOW = 1f, MAT_ICE = 2f;

    /**
     * Kolor trojkata terenu. Od 0.2.1 CALY teren jest pokryty sniegiem albo lodem:
     * plaskie powierzchnie = swiezy snieg, strome zbocza = lod/szklanka, lodospady = bledny lod.
     * Skala nachylenia (ny = skladowa Y normalnej) i wysokosc daja "low polyowy" patchwork.
     * out[0..2] = RGB, out[3] = material (MAT_SNOW / MAT_ICE) - shader dorysowuje wzor lodu.
     */
    public void terrainColor(float ny, float avgY, float cx, float cz, int gx, int gz, int tri, float[] out) {
        float jitter = 0.95f + 0.10f * rand01(gx, gz, 20 + tri);
        float t = rand01(gx, gz, 33 + tri);
        float ice = icefallAt(cx, cz, avgY);
        float r, g, b, mat;

        if (ice > 0.25f) {
            // lodospad: jasne gorne plaszczyzny serakow, ciemnoniebieskie sciany szczelin
            if (ny > 0.80f)      { r = 0.80f + 0.06f * t; g = 0.91f; b = 1.00f; }
            else if (ny > 0.50f) { r = 0.60f; g = 0.78f + 0.04f * t; b = 0.96f; }
            else                 { r = 0.34f + 0.06f * t; g = 0.58f + 0.06f * t; b = 0.86f; }
            mat = MAT_ICE;
        } else if (ny < 0.45f) {
            // pionowe sciany: lod szklanka i szadz
            r = 0.62f + 0.05f * t; g = 0.75f + 0.04f * t; b = 0.90f;
            mat = MAT_ICE;
        } else if (ny < 0.70f) {
            if (t < 0.30f) { r = 0.70f; g = 0.82f; b = 0.94f; mat = MAT_ICE; }       // plamy lodu
            else           { r = 0.84f; g = 0.89f; b = 0.96f; mat = MAT_SNOW; }      // snieg zbity wiatrem
        } else {
            float low = 1f - smooth(20f, 70f, avgY);             // doliny: snieg lekko szary/niebieski
            if (avgY > 70f && ny > 0.90f && t > 0.86f) {
                r = 0.76f; g = 0.88f; b = 0.98f; mat = MAT_ICE;  // plaski lod lodowcowy
            } else {
                r = 0.96f - 0.08f * low; g = 0.975f - 0.05f * low; b = 1.0f - 0.02f * low;
                mat = MAT_SNOW;
            }
        }
        out[0] = Math.min(1f, r * jitter);
        out[1] = Math.min(1f, g * jitter);
        out[2] = Math.min(1f, b * jitter);
        out[3] = mat;
    }

    // ------------------------------------------------------------ miejsca startowe

    /**
     * Obozowisko bazowe: plaska, niska dolina blisko poczatku swiata. Deterministyczne dla ziarna.
     * Zwraca {x, z}.
     */
    public float[] findSpawn() {
        float bestScore = Float.MAX_VALUE;
        float bx = 8f, bz = 8f;
        for (int i = -40; i <= 40; i++) {
            for (int j = -40; j <= 40; j++) {
                float x = i * 10f + 0.5f, z = j * 10f + 0.5f;
                float h = heightAt(x, z);
                float sx = heightAt(x + 6f, z) - heightAt(x - 6f, z);
                float sz = heightAt(x, z + 6f) - heightAt(x, z - 6f);
                float slope = (float) Math.sqrt(sx * sx + sz * sz) / 12f;
                float dist = (float) Math.sqrt(x * x + z * z);
                float score = h + slope * 40f + dist * 0.05f;
                if (score < bestScore) {
                    bestScore = score;
                    bx = x;
                    bz = z;
                }
            }
        }
        return new float[]{bx, bz};
    }

    /** Najwyzszy punkt w promieniu (do kamery tla menu). Zwraca {x, z, y}. */
    public float[] findHighest(float cx, float cz, float radius) {
        float best = -1f, bx = cx, bz = cz;
        for (float x = cx - radius; x <= cx + radius; x += 25f) {
            for (float z = cz - radius; z <= cz + radius; z += 25f) {
                float h = heightAt(x, z);
                if (h > best) { best = h; bx = x; bz = z; }
            }
        }
        return new float[]{bx, bz, best};
    }

    // ------------------------------------------------------------ drzewa

    private float treeProbability(int cellX, int cellZ) {
        float f = forest.fbm((cellX + 0.5f) * TREE_CELL * 0.02f, (cellZ + 0.5f) * TREE_CELL * 0.02f, 2);
        return 0.05f + Math.min(0.85f, Math.max(0f, f) * 2.4f); // lasy skupiskami + pojedyncze drzewa
    }

    /** Drzewo w komorce (cellX, cellZ) albo null. Pozycja jest losowana w obrebie komorki. */
    public Tree treeInCell(int cellX, int cellZ) {
        if (rand01(cellX, cellZ, 50) >= treeProbability(cellX, cellZ)) return null;

        float x = cellX * TREE_CELL + 1f + 4f * rand01(cellX, cellZ, 51);
        float z = cellZ * TREE_CELL + 1f + 4f * rand01(cellX, cellZ, 52);
        float y = groundHeight(x, z);
        if (y >= TREE_LINE - 6f * rand01(cellX, cellZ, 56)) return null;

        // nie sadzimy na stromiznach
        float sx = groundHeight(x + 1.5f, z) - groundHeight(x - 1.5f, z);
        float sz = groundHeight(x, z + 1.5f) - groundHeight(x, z - 1.5f);
        if (Math.sqrt(sx * sx + sz * sz) / 3f > 0.65f) return null;

        float height = 5.5f + 4.5f * rand01(cellX, cellZ, 53);
        int kind = rand01(cellX, cellZ, 54) < 0.55f ? Tree.PINE : Tree.BROADLEAF;
        return new Tree(x, z, y, height, 0.30f + 0.04f * height, kind, hash(cellX, cellZ, 55));
    }

    // ------------------------------------------------------------ hash

    private float rand01(int x, int z, int salt) {
        return (hash(x, z, salt) >>> 8) / (float) (1 << 24);
    }

    public int hash(int x, int z, int salt) {
        long h = seed ^ (x * 0x632BE59BD9B4E019L) ^ (z * 0x9E3779B97F4A7C15L) ^ (salt * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return (int) h;
    }
}
