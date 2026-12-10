package game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Rekwizyty wysokogorskie (0.2.1): mosty z drabin nad szczelinami, chorągiewki modlitewne
 * przy szczytach i liny stale na stromych zboczach.
 *
 * Wszystko jest deterministyczne (ziarno + komorka {@link #CELL} jednostek) i liczone leniwie,
 * raz na komorke - tak samo jak teren, wiec nie trzeba nic zapisywac w save'ie.
 * Geometria rekwizytow jest budowana w {@link PropMesh}, a ruch na wietrze liczy vertex shader.
 */
public final class Props {

    /** Bok komorki generowania (wielokrotnosc rozmiaru chunka = 16). */
    public static final int CELL = 96;

    public static final float DECK_HALF_WIDTH = 0.75f;
    public static final float DECK_THICKNESS = 0.03f;

    // ------------------------------------------------------------ typy danych

    /** Most z drabin: dwie szyny + szczeble, lekko wiszacy (sag). Punkty A i B leza na gruncie. */
    public static final class Bridge {
        public final float ax, ay, az, bx, by, bz;
        public final float length, dirX, dirZ, sag;
        public final int seed;

        Bridge(float ax, float ay, float az, float bx, float by, float bz, int seed) {
            this.ax = ax; this.ay = ay; this.az = az;
            this.bx = bx; this.by = by; this.bz = bz;
            float dx = bx - ax, dz = bz - az;
            this.length = (float) Math.sqrt(dx * dx + dz * dz);
            this.dirX = dx / length;
            this.dirZ = dz / length;
            this.sag = Math.max(0.35f, Math.min(1.5f, length * 0.045f));
            this.seed = seed;
        }

        /** Wysokosc linii szyn w punkcie t (0..1 wzdluz mostu). */
        public float deckY(float t) {
            return ay + (by - ay) * t - sag * 4f * t * (1f - t);
        }

        public float t(float x, float z) {
            return ((x - ax) * dirX + (z - az) * dirZ) / length;
        }

        /** Wysokosc, na ktorej staje gracz, albo NaN gdy (x, z) nie lezy na pomoscie. */
        public float deckAt(float x, float z) {
            float t = t(x, z);
            if (t < 0f || t > 1f) return Float.NaN;
            float lat = -(x - ax) * dirZ + (z - az) * dirX;
            if (Math.abs(lat) > DECK_HALF_WIDTH) return Float.NaN;
            return deckY(t) + DECK_THICKNESS;
        }

        public float midX() { return (ax + bx) * 0.5f; }
        public float midZ() { return (az + bz) * 0.5f; }
    }

    /** Szczyt z kopcem, masztem, choragiewka i sznurami modlitewnych flag. */
    public static final class Summit {
        public final float x, y, z;
        public final int seed;

        Summit(float x, float y, float z, int seed) {
            this.x = x; this.y = y; this.z = z; this.seed = seed;
        }
    }

    /** Lina stala: kolejne kotwice (paliki) na stoku, od dolu ku gorze. */
    public static final class FixedRope {
        public final float[] x, y, z;
        public final int seed;

        public FixedRope(float[] x, float[] y, float[] z, int seed) {
            this.x = x; this.y = y; this.z = z; this.seed = seed;
        }

        public int anchors() { return x.length; }
    }

    private static final class Cell {
        final List<Bridge> bridges = new ArrayList<>();
        final List<Summit> summits = new ArrayList<>();
        final List<FixedRope> ropes = new ArrayList<>();
    }

    // ------------------------------------------------------------ stan

    private final WorldGenerator gen;
    private final Map<Long, Cell> cells = new HashMap<>();
    private final List<FixedRope> dynamicRopes = new ArrayList<>();     // liny postawione przez gracza (0.3.1)

    public Props(WorldGenerator gen) {
        this.gen = gen;
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    private Cell cell(int cx, int cz) {
        long k = key(cx, cz);
        Cell c = cells.get(k);
        if (c == null) {
            c = new Cell();
            findBridges(cx, cz, c);
            findRouteBridges(cx, cz, c);
            findSummit(cx, cz, c);
            findRopes(cx, cz, c);
            cells.put(k, c);
        }
        return c;
    }

    private float rnd(int cx, int cz, int salt) {
        return (gen.hash(cx, cz, 700 + salt) >>> 8) / (float) (1 << 24);
    }

    // ------------------------------------------------------------ zapytania

    public List<Bridge> bridgesInCell(int cx, int cz) { return cell(cx, cz).bridges; }
    public List<Summit> summitsInCell(int cx, int cz) { return cell(cx, cz).summits; }
    public List<FixedRope> ropesInCell(int cx, int cz) { return cell(cx, cz).ropes; }

    /** Liny gracza (0.3.1): zwykle kilka sztuk, wiec chunki przegladaja cala liste. */
    public List<FixedRope> dynamicRopes() { return dynamicRopes; }
    public void addDynamicRope(FixedRope r) { dynamicRopes.add(r); }
    public void removeDynamicRope(FixedRope r) { dynamicRopes.remove(r); }

    /** Komorka rekwizytow, do ktorej nalezy chunk (chunk 16 dzieli CELL = 96, wiec zawsze jedna). */
    public static int cellOfChunk(int chunkCoord) {
        return Math.floorDiv(chunkCoord * Chunk.SIZE, CELL);
    }

    /**
     * Wysokosc mostu pod (x, z), jesli gracz stoi na nim lub nad nim (fromY), a pomost jest
     * wyzej niz teren. Zwraca NaN, gdy most nie ma znaczenia (brak mostu, jestesmy pod nim itd.).
     */
    public float deckAt(float x, float z, float fromY, float terrainY) {
        int cx = Math.floorDiv((int) Math.floor(x), CELL);
        int cz = Math.floorDiv((int) Math.floor(z), CELL);
        float best = Float.NaN;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                List<Bridge> list = cell(cx + dx, cz + dz).bridges;
                for (int i = 0; i < list.size(); i++) {
                    float d = list.get(i).deckAt(x, z);
                    if (Float.isNaN(d)) continue;
                    if (d <= terrainY) continue;          // pomost schowany w terenie
                    if (fromY < d - 0.7f) continue;       // jestesmy pod pomostem (w szczelinie)
                    if (Float.isNaN(best) || d > best) best = d;
                }
            }
        }
        return best;
    }

    /** Czy punkt (x, z) lezy w zasiegu reki od liny stalej (asekuracja: chwyt i punkt podparcia). */
    public boolean ropeSupportAt(float x, float z) {
        for (int k = 0; k < dynamicRopes.size(); k++) {
            FixedRope r = dynamicRopes.get(k);
            for (int i = 0; i + 1 < r.anchors(); i++) {
                if (distToSegment(x, z, r.x[i], r.z[i], r.x[i + 1], r.z[i + 1]) < 1.3f) return true;
            }
        }
        int cx = Math.floorDiv((int) Math.floor(x), CELL);
        int cz = Math.floorDiv((int) Math.floor(z), CELL);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                List<FixedRope> list = cell(cx + dx, cz + dz).ropes;
                for (int k = 0; k < list.size(); k++) {
                    FixedRope r = list.get(k);
                    for (int i = 0; i + 1 < r.anchors(); i++) {
                        if (distToSegment(x, z, r.x[i], r.z[i], r.x[i + 1], r.z[i + 1]) < 1.3f) return true;
                    }
                }
            }
        }
        return false;
    }

    private static float distToSegment(float px, float pz, float ax, float az, float bx, float bz) {
        float dx = bx - ax, dz = bz - az;
        float l2 = dx * dx + dz * dz;
        float t = l2 < 1e-6f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * dx + (pz - az) * dz) / l2));
        float qx = ax + dx * t - px, qz = az + dz * t - pz;
        return (float) Math.sqrt(qx * qx + qz * qz);
    }

    // ------------------------------------------------------------ mosty

    private static final int BRIDGE_SAMPLES = 42;

    private void findBridges(int cx, int cz, Cell cell) {
        float[] hs = new float[BRIDGE_SAMPLES + 1];
        for (int k = 0; k < 56 && cell.bridges.size() < 3; k++) {
            float px = (cx + rnd(cx, cz, 100 + k)) * CELL;
            float pz = (cz + rnd(cx, cz, 200 + k)) * CELL;
            // glownie lodospady (szczeliny); co 8 proba bierze dowolne rozpadlisko
            boolean any = (k % 8) == 7;
            if (!any && gen.icefallPlanar(px, pz) < 0.08f) continue;

            float h0 = gen.heightAt(px, pz);
            if (h0 < 45f || h0 > 240f) continue;
            float ang = rnd(cx, cz, 300 + k) * 6.2831853f;
            float dx = (float) Math.cos(ang), dz = (float) Math.sin(ang);

            for (int s = 0; s <= BRIDGE_SAMPLES; s++) hs[s] = gen.heightAt(px + dx * s, pz + dz * s);

            Bridge b = scanForGap(hs, px, pz, dx, dz, gen.hash(cx, cz, 900 + k));
            if (b == null) continue;
            // srodek mostu w tej komorce (wlasciciel chunka) i z dala od poprzednich
            int mcx = Math.floorDiv((int) Math.floor(b.midX()), CELL);
            int mcz = Math.floorDiv((int) Math.floor(b.midZ()), CELL);
            if (mcx != cx || mcz != cz) continue;
            boolean near = false;
            for (Bridge o : cell.bridges) {
                float ox = o.midX() - b.midX(), oz = o.midZ() - b.midZ();
                if (ox * ox + oz * oz < 24f * 24f) { near = true; break; }
            }
            if (!near && !gen.region().nearCrevasse(b.midX(), b.midZ(), 6f)) cell.bridges.add(b);
        }
    }

    /**
     * Mosty na trasie Everestu: kazda szczelina, ktora przecina sciezke (EverestRegion), ma most z drabin
     * o kotwicach lezacych na trasie - dzieki temu trasa jest zawsze przejezdna, niezaleznie od ziarna.
     */
    private void findRouteBridges(int cx, int cz, Cell cell) {
        for (EverestRegion.Crevasse c : gen.region().crevasses()) {
            if (Math.floorDiv((int) Math.floor(c.cx), CELL) != cx || Math.floorDiv((int) Math.floor(c.cz), CELL) != cz) continue;
            cell.bridges.add(new Bridge(c.bridgeAx, gen.groundHeight(c.bridgeAx, c.bridgeAz), c.bridgeAz,
                    c.bridgeBx, gen.groundHeight(c.bridgeBx, c.bridgeBz), c.bridgeBz,
                    gen.hash((int) c.cx, (int) c.cz, 950)));
        }
    }

    /** Szuka na linii probek rozpadliny: gwaltowny spadek, potem powrot na podobny poziom. */
    private Bridge scanForGap(float[] hs, float px, float pz, float dx, float dz, int seed) {
        int n = hs.length - 1;
        for (int a = 0; a < n - 7; a++) {
            if (!(hs[a + 1] < hs[a] - 1.4f && hs[a + 3] < hs[a] - 3.0f)) continue;
            int b = -1;
            for (int i = a + 4; i <= Math.min(n, a + 30); i++) {
                if (hs[i] >= hs[a] - 1.6f) { b = i; break; }
            }
            if (b < 0 || b - a < 5) continue;
            if (Math.abs(hs[b] - hs[a]) > 3.0f) continue;
            float minH = Float.MAX_VALUE;
            for (int i = a; i <= b; i++) minH = Math.min(minH, hs[i]);
            if (minH > Math.min(hs[a], hs[b]) - 4f) continue;

            // kotwice 1 jednostke przed krawedziami, na solidnym gruncie
            float ax = px + dx * (a - 1f), az = pz + dz * (a - 1f);
            float bx = px + dx * (b + 1f), bz = pz + dz * (b + 1f);
            float ay = gen.groundHeight(ax, az), by = gen.groundHeight(bx, bz);
            if (Math.abs(ay - by) > 3.5f) continue;
            Bridge bridge = new Bridge(ax, ay, az, bx, by, bz, seed);

            // pomost nie moze przecinac wystajacych seraków
            boolean clear = true;
            for (int i = 2; i < (int) bridge.length - 1; i++) {
                float t = i / bridge.length;
                float ground = gen.heightAt(ax + dx * i, az + dz * i);
                if (ground > bridge.deckY(t) - 0.12f) { clear = false; break; }
            }
            if (clear) return bridge;
        }
        return null;
    }

    // ------------------------------------------------------------ szczyty

    private void findSummit(int cx, int cz, Cell cell) {
        // siatka wysokosci co 8 jednostek z zakladka 1 pola na kazdej krawedzi, potem szukamy
        // lokalnych maksimow (wyzszych od wszystkich 8 sasiadow) - to prawdziwe wierzcholki
        final int n = CELL / 8 + 2;
        float x0 = cx * CELL - 8f, z0 = cz * CELL - 8f;
        float[][] h = new float[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++)
                h[i][j] = gen.heightAt(x0 + i * 8f, z0 + j * 8f);

        float bestH = 95f, bx = 0f, bz = 0f;
        boolean found = false;
        for (int i = 2; i < n - 2; i++) {
            for (int j = 2; j < n - 2; j++) {
                float v = h[i][j];
                if (v <= bestH) continue;
                boolean top = true;
                for (int di = -1; di <= 1 && top; di++)
                    for (int dj = -1; dj <= 1; dj++)
                        if ((di != 0 || dj != 0) && h[i + di][j + dj] >= v) { top = false; break; }
                if (top) { bestH = v; bx = x0 + i * 8f; bz = z0 + j * 8f; found = true; }
            }
        }
        if (!found) return;
        // doprecyzuj szczyt (siatka 2 jednostki)
        float rx = bx, rz = bz;
        for (int i = -4; i <= 4; i++) {
            for (int j = -4; j <= 4; j++) {
                float v = gen.heightAt(rx + i * 2f, rz + j * 2f);
                if (v > bestH) { bestH = v; bx = rx + i * 2f; bz = rz + j * 2f; }
            }
        }
        if (gen.icefallAt(bx, bz, bestH) > 0.2f) return;
        float cx0 = cx * CELL, cz0 = cz * CELL;
        if (bx < cx0 + 11f || bx > cx0 + CELL - 11f || bz < cz0 + 11f || bz > cz0 + CELL - 11f) return;
        cell.summits.add(new Summit(bx, gen.groundHeight(bx, bz), bz, gen.hash(cx, cz, 950)));
    }

    // ------------------------------------------------------------ liny stale

    private void findRopes(int cx, int cz, Cell cell) {
        float[] g = new float[2];
        for (int k = 0; k < 16 && cell.ropes.size() < 2; k++) {
            float px = (cx + 0.1f + 0.8f * rnd(cx, cz, 400 + k)) * CELL;
            float pz = (cz + 0.1f + 0.8f * rnd(cx, cz, 500 + k)) * CELL;
            float h = gen.heightAt(px, pz);
            if (h < 40f || h > 215f) continue;
            if (gen.icefallAt(px, pz, h) > 0.15f) continue;      // liny nie biegna po szczelinach
            if (!gradient(px, pz, g)) continue;
            float sl = (float) Math.hypot(g[0], g[1]);
            if (sl < 0.6f || sl > 2.2f) continue;

            List<float[]> pts = new ArrayList<>();
            pts.add(new float[]{px, pz});
            float x = px, z = pz;
            float dirX = g[0] / sl, dirZ = g[1] / sl;
            for (int i = 0; i < 14; i++) {
                if (!gradient(x, z, g)) break;
                float s = (float) Math.hypot(g[0], g[1]);
                if (s < 0.45f || s > 2.8f) break;
                dirX = dirX * 0.4f + (g[0] / s) * 0.6f;
                dirZ = dirZ * 0.4f + (g[1] / s) * 0.6f;
                float dl = (float) Math.hypot(dirX, dirZ);
                dirX /= dl; dirZ /= dl;
                x += dirX * 3.2f;
                z += dirZ * 3.2f;
                pts.add(new float[]{x, z});
            }
            if (pts.size() < 6) continue;
            // cala trasa w tej samej komorce (liny nie wchodza w sasiadow)
            float[] ax = new float[pts.size()], ay = new float[pts.size()], az = new float[pts.size()];
            boolean inside = true;
            for (int i = 0; i < pts.size(); i++) {
                ax[i] = pts.get(i)[0];
                az[i] = pts.get(i)[1];
                ay[i] = gen.groundHeight(ax[i], az[i]);
                if (Math.floorDiv((int) Math.floor(ax[i]), CELL) != cx || Math.floorDiv((int) Math.floor(az[i]), CELL) != cz) inside = false;
            }
            if (!inside) continue;
            cell.ropes.add(new FixedRope(ax, ay, az, gen.hash(cx, cz, 970 + k)));
        }
    }

    /** Gradient wysokosci (dh/dx, dh/dz); false, gdy teren plaski. */
    private boolean gradient(float x, float z, float[] out) {
        out[0] = (gen.heightAt(x + 1.5f, z) - gen.heightAt(x - 1.5f, z)) / 3f;
        out[1] = (gen.heightAt(x, z + 1.5f) - gen.heightAt(x, z - 1.5f)) / 3f;
        return Math.hypot(out[0], out[1]) > 1e-4;
    }
}
