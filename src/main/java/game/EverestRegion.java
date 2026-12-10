package game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Region Mount Everestu (0.3.0): STALY szkielet geograficzny + proceduralne szczegoly zalezne od ziarna.
 *
 * STALE (niezalezne od ziarna): polozenie miejscowosci i obozow (wspolrzedne geograficzne przeliczone na
 * jednostki swiata, 1 jednostka = 18 m w poziomie i w pionie), kolejnosc punktow trasy, docelowe wysokosci,
 * ustawienie szczytow (Everest, Lhotse, Nuptse, Ama Dablam ...).
 *
 * LOSOWE (z ziarna): meandry sciezki miedzy punktami, szczeliny i ich mosty, rozmieszczenie namiotow i domow
 * w obozowiskach (oraz - w WorldGenerator - szczegolowe ksztaltowanie gor, skaly, drzewa, lod).
 *
 * Trasa to sciezka lamana z gwarantowana przejezdnoscia: wzdluz niej wysokosc terenu jest dokladnie
 * wysokoscia docelowa (z lagodnym profilem), a jej "rdzen" (promien rc) jest wolny od drzew, skal i
 * szczelin, poza szczelinami przekraczanymi mostami z drabin.
 */
public final class EverestRegion {

    public enum Kind { VILLAGE, CAMP, TRAIL }

    /** Rodzaj odcinka trasy (wplywa na lod i szczeliny). Kolejnosc = ranga przy laczeniu odcinkow. */
    public enum Zone { TREK, GLACIER, ICEFALL, CWM, FACE }

    public static final float HSCALE = WorldGenerator.ALT_SCALE;   // metrow na jednostke w poziomie

    public static final class Waypoint {
        public final String key;
        public final float lat, lon, altM;
        public final Kind kind;
        public final Zone zone;
        public final float platformR, rc, rb;
        public float x, z, y;                // jednostki swiata; y = wysokosc docelowa (jednostki)

        Waypoint(String key, double lat, double lon, float altM, Kind kind, Zone zone, float platformR, float rc, float rb) {
            this.key = key;
            this.lat = (float) lat;
            this.lon = (float) lon;
            this.altM = altM;
            this.kind = kind;
            this.zone = zone;
            this.platformR = platformR;
            this.rc = rc;
            this.rb = rb;
        }
    }

    public static final class Peak {
        public final String key;
        public final float x, z, altM, radius;

        Peak(String key, double lat, double lon, float altM, float radius) {
            this.key = key;
            float[] p = toWorld(lat, lon);
            this.x = p[0];
            this.z = p[1];
            this.altM = altM;
            this.radius = radius;
        }
    }

    /** Szczelina przecinajaca trase (zawsze z mostem z drabin). */
    public static final class Crevasse {
        public final float cx, cz;
        public final float ax, az;           // os krotka (kierunek mostu)
        public final float lx, lz;           // os dluga
        public final float halfW, halfL, depth, reach2;
        /** Kotwice mostu z drabin nad ta szczelina (na trasie, poza wykopem). */
        public final float bridgeAx, bridgeAz, bridgeBx, bridgeBz;

        Crevasse(float cx, float cz, float ax, float az, float halfW, float halfL, float depth,
                 float bridgeAx, float bridgeAz, float bridgeBx, float bridgeBz) {
            this.bridgeAx = bridgeAx;
            this.bridgeAz = bridgeAz;
            this.bridgeBx = bridgeBx;
            this.bridgeBz = bridgeBz;
            this.cx = cx;
            this.cz = cz;
            this.ax = ax;
            this.az = az;
            this.lx = -az;
            this.lz = ax;
            this.halfW = halfW;
            this.halfL = halfL;
            this.depth = depth;
            float r = halfL + 2f;
            this.reach2 = r * r;
        }
    }

    /** Element obozowiska: dom, namiot, namiot mesy, czorten. */
    public static final class Structure {
        public static final int HOUSE = 0, TENT = 1, MESS = 2, CHORTEN = 3, ITEM = 4;
        public final int type;
        public final float x, z, rot, size, radius;
        public final int variant, seed;

        Structure(int type, float x, float z, float rot, float size, float radius, int variant, int seed) {
            this.type = type;
            this.x = x;
            this.z = z;
            this.rot = rot;
            this.size = size;
            this.radius = radius;
            this.variant = variant;
            this.seed = seed;
        }
    }

    // ------------------------------------------------------------ dane geograficzne (przyblizone)

    private static final double LAT0 = 27.6869, LON0 = 86.7314;       // Lukla = poczatek ukladu wspolrzednych

    private static float[] toWorld(double lat, double lon) {
        double x = (lon - LON0) * Math.cos(Math.toRadians(LAT0)) * 111320.0 / HSCALE;
        double z = -(lat - LAT0) * 110574.0 / HSCALE;                // polnoc = -Z
        return new float[]{(float) x, (float) z};
    }

    /** Odwrotnosc toWorld: {szerokosc, dlugosc geograficzna} dla punktu swiata. */
    public static double[] toLatLon(float x, float z) {
        double lon = LON0 + x * HSCALE / (Math.cos(Math.toRadians(LAT0)) * 111320.0);
        double lat = LAT0 - z * HSCALE / 110574.0;
        return new double[]{lat, lon};
    }

    private static Waypoint wp(String key, double lat, double lon, float alt, Kind k, Zone zn, float pr, float rc, float rb) {
        return new Waypoint(key, lat, lon, alt, k, zn, pr, rc, rb);
    }

    private static Waypoint[] makeWaypoints() {
        return new Waypoint[]{
            wp("lukla",      27.6869, 86.7314, 2860f, Kind.VILLAGE, Zone.TREK,    9f, 15f, 55f),
            wp("phakding",   27.7400, 86.7130, 2610f, Kind.VILLAGE, Zone.TREK,    8f, 14f, 55f),
            wp("namche",     27.8069, 86.7140, 3440f, Kind.VILLAGE, Zone.TREK,   11f, 17f, 60f),
            wp("tengboche",  27.8361, 86.7640, 3867f, Kind.VILLAGE, Zone.TREK,    8f, 14f, 55f),
            wp("dingboche",  27.8923, 86.8310, 4410f, Kind.VILLAGE, Zone.TREK,    8f, 14f, 55f),
            wp("lobuche",    27.9500, 86.8100, 4910f, Kind.VILLAGE, Zone.GLACIER, 7f, 13f, 50f),
            wp("gorakshep",  27.9805, 86.8283, 5164f, Kind.VILLAGE, Zone.GLACIER, 7f, 13f, 50f),
            wp("ebc",        28.0026, 86.8528, 5364f, Kind.CAMP,    Zone.GLACIER, 13f, 20f, 55f),
            wp("icefall1",   27.9985, 86.8590, 5486f, Kind.TRAIL,   Zone.ICEFALL, 0f,  7f, 40f),
            wp("icefall2",   27.9930, 86.8670, 5780f, Kind.TRAIL,   Zone.ICEFALL, 0f,  7f, 40f),
            wp("camp1",      27.9890, 86.8745, 6065f, Kind.CAMP,    Zone.ICEFALL, 8f, 14f, 45f),
            wp("cwm1",       27.9880, 86.8820, 6200f, Kind.TRAIL,   Zone.CWM,     0f, 14f, 65f),
            wp("cwm2",       27.9870, 86.8900, 6300f, Kind.TRAIL,   Zone.CWM,     0f, 14f, 65f),
            wp("camp2",      27.9860, 86.8985, 6400f, Kind.CAMP,    Zone.CWM,    10f, 17f, 65f),
            wp("face1",      27.9852, 86.9065, 6700f, Kind.TRAIL,   Zone.FACE,    0f,  6f, 32f),
            wp("face2",      27.9840, 86.9105, 6930f, Kind.TRAIL,   Zone.FACE,    0f,  6f, 32f),
            wp("camp3",      27.9830, 86.9140, 7162f, Kind.CAMP,    Zone.FACE,    4.5f, 9f, 32f),
        };
    }

    private static final Peak[] PEAKS = {
        new Peak("everest",   27.9881, 86.9250, 8849f, 235f),
        new Peak("lhotse",    27.9617, 86.9334, 8516f, 175f),
        new Peak("nuptse",    27.9644, 86.8975, 7861f, 150f),
        new Peak("changtse",  28.0150, 86.9200, 7543f, 120f),
        new Peak("pumori",    28.0147, 86.8274, 7161f, 110f),
        new Peak("lingtren",  28.0069, 86.8139, 6749f,  70f),
        new Peak("khumbutse", 28.0100, 86.8664, 6665f,  80f),
        new Peak("amadablam", 27.8617, 86.8611, 6812f,  85f),
        new Peak("thamserku", 27.7933, 86.7983, 6608f,  85f),
        new Peak("kangtega",  27.7992, 86.8294, 6782f,  85f),
        new Peak("taboche",   27.8820, 86.7620, 6495f,  75f),
        new Peak("cholatse",  27.9150, 86.7770, 6440f,  75f),
        new Peak("kongde",    27.7500, 86.6667, 6187f, 100f),
        new Peak("imjatse",   27.9233, 86.9333, 6189f,  65f),
    };

    private static final float[] ZONE_ICE = {0f, 0.12f, 1f, 0.30f, 0f};

    // ------------------------------------------------------------ stan

    private final long seed;
    private final Waypoint[] wps;
    private int n;                                   // liczba probek trasy
    private float[] sx, sz, sa, src, srb, sice, sarc;
    private byte[] sz_zone;
    private final List<Crevasse> crevasses = new ArrayList<>();
    private final List<Structure> structures = new ArrayList<>();
    private final Map<Long, List<Structure>> structureIndex = new HashMap<>();
    private float routeLength;

    // siatka przyspieszajaca zapytania o najblizszy odcinek trasy
    private static final float GRID = 40f;
    private final Map<Long, int[]> grid = new HashMap<>();

    // wygladzona "podloga" terenu (srednia wysokosci trasy z waga odleglosci) + rastrowa odleglosc od trasy
    private static final float FLOOR_CELL = 24f;
    private float fMinX, fMinZ, fMaxX, fMaxZ;
    private int fW, fH;
    private float[] floor, fdist;

    private final ThreadLocal<float[]> tl = ThreadLocal.withInitial(() -> new float[8]);

    public EverestRegion(long seed) {
        this.seed = seed;
        this.wps = makeWaypoints();
        for (Waypoint w : wps) {
            float[] p = toWorld(w.lat, w.lon);
            w.x = p[0];
            w.z = p[1];
            w.y = (w.altM - WorldGenerator.ALT_BASE) / WorldGenerator.ALT_SCALE;
        }
        buildRoute();
        buildGrid();
        buildFloor();
        buildCrevasses();
        buildStructures();
    }

    // ------------------------------------------------------------ API: punkty

    public Waypoint[] waypoints() { return wps; }

    public Waypoint waypoint(String key) {
        for (Waypoint w : wps) if (w.key.equals(key)) return w;
        return null;
    }

    public static Peak[] peaks() { return PEAKS; }

    public List<Crevasse> crevasses() { return crevasses; }

    public float routeLength() { return routeLength; }

    /** Punkt startowy gry: plaskowyz w Lukli. */
    public float[] start() {
        Waypoint l = wps[0];
        return new float[]{l.x, l.z};
    }

    /** Kierunek (stopnie, konwencja kamery: atan2(dx, -dz)) od startu wzdluz trasy ku Phakding. */
    public float startYaw() {
        float tx = wps[1].x, tz = wps[1].z;
        for (int i = 0; i < n; i++) {
            if (sarc[i] > 90f) { tx = sx[i]; tz = sz[i]; break; }
        }
        return (float) Math.toDegrees(Math.atan2(tx - wps[0].x, -(tz - wps[0].z)));
    }

    /** Czy punkt jest w obozie lub wiosce (strefa schronienia: uzupelnianie zapasow, brak lawin). */
    public boolean sheltered(float x, float z) {
        return shelterOf(x, z) != null;
    }

    /** Wioska/oboz, w ktorego strefie schronienia lezy punkt, albo null. */
    public Waypoint shelterOf(float x, float z) {
        for (Waypoint w : wps) {
            if (w.kind == Kind.TRAIL) continue;
            float dx = x - w.x, dz = z - w.z, r = w.platformR + 3f;
            if (dx * dx + dz * dz < r * r) return w;
        }
        return null;
    }

    /** Klucz miejsca (wioska/oboz/odcinek) dla punktu albo null, gdy daleko od trasy. */
    public String placeAt(float x, float z) {
        Waypoint s = shelterOf(x, z);
        if (s != null) return s.key;
        float[] q = query(x, z);
        if (q[0] > 14f) return null;
        switch ((int) q[7]) {
            case 2: return "icefall";
            case 3: return "cwm";
            case 4: return "face";
            default: return null;
        }
    }

    // ------------------------------------------------------------ budowa trasy

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    private void buildRoute() {
        Random rnd = new Random(seed * 0x9E3779B97F4A7C15L + 0x51ED);
        int segs = wps.length - 1;
        float[] len = new float[segs], slope = new float[segs];
        for (int i = 0; i < segs; i++) {
            len[i] = (float) Math.hypot(wps[i + 1].x - wps[i].x, wps[i + 1].z - wps[i].z);
            slope[i] = (wps[i + 1].y - wps[i].y) / len[i];
        }
        float[] tan = new float[wps.length];
        for (int i = 0; i < wps.length; i++) {
            if (wps[i].platformR > 0f || i == 0 || i == wps.length - 1) { tan[i] = 0f; continue; }
            float a = slope[i - 1], b = slope[i];
            if (a * b <= 0f) tan[i] = 0f;
            else {
                float hm = 2f * a * b / (a + b);
                float cap = 3f * Math.min(Math.abs(a), Math.abs(b));
                tan[i] = Math.signum(hm) * Math.min(Math.abs(hm), cap);
            }
        }

        List<float[]> pts = new ArrayList<>();   // x, z, A, rc, rb, zoneOrd
        for (int i = 0; i < segs; i++) {
            Waypoint a = wps[i], b = wps[i + 1];
            float dx = b.x - a.x, dz = b.z - a.z, L = len[i];
            float nx = -dz / L, nz = dx / L;
            boolean trek = a.zone == Zone.TREK && b.zone == Zone.TREK;
            float amp = trek ? Math.min(0.16f * L, 12f) : Math.min(0.035f * L, 2.5f);
            float ph = rnd.nextFloat() * 6.2832f;
            int k = 1 + rnd.nextInt(2);
            float sgn = rnd.nextBoolean() ? 1f : -1f;
            float fa = Math.min(0.4f, a.platformR / L), fb = Math.min(0.4f, b.platformR / L);
            float lc = Math.max(1e-3f, L * (1f - fa - fb));
            Zone zone = a.zone.ordinal() >= b.zone.ordinal() ? a.zone : b.zone;
            int steps = Math.max(2, (int) Math.ceil(L / 5f));
            for (int j = (i == 0 ? 0 : 1); j <= steps; j++) {
                float u = j / (float) steps;
                float off = amp * sgn * (float) Math.sin(Math.PI * u) * (float) Math.sin(2 * Math.PI * k * u + ph);
                float x = a.x + dx * u + nx * off, z = a.z + dz * u + nz * off;
                float up = Math.max(0f, Math.min(1f, (u - fa) / Math.max(1e-4f, 1f - fa - fb)));
                float h00 = 2 * up * up * up - 3 * up * up + 1, h10 = up * up * up - 2 * up * up + up;
                float h01 = -2 * up * up * up + 3 * up * up, h11 = up * up * up - up * up;
                float A = h00 * a.y + h10 * tan[i] * lc + h01 * b.y + h11 * tan[i + 1] * lc;
                if (u <= fa) A = a.y;
                if (u >= 1f - fb) A = b.y;
                pts.add(new float[]{x, z, A, a.rc + (b.rc - a.rc) * u, a.rb + (b.rb - a.rb) * u, zone.ordinal()});
            }
        }
        n = pts.size();
        sx = new float[n]; sz = new float[n]; sa = new float[n]; src = new float[n]; srb = new float[n];
        sice = new float[n]; sarc = new float[n]; sz_zone = new byte[n];
        float arc = 0f;
        for (int i = 0; i < n; i++) {
            float[] p = pts.get(i);
            sx[i] = p[0]; sz[i] = p[1]; sa[i] = p[2]; src[i] = p[3]; srb[i] = p[4];
            sz_zone[i] = (byte) p[5];
            if (i > 0) arc += (float) Math.hypot(sx[i] - sx[i - 1], sz[i] - sz[i - 1]);
            sarc[i] = arc;
        }
        routeLength = arc;
        for (int i = 0; i < n; i++) {            // sila lodu wygladzona wzdluz trasy (brak skokow na granicach odcinkow)
            float sum = 0f;
            int cnt = 0;
            for (int d = -5; d <= 5; d++) {
                int k = i + d;
                if (k < 0 || k >= n) continue;
                sum += ZONE_ICE[sz_zone[k]];
                cnt++;
            }
            sice[i] = sum / cnt;
        }
    }

    private void buildGrid() {
        Map<Long, List<Integer>> tmp = new HashMap<>();
        for (int i = 0; i < n - 1; i++) {
            float pad = Math.max(srb[i], srb[i + 1]) * 1.3f + 6f;   // zasieg lodu strefy to 1.25 * rb
            int x0 = (int) Math.floor((Math.min(sx[i], sx[i + 1]) - pad) / GRID), x1 = (int) Math.floor((Math.max(sx[i], sx[i + 1]) + pad) / GRID);
            int z0 = (int) Math.floor((Math.min(sz[i], sz[i + 1]) - pad) / GRID), z1 = (int) Math.floor((Math.max(sz[i], sz[i + 1]) + pad) / GRID);
            for (int gx = x0; gx <= x1; gx++)
                for (int gz = z0; gz <= z1; gz++)
                    tmp.computeIfAbsent(key(gx, gz), k -> new ArrayList<>()).add(i);
        }
        for (Map.Entry<Long, List<Integer>> e : tmp.entrySet()) {
            int[] a = new int[e.getValue().size()];
            for (int i = 0; i < a.length; i++) a[i] = e.getValue().get(i);
            grid.put(e.getKey(), a);
        }
    }

    private static long key(int a, int b) {
        return ((long) a << 32) ^ (b & 0xffffffffL);
    }

    private void buildFloor() {
        float minX = Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            minX = Math.min(minX, sx[i]); maxX = Math.max(maxX, sx[i]);
            minZ = Math.min(minZ, sz[i]); maxZ = Math.max(maxZ, sz[i]);
        }
        fMinX = minX - 300f;
        fMinZ = minZ - 300f;
        fW = (int) Math.ceil((maxX + 300f - fMinX) / FLOOR_CELL) + 1;
        fH = (int) Math.ceil((maxZ + 300f - fMinZ) / FLOOR_CELL) + 1;
        fMaxX = fMinX + (fW - 1) * FLOOR_CELL;
        fMaxZ = fMinZ + (fH - 1) * FLOOR_CELL;
        floor = new float[fW * fH];
        fdist = new float[fW * fH];
        final float sigma2 = 110f * 110f;
        for (int j = 0; j < fH; j++) {
            for (int i = 0; i < fW; i++) {
                float x = fMinX + i * FLOOR_CELL, z = fMinZ + j * FLOOR_CELL;
                float dmin = Float.MAX_VALUE;
                for (int k = 0; k < n; k += 2) {
                    float dx = x - sx[k], dz = z - sz[k];
                    dmin = Math.min(dmin, dx * dx + dz * dz);
                }
                fdist[j * fW + i] = (float) Math.sqrt(dmin);
                // dalej od trasy usredniamy po coraz szerszym fragmencie (brak ostrych granic miedzy najblizszymi odcinkami)
                final float s2 = sigma2 + 0.45f * dmin;
                double sw = 0, sv = 0;
                for (int k = 0; k < n; k += 2) {
                    float dx = x - sx[k], dz = z - sz[k];
                    double w = Math.exp(-(dx * dx + dz * dz - dmin) / s2);
                    sw += w;
                    sv += w * sa[k];
                }
                floor[j * fW + i] = (float) (sv / sw);
            }
        }
    }

    /** Wygladzona wysokosc "podlogi" regionu (jednostki) - baza, na ktorej stoja gory. */
    public float floorAt(float x, float z) {
        return gridAt(floor, x, z);
    }

    /**
     * Gladka odleglosc od trasy (przyblizona, rastrowa) - takze daleko od niej, gdzie {@link #query} nie szuka.
     * Uzywana do zboczy dolin i do przejscia w gory "dzikie" poza regionem.
     */
    public float farDistance(float x, float z) {
        float dx = Math.max(0f, Math.max(fMinX - x, x - fMaxX)), dz = Math.max(0f, Math.max(fMinZ - z, z - fMaxZ));
        return Math.max(0f, gridAt(fdist, x, z)) + (float) Math.sqrt(dx * dx + dz * dz);
    }

    private float gridAt(float[] g, float x, float z) {
        float fx = (x - fMinX) / FLOOR_CELL, fz = (z - fMinZ) / FLOOR_CELL;
        fx = Math.max(1f, Math.min(fW - 2.001f, fx));
        fz = Math.max(1f, Math.min(fH - 2.001f, fz));
        int i = (int) fx, j = (int) fz;
        float u = fx - i, v = fz - j;
        int r0 = (j - 1) * fW + i, r1 = j * fW + i, r2 = (j + 1) * fW + i, r3 = (j + 2) * fW + i;
        return cubic(cubic(g[r0 - 1], g[r0], g[r0 + 1], g[r0 + 2], u), cubic(g[r1 - 1], g[r1], g[r1 + 1], g[r1 + 2], u),
                     cubic(g[r2 - 1], g[r2], g[r2 + 1], g[r2 + 2], u), cubic(g[r3 - 1], g[r3], g[r3 + 1], g[r3 + 2], u), v);
    }

    private static float cubic(float p0, float p1, float p2, float p3, float t) {     // Catmull-Rom: ciagla pochodna
        return p1 + 0.5f * t * (p2 - p0 + t * (2f * p0 - 5f * p1 + 4f * p2 - p3 + t * (3f * (p1 - p2) + p3 - p0)));
    }

    // ------------------------------------------------------------ zapytanie o trase

    /**
     * Najblizszy punkt trasy. Wynik (tablica wielokrotnego uzytku, wlasna dla watku):
     * [0] odleglosc, [1] docelowa wysokosc trasy (jednostki), [2] promien rdzenia rc, [3] promien mieszania rb,
     * [4] sila lodu strefy 0..1, [5] maska platformy obozu 0..1, [6] dlugosc luku trasy, [7] rodzaj strefy.
     */
    public float[] query(float x, float z) {
        float[] out = tl.get();
        int[] cand = grid.get(key((int) Math.floor(x / GRID), (int) Math.floor(z / GRID)));
        float best = Float.MAX_VALUE;
        int bi = -1;
        float bt = 0f;
        if (cand != null) {
            for (int idx : cand) {
                float ax = sx[idx], az = sz[idx], bx = sx[idx + 1] - ax, bz = sz[idx + 1] - az;
                float l2 = bx * bx + bz * bz;
                float t = l2 < 1e-6f ? 0f : ((x - ax) * bx + (z - az) * bz) / l2;
                t = Math.max(0f, Math.min(1f, t));
                float px = ax + bx * t - x, pz = az + bz * t - z;
                float d2 = px * px + pz * pz;
                if (d2 < best) { best = d2; bi = idx; bt = t; }
            }
        }
        float mask = 0f;
        for (Waypoint w : wps) {
            if (w.platformR <= 0f) continue;
            float dx = x - w.x, dz = z - w.z;
            float r = w.platformR + 5f;
            if (dx * dx + dz * dz > r * r) continue;
            float dd = (float) Math.sqrt(dx * dx + dz * dz);
            mask = Math.max(mask, 1f - smooth(w.platformR, w.platformR + 5f, dd));
        }
        out[5] = mask;
        if (bi < 0) {
            out[0] = 1e6f; out[1] = 0f; out[2] = 0f; out[3] = 1f; out[4] = 0f; out[6] = 0f; out[7] = 0f;
            return out;
        }
        int j = bi + 1;
        out[0] = (float) Math.sqrt(best);
        out[1] = sa[bi] + (sa[j] - sa[bi]) * bt;
        out[2] = src[bi] + (src[j] - src[bi]) * bt;
        out[3] = srb[bi] + (srb[j] - srb[bi]) * bt;
        out[4] = sice[bi] + (sice[j] - sice[bi]) * bt;
        out[6] = sarc[bi] + (sarc[j] - sarc[bi]) * bt;
        out[7] = bt < 0.5f ? sz_zone[bi] : sz_zone[j];
        return out;
    }

    /** Odleglosc od osi trasy (duza, gdy trasa jest daleko). */
    public float routeDistance(float x, float z) {
        return query(x, z)[0];
    }

    public int sampleCount() { return n; }
    public float sampleX(int i) { return sx[i]; }
    public float sampleZ(int i) { return sz[i]; }
    public float sampleY(int i) { return sa[i]; }
    public float sampleArc(int i) { return sarc[i]; }
    public int sampleZone(int i) { return sz_zone[i]; }

    // ------------------------------------------------------------ szczeliny z mostami

    private void buildCrevasses() {
        Random rnd = new Random(seed * 0xD1B54A32D192ED03L + 0x77);
        List<Integer> ice = new ArrayList<>(), cwm = new ArrayList<>();
        for (int i = 2; i < n - 2; i++) {
            if (nearPlatform(sx[i], sz[i], 15f) || nearWaypoint(sx[i], sz[i], 14f)) continue;
            if (sz_zone[i] == Zone.ICEFALL.ordinal()) ice.add(i);
            else if (sz_zone[i] == Zone.CWM.ordinal()) cwm.add(i);
        }
        pickCrevasses(ice, 7 + rnd.nextInt(3), rnd);
        pickCrevasses(cwm, 2 + rnd.nextInt(2), rnd);
    }

    private boolean nearWaypoint(float x, float z, float r) {
        for (Waypoint w : wps) {
            float dx = x - w.x, dz = z - w.z;
            if (dx * dx + dz * dz < r * r) return true;
        }
        return false;
    }

    private boolean nearPlatform(float x, float z, float margin) {
        for (Waypoint w : wps) {
            if (w.kind == Kind.TRAIL) continue;
            float dx = x - w.x, dz = z - w.z, r = w.platformR + margin;
            if (dx * dx + dz * dz < r * r) return true;
        }
        return false;
    }

    private void pickCrevasses(List<Integer> cand, int count, Random rnd) {
        if (cand.size() < count * 3) count = Math.max(0, cand.size() / 3);
        float lastArc = -1000f;
        for (int c = 0; c < count; c++) {
            int lo = (int) ((long) cand.size() * c / count), hi = (int) ((long) cand.size() * (c + 1) / count) - 1;
            for (int attempt = 0; attempt < 60; attempt++) {
                int idx = cand.get(Math.min(cand.size() - 1, lo + (hi > lo ? rnd.nextInt(hi - lo + 1) : 0)));
                if (sarc[idx] - lastArc < 20f) continue;
                float halfW = 1.5f + rnd.nextFloat() * 0.5f;
                float reach = halfW + 3.4f;                             // kotwice mostu poza wykopem (z zapasem na siatke 2 j.)
                float[] pa = pointAtArc(sarc[idx] - reach), pb = pointAtArc(sarc[idx] + reach);
                float dx = pb[0] - pa[0], dz = pb[1] - pa[1];
                float l = (float) Math.hypot(dx, dz);
                if (l < 1e-4f) continue;
                float ux = dx / l, uz = dz / l;
                // most biegnie po cieciwie trasy, wiec trasa na tym odcinku musi byc prawie prosta (pomost ma 1.5 j. szerokosci)
                boolean straight = true;
                for (float t = -reach; t <= reach && straight; t += 1f) {
                    float[] p = pointAtArc(sarc[idx] + t);
                    float lat = Math.abs((p[0] - pa[0]) * -uz + (p[1] - pa[1]) * ux);
                    straight = lat < 0.5f;
                }
                if (!straight) continue;
                lastArc = sarc[idx];
                crevasses.add(new Crevasse((pa[0] + pb[0]) * 0.5f, (pa[1] + pb[1]) * 0.5f, ux, uz, halfW,
                        17f + rnd.nextFloat() * 5f, 7f + rnd.nextFloat() * 3f, pa[0], pa[1], pb[0], pb[1]));
                break;
            }
        }
    }

    /** Punkt trasy w danej odleglosci wzdluz luku (interpolacja liniowa miedzy probkami). */
    private float[] pointAtArc(float s) {
        s = Math.max(0f, Math.min(routeLength, s));
        int lo = 0, hi = n - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (sarc[mid] <= s) lo = mid; else hi = mid;
        }
        float span = Math.max(1e-4f, sarc[hi] - sarc[lo]);
        float t = (s - sarc[lo]) / span;
        return new float[]{sx[lo] + (sx[hi] - sx[lo]) * t, sz[lo] + (sz[hi] - sz[lo]) * t};
    }

    /** Czy punkt lezy blisko ktorejs ze szczelin trasy (tam most jest juz zaplanowany). */
    public boolean nearCrevasse(float x, float z, float r) {
        for (int i = 0; i < crevasses.size(); i++) {
            Crevasse c = crevasses.get(i);
            float dx = x - c.cx, dz = z - c.cz, rr = r + c.halfL;
            if (dx * dx + dz * dz < rr * rr) return true;
        }
        return false;
    }

    /** Glebokosc wykopu szczelin w punkcie (0, gdy poza szczelinami). */
    public float crevasseCarve(float x, float z) {
        float carve = 0f;
        for (int i = 0; i < crevasses.size(); i++) {
            Crevasse c = crevasses.get(i);
            float dx = x - c.cx, dz = z - c.cz;
            if (dx * dx + dz * dz > c.reach2) continue;
            float across = Math.abs(dx * c.ax + dz * c.az), along = Math.abs(dx * c.lx + dz * c.lz);
            float prof = (1f - smooth(c.halfW * 0.45f, c.halfW, across)) * (1f - smooth(c.halfL - 6f, c.halfL, along));
            carve = Math.max(carve, c.depth * prof);
        }
        return carve;
    }

    // ------------------------------------------------------------ obozowiska i wioski

    private void buildStructures() {
        Random rnd = new Random(seed * 0xA24BAED4963EE407L + 0x1234);
        for (Waypoint w : wps) {
            if (w.kind == Kind.TRAIL) continue;
            int houses = 0, tents = 0;
            boolean mess = false;
            switch (w.key) {
                case "lukla": houses = 9 + rnd.nextInt(4); break;
                case "namche": houses = 13 + rnd.nextInt(5); break;
                case "ebc": tents = 34 + rnd.nextInt(10); mess = true; break;
                case "camp1": tents = 12 + rnd.nextInt(5); break;
                case "camp2": tents = 14 + rnd.nextInt(6); mess = true; break;
                case "camp3": tents = 4 + rnd.nextInt(3); break;
                default: houses = 5 + rnd.nextInt(4);
            }
            float spread = w.platformR - 1.5f;
            List<Structure> placed = new ArrayList<>();
            if (mess) tryPlace(placed, rnd, w, Structure.MESS, 4.0f, 4.0f, spread, 2.8f);
            for (int i = 0; i < houses; i++) tryPlace(placed, rnd, w, Structure.HOUSE, 2.4f, 2.6f + rnd.nextFloat() * 1.0f, spread, 2.8f);
            for (int i = 0; i < tents; i++) tryPlace(placed, rnd, w, Structure.TENT, 1.5f, 1.0f + rnd.nextFloat() * 0.35f, spread, 2.8f);
            if (w.kind == Kind.VILLAGE) tryPlace(placed, rnd, w, Structure.CHORTEN, 0.9f, 1f, spread, 2.8f);
            for (Structure s : placed) {
                structures.add(s);
                int cx = Math.floorDiv((int) Math.floor(s.x), Chunk.SIZE), cz = Math.floorDiv((int) Math.floor(s.z), Chunk.SIZE);
                structureIndex.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(s);
            }
        }
    }

    private void tryPlace(List<Structure> placed, Random rnd, Waypoint w, int type, float radius, float size, float spread, float laneClear) {
        for (int attempt = 0; attempt < 40; attempt++) {
            float ang = rnd.nextFloat() * 6.2832f, rr = spread * (float) Math.sqrt(rnd.nextFloat());
            float x = w.x + (float) Math.cos(ang) * rr, z = w.z + (float) Math.sin(ang) * rr;
            // szeroki pas wolny wzdluz trasy: gracz (promien 0.45) zmiesci sie nawet przy zbaczaniu o ~2.3 j.
            if (query(x, z)[0] < laneClear + radius * 0.8f) continue;
            boolean ok = true;
            for (Structure o : placed) {
                float dx = x - o.x, dz = z - o.z, rs = o.radius + radius + 0.6f;
                if (dx * dx + dz * dz < rs * rs) { ok = false; break; }
            }
            if (!ok) continue;
            placed.add(new Structure(type, x, z, rnd.nextFloat() * 6.2832f, size, radius, rnd.nextInt(6), rnd.nextInt()));
            return;
        }
    }

    public List<Structure> structuresIn(int chunkX, int chunkZ) {
        List<Structure> l = structureIndex.get(key(chunkX, chunkZ));
        return l == null ? java.util.Collections.<Structure>emptyList() : l;
    }

    public List<Structure> allStructures() { return structures; }

    /** Czy okrag (x, z, r) zahacza o namiot/dom/czorten (kolizja gracza). */
    public boolean hitsStructure(float x, float z, float r) {
        int cx = Math.floorDiv((int) Math.floor(x), Chunk.SIZE), cz = Math.floorDiv((int) Math.floor(z), Chunk.SIZE);
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                List<Structure> l = structureIndex.get(key(cx + i, cz + j));
                if (l == null) continue;
                for (int k = 0; k < l.size(); k++) {
                    Structure s = l.get(k);
                    float dx = x - s.x, dz = z - s.z, rs = s.radius * 0.8f + r;
                    if (dx * dx + dz * dz < rs * rs) return true;
                }
            }
        }
        return false;
    }

    /** Pozycja szczytu Everestu (dla kamery tla menu). */
    public float[] summit() {
        return new float[]{PEAKS[0].x, PEAKS[0].z};
    }
}
