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
    private static final float MIN_TERRAIN = -60f;   // 0.3.0: Phakding (2610 m) lezy ponizej dawnej bazy 3500 m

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

    /** Bok komorki, w ktorej losujemy maksymalnie jeden glaz. */
    public static final int ROCK_CELL = 9;
    private static final float SOFT_CAP = 245f;

    private final long seed;
    private final EverestRegion region;
    private final Noise continental, warp, massif, ridge, detail, forest, glacier, crack;

    public WorldGenerator(long seed) {
        this.seed = seed;
        this.region = new EverestRegion(seed);
        this.continental = new Noise(seed);
        this.warp = new Noise(seed * 31 + 7);
        this.massif = new Noise(seed * 131 + 13);
        this.ridge = new Noise(seed * 53 + 101);
        this.detail = new Noise(seed * 7 + 3);
        this.forest = new Noise(seed * 977 + 29);
        this.glacier = new Noise(seed * 211 + 41);
        this.crack = new Noise(seed * 389 + 67);
    }

    /** Region Everestu (trasa, obozy, szczeliny, budynki) - staly szkielet + szczegoly z ziarna. */
    public EverestRegion region() { return region; }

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
     *
     * 0.3.0 (region Everestu): trzy warstwy.
     *  1) "podloga" regionu - gladka wysokosc doliny wynikajaca ze stalej trasy Lukla -> C3 (EverestRegion),
     *  2) gory: te same szumy grzbietowe co dawniej (zalezne od ziarna), ale rosnace od podlogi, z miekkim
     *     sufitem ponizej Everestu oraz prawdziwymi szczytami (Everest, Lhotse, Nuptse ...) na stalych miejscach,
     *  3) korytarz trasy: w poblizu sciezki wysokosc jest dokladnie wysokoscia docelowa (+ lekki szum),
     *     wiec trasa jest zawsze przejezdna niezaleznie od ziarna. Szczeliny sa wykopywane na koncu.
     */
    public float heightAt(float wx, float wz) {
        float[] q = region.query(wx, wz);
        float d = q[0];
        float routeA = q[1], rc = q[2], rb = q[3], ice01 = q[4], platform = q[5];
        float farD = region.farDistance(wx, wz);

        float floorH = region.floorAt(wx, wz);
        // daleko od regionu podloga wraca do "dzikiej" wartosci, zeby swiat nie konczyl sie plaskowyzem
        floorH += (floorH * 0.5f + 35f - floorH) * smooth(160f, 460f, farD);

        float h = mountains(wx, wz, floorH, farD);

        // korytarz trasy
        float w = 1f - smooth(rc, rb, d);
        if (w > 0f) {
            h += (routeA - h) * w;
            h += detail.fbm(wx * 0.11f + 5f, wz * 0.11f - 9f, 2) * 0.35f * w * (1f - platform);
        }

        // lodospad (strefa regionu + dzikie lodowce poza nim)
        float ice = icefallAt(wx, wz, h);
        if (ice > 0.02f) h = applyIcefall(h, wx, wz, ice * (1f - w));

        h -= region.crevasseCarve(wx, wz);

        // chropowatosc: znika na trasie, platformach obozow i na samym szczycie Everestu
        float summitFlat = 0f;
        {
            EverestRegion.Peak ev = EverestRegion.peaks()[0];
            float dx = wx - ev.x, dz = wz - ev.z;
            float dd = (float) Math.sqrt(dx * dx + dz * dz);
            summitFlat = 1f - smooth(2f, 10f, dd);
        }
        float rough = (1f - 0.88f * w) * (1f - platform) * (1f - summitFlat);
        if (rough > 0.001f) {
            h += detail.fbm(wx * 0.3f, wz * 0.3f, 2) * (0.8f + Math.max(0f, h) * 0.012f) * (1f - 0.6f * ice) * rough;
        }
        return Math.max(MIN_TERRAIN, Math.min(MAX_TERRAIN, h));
    }

    /** Gory: ridged multifractal rosnacy od podlogi regionu. */
    private float mountains(float wx, float wz, float floorH, float routeDist) {
        float ox = warp.fbm(wx * 0.0035f, wz * 0.0035f, 2) * 90f;
        float oz = warp.fbm(wx * 0.0035f + 31.7f, wz * 0.0035f - 17.3f, 2) * 90f;
        float x = wx + ox, z = wz + oz;

        float m0 = smooth(VALLEY_MASK_LO, VALLEY_MASK_HI, massif.fbm(x * 0.0016f, z * 0.0016f, 3));
        float m = 0.40f + 0.60f * m0;

        float r = 0f, amp = 1f, freq = 1f, ampSum = 0f, wgt = 1f;
        for (int i = 0; i < 5; i++) {
            float v = 1f - Math.abs(ridge.perlin(x * 0.0038f * freq + i * 13.1f, z * 0.0038f * freq - i * 7.7f));
            v *= v;
            v *= wgt;
            wgt = Math.max(0f, Math.min(1f, v * 1.6f));
            r += v * amp;
            ampSum += amp;
            amp *= 0.5f;
            freq *= 2.1f;
        }
        r /= ampSum;

        float c = (continental.fbm(wx * 0.005f, wz * 0.005f, 3) + 1f) * 0.5f;
        float peaks = (float) Math.pow(Math.max(0f, r), 1.12f) * PEAK_SCALE;

        float low = smooth(-30f, 130f, floorH);                 // w dolinach nizszych gory sa mniej dramatyczne
        float rScale = 0.30f + 0.50f * low;
        float rel = (m * (peaks * (0.62f + 0.38f * m) + 42f * m)) * rScale + VALLEY_RELIEF * c * 0.6f;
        // sciany doliny: rosna z odlegloscia od trasy
        float walls = (8f + 48f * smooth(40f, 260f, Math.min(routeDist, 400f))) * (0.6f + 0.4f * low);
        float above = walls + rel;
        float maxAbove = Math.max(25f, 238f - floorH);          // losowe szczyty nie przekrocza Everestu
        float xx = above / maxAbove;
        float h = floorH + maxAbove * xx / (float) Math.sqrt(1f + xx * xx);
        if (h > SOFT_CAP) h = SOFT_CAP + 18f * (1f - (float) Math.exp(-(h - SOFT_CAP) / 40f));

        // prawdziwe szczyty na stalych miejscach (ksztalt stozkowy + lekkie postrzepienie grzbietem)
        for (EverestRegion.Peak pk : EverestRegion.peaks()) {
            float dx = wx - pk.x, dz = wz - pk.z;
            float d2 = dx * dx + dz * dz, rr = pk.radius * pk.radius;
            if (d2 >= rr) continue;
            float t = (float) Math.sqrt(d2) / pk.radius;
            float prof = (float) Math.pow(1f - smooth(0f, 1f, t), 1.6f);
            float yP = (pk.altM - ALT_BASE) / ALT_SCALE;
            float jag = 1f - 0.18f * (1f - r) * smooth(0.06f, 0.5f, t);
            h = Math.max(h, yP * prof * jag);
        }
        return h;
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
        float[] q = region.query(wx, wz);
        float zone = q[4] * (1f - smooth(0.75f * q[3], 1.25f * q[3], q[0]));
        float planar = icefallPlanar(wx, wz);
        float wild = planar * smooth(ICE_MIN_H, ICE_MIN_H + 32f, h) * (1f - smooth(190f, 250f, h)) * 0.6f;
        float real = zone * (0.7f + 0.3f * planar);
        return Math.max(wild, real);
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
     * Rodzaj podloza trojkata terenu. To JEDYNE zrodlo prawdy: z niego liczony jest kolor
     * (terrainColor) i fizyka wspinaczki (surfaceAt), wiec gracz widzi to, po czym stapa.
     * ny = skladowa Y normalnej (1 = plasko), (cx, cz) = srodek trojkata, tri = 0/1.
     *
     * Rozklad: lodospady i bardzo strome sciany = lod; srednio strome = twardy snieg z plamami
     * lodu; lagodniejsze = swiezy snieg w "plamach" zalezacych od wiatru (spokojne kotly
     * zatrzymuja swiezy snieg, wystawione grzbiety maja twardy).
     */
    /** Granica wiecznego sniegu (jednostki wysokosci): ok. 4900 m, lekko falujaca. */
    public float snowLine(float x, float z) {
        return 76f + 9f * glacier.perlin(x * 0.01f + 3f, z * 0.01f - 8f);
    }

    public SurfaceType surfaceOf(float ny, float avgY, float cx, float cz, int gx, int gz, int tri) {
        float t = rand01(gx, gz, 33 + tri);
        if (icefallAt(cx, cz, avgY) > 0.25f) return SurfaceType.ICE;
        float line = snowLine(cx, cz);
        if (avgY < line + 8f) {                                   // 0.3.0: ponizej granicy sniegu - grunt
            float pg = 1f - smooth(line - 8f, line + 8f, avgY);
            if (rand01(gx, gz, 60 + tri) < pg) return SurfaceType.GROUND;
        }
        if (ny < 0.45f) return SurfaceType.ICE;
        if (ny < 0.70f) return t < 0.30f ? SurfaceType.ICE : SurfaceType.HARD_SNOW;
        if (avgY > 70f && ny > 0.90f && t > 0.86f) return SurfaceType.ICE;      // plaski lod lodowcowy

        float t2 = rand01(gx, gz, 41 + tri);
        float zone = glacier.perlin(cx * 0.02f + 7f, cz * 0.02f - 3f) * 0.5f + 0.5f;   // spojne plamy ok. 50 jednostek
        float m = 0.65f * zone + 0.35f * t2;
        float freshLimit = ny > 0.92f ? 0.62f : (ny > 0.80f ? 0.50f : 0.36f);          // stromo = snieg splywa
        return m < freshLimit ? SurfaceType.FRESH_SNOW : SurfaceType.HARD_SNOW;
    }

    /**
     * Rodzaj podloza w punkcie (x, z) - ten sam trojkat i te same parametry co w siatce chunka.
     * Jesli normal != null, zapisuje tam jednostkowa normalna terenu (ny &gt; 0).
     */
    public SurfaceType surfaceAt(float x, float z, float[] normal) {
        float fx = x / CELL, fz = z / CELL;
        int gx = (int) Math.floor(fx), gz = (int) Math.floor(fz);
        float u = fx - gx, v = fz - gz;
        float x0 = gx * CELL, x1 = x0 + CELL, z0 = gz * CELL, z1 = z0 + CELL;
        float h00 = vertexHeight(gx, gz), h10 = vertexHeight(gx + 1, gz);
        float h01 = vertexHeight(gx, gz + 1), h11 = vertexHeight(gx + 1, gz + 1);

        float ax, ay, az, bx, by, bz, cx, cy, cz;
        int tri;
        if (diagonalA(gx, gz)) {
            if (u < v) { tri = 0; ax = x0; ay = h00; az = z0; bx = x0; by = h01; bz = z1; cx = x1; cy = h11; cz = z1; }
            else       { tri = 1; ax = x0; ay = h00; az = z0; bx = x1; by = h11; bz = z1; cx = x1; cy = h10; cz = z0; }
        } else {
            if (u + v <= 1f) { tri = 0; ax = x0; ay = h00; az = z0; bx = x0; by = h01; bz = z1; cx = x1; cy = h10; cz = z0; }
            else             { tri = 1; ax = x1; ay = h10; az = z0; bx = x0; by = h01; bz = z1; cx = x1; cy = h11; cz = z1; }
        }
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
        float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float nx = e1y * e2z - e1z * e2y;
        float ny = e1z * e2x - e1x * e2z;
        float nz = e1x * e2y - e1y * e2x;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (normal != null) {
            float sgn = ny < 0f ? -1f : 1f;
            normal[0] = sgn * nx / len;
            normal[1] = sgn * ny / len;
            normal[2] = sgn * nz / len;
        }
        return surfaceOf(Math.abs(ny) / len, (ay + by + cy) / 3f, (ax + bx + cx) / 3f, (az + bz + cz) / 3f, gx, gz, tri);
    }

    /**
     * Kolor trojkata terenu. Od 0.2.1 CALY teren jest pokryty sniegiem albo lodem; od 0.2.3 rodzaj
     * podloza (SurfaceType) decyduje tez o fizyce: swiezy snieg jest najjasniejszy, twardy - lekko
     * szaroniebieski, lod - blekitny.
     * out[0..2] = RGB, out[3] = material (MAT_SNOW / MAT_ICE) - shader dorysowuje wzor lodu.
     */
    public void terrainColor(float ny, float avgY, float cx, float cz, int gx, int gz, int tri, float[] out) {
        float jitter = 0.95f + 0.10f * rand01(gx, gz, 20 + tri);
        float t = rand01(gx, gz, 33 + tri);
        float ice = icefallAt(cx, cz, avgY);
        SurfaceType st = surfaceOf(ny, avgY, cx, cz, gx, gz, tri);
        float r, g, b, mat;

        if (st == SurfaceType.ICE) {
            mat = MAT_ICE;
            if (ice > 0.25f) {
                // lodospad: jasne gorne plaszczyzny serakow, ciemnoniebieskie sciany szczelin
                if (ny > 0.80f)      { r = 0.80f + 0.06f * t; g = 0.91f; b = 1.00f; }
                else if (ny > 0.50f) { r = 0.60f; g = 0.78f + 0.04f * t; b = 0.96f; }
                else                 { r = 0.34f + 0.06f * t; g = 0.58f + 0.06f * t; b = 0.86f; }
            } else if (ny < 0.45f) {                      // pionowe sciany: lod szklanka i szadz
                r = 0.62f + 0.05f * t; g = 0.75f + 0.04f * t; b = 0.90f;
            } else if (ny < 0.70f) {                      // plamy lodu na zboczu
                r = 0.70f; g = 0.82f; b = 0.94f;
            } else {                                      // plaski lod lodowcowy
                r = 0.76f; g = 0.88f; b = 0.98f;
            }
        } else if (st == SurfaceType.GROUND) {
            // ziemia -> trawa/krzewy nisko, kamienisty grunt wyzej; stromo = odsloniete skaly
            float lush = 1f - smooth(18f, 62f, avgY);                 // ponizej ok. 4000 m zielono
            float rocky = Math.max(smooth(0.55f, 0.85f, 1f - ny), smooth(40f, 80f, avgY) * 0.8f);
            float er = 0.58f + 0.08f * t, eg = 0.50f + 0.06f * t, eb = 0.36f;          // sucha ziemia
            float gr = 0.30f + 0.06f * t, gg = 0.46f + 0.08f * t, gb = 0.24f;          // trawa
            float rr = 0.45f + 0.05f * t, rg = 0.43f + 0.05f * t, rb2 = 0.42f;         // skala
            r = er + (gr - er) * lush; g = eg + (gg - eg) * lush; b = eb + (gb - eb) * lush;
            r += (rr - r) * rocky; g += (rg - g) * rocky; b += (rb2 - b) * rocky;
            mat = MAT_NONE;
        } else if (st == SurfaceType.HARD_SNOW) {
            r = 0.85f; g = 0.90f; b = 0.965f;             // snieg zbity wiatrem
            mat = MAT_SNOW;
        } else {
            float low = 1f - smooth(20f, 70f, avgY);      // doliny: snieg lekko szary/niebieski
            r = 0.97f - 0.08f * low; g = 0.985f - 0.05f * low; b = 1.0f - 0.02f * low;
            mat = MAT_SNOW;
        }
        out[0] = Math.min(1f, r * jitter);
        out[1] = Math.min(1f, g * jitter);
        out[2] = Math.min(1f, b * jitter);
        out[3] = mat;
    }

    // ------------------------------------------------------------ miejsca startowe

    /** Miejsce startu: plaskowyz w Lukli (stala pozycja, niezalezna od ziarna). Zwraca {x, z}. */
    public float[] findSpawn() {
        return region.start();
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
        float[] q = region.query(x, z);
        if (q[0] < 4.5f || q[5] > 0.02f) return null;              // trasa i platformy obozow wolne od drzew
        if (region.crevasseCarve(x, z) > 0.01f) return null;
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

    // ------------------------------------------------------------ glazy

    /** Glaz w komorce (ROCK_CELL) albo null. Mniej glazow tam, gdzie lezy gleboki snieg; rdzen trasy zawsze wolny. */
    public Rock rockInCell(int cellX, int cellZ) {
        float x = cellX * ROCK_CELL + 1.5f + (ROCK_CELL - 3f) * rand01(cellX, cellZ, 70);
        float z = cellZ * ROCK_CELL + 1.5f + (ROCK_CELL - 3f) * rand01(cellX, cellZ, 71);
        float fl = region.floorAt(x, z);
        float p = 0.20f * (1f - 0.75f * smooth(20f, 170f, fl));
        if (rand01(cellX, cellZ, 72) >= p) return null;
        float[] q = region.query(x, z);
        float u = rand01(cellX, cellZ, 73);
        float radius = 0.5f + 2.3f * u * u * (0.6f + 0.4f * u);
        if (q[0] < q[2] + radius + 1f || q[5] > 0.02f) return null;
        if (region.crevasseCarve(x, z) > 0.01f || region.nearCrevasse(x, z, radius + 2f)) return null;
        return new Rock(x, z, groundHeight(x, z), radius, hash(cellX, cellZ, 74), rand01(cellX, cellZ, 75));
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
