import game.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

public class RegionTest {
    static int fails = 0;
    static void check(boolean ok, String msg) { System.out.println((ok ? "  OK   " : "  FAIL ") + msg); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        long[] seeds = {1L, 8848L, -777L, 123456789L};
        // 1. wysokosci waypointow
        for (long seed : seeds) {
            World w = new World(seed);
            WorldGenerator g = w.getGenerator();
            double worst = 0, worstT = 0; String wn = "";
            for (EverestRegion.Waypoint p : g.region().waypoints()) {
                float alt = WorldGenerator.altitudeMeters(g.groundHeight(p.x, p.z));
                double err = Math.abs(alt - p.altM);
                if (p.kind == EverestRegion.Kind.TRAIL) worstT = Math.max(worstT, err);
                else if (err > worst) { worst = err; wn = p.key; }
            }
            check(worst < 1.0, "seed " + seed + ": miejscowosci i obozy: max blad wysokosci " + String.format("%.2f", worst) + " m (" + wn + ")");
            check(worstT < 8.0, "seed " + seed + ": punkty posrednie trasy (lodospad/Cwm/Face): max blad " + String.format("%.2f", worstT) + " m");
        }
        // 2. determinizm
        for (long seed : new long[]{42L, -5L}) {
            WorldGenerator g1 = new WorldGenerator(seed), g2 = new WorldGenerator(seed);
            Random r = new Random(1);
            boolean same = true;
            for (int i = 0; i < 5000 && same; i++) {
                float x = r.nextFloat() * 1400 - 200, z = -r.nextFloat() * 2300 + 100;
                same = g1.heightAt(x, z) == g2.heightAt(x, z);
            }
            check(same, "seed " + seed + ": wysokosci identyczne (5000 punktow)");
            World w1 = new World(seed), w2 = new World(seed);
            boolean meshSame = true; int chunks = 0;
            int[][] cs = {{0,0},{3,-10},{40,-60},{60,-110},{48,-125},{58,-128}};
            for (int[] c : cs) {
                Chunk c1 = new Chunk(c[0], c[1]), c2 = new Chunk(c[0], c[1]);
                MeshBuilder m1 = c1.buildMesh(w1), m2 = c2.buildMesh(w2);
                chunks++;
                if (m1.size() != m2.size() || !Arrays.equals(Arrays.copyOf(m1.data(), m1.size()), Arrays.copyOf(m2.data(), m2.size()))) meshSame = false;
            }
            check(meshSame, "seed " + seed + ": siatki chunkow identyczne (" + chunks + " chunkow: teren, drzewa, skaly, obozy, mosty)");
            check(g1.region().crevasses().size() == g2.region().crevasses().size() && g1.region().allStructures().size() == g2.region().allStructures().size(),
                  "seed " + seed + ": identyczne szczeliny i obozowiska");
        }
        // 3. rozne ziarna -> rozne warianty
        {
            WorldGenerator g1 = new WorldGenerator(1), g2 = new WorldGenerator(2);
            Random r = new Random(5); int diff = 0, n = 4000; double sum = 0;
            for (int i = 0; i < n; i++) {
                float x = r.nextFloat() * 1400 - 200, z = -r.nextFloat() * 2300 + 100;
                float d = Math.abs(g1.heightAt(x, z) - g2.heightAt(x, z));
                if (d > 1f) diff++;
                sum += d;
            }
            check(diff > n * 0.5, "ziarna 1 vs 2: " + (100 * diff / n) + "% punktow roznych o >1 jednostke (srednia roznica " + String.format("%.1f", sum / n) + ")");
            check(g1.region().crevasses().size() > 0 && !crevEq(g1, g2), "rozne polozenia szczelin");
            check(g1.region().allStructures().size() > 30 && !structEq(g1, g2), "rozne obozowiska (" + g1.region().allStructures().size() + " vs " + g2.region().allStructures().size() + " elementow)");
        }
        // 4. staly uklad: pozycje waypointow nie zaleza od ziarna, Everest 8849
        {
            WorldGenerator g1 = new WorldGenerator(3), g2 = new WorldGenerator(99);
            boolean same = true;
            for (int i = 0; i < g1.region().waypoints().length; i++) {
                EverestRegion.Waypoint p = g1.region().waypoints()[i], q = g2.region().waypoints()[i];
                same &= p.x == q.x && p.z == q.z && p.altM == q.altM;
            }
            check(same, "polozenie i wysokosci waypointow niezalezne od ziarna");
            float[] sm = EverestRegion.peaks()[0] == null ? null : new float[]{EverestRegion.peaks()[0].x, EverestRegion.peaks()[0].z};
            for (long s : new long[]{3L, 99L, 7L}) {
                WorldGenerator g = new WorldGenerator(s);
                float best = -1e9f; float bx = 0, bz = 0;
                for (float x = sm[0] - 8; x <= sm[0] + 8; x += 1f) for (float z = sm[1] - 8; z <= sm[1] + 8; z += 1f) { float h = g.heightAt(x, z); if (h > best) { best = h; bx = x; bz = z; } }
                float alt = WorldGenerator.altitudeMeters(best);
                check(Math.abs(alt - 8849) < 60, "seed " + s + ": szczyt Everestu " + Math.round(alt) + " m");
            }
        }
        // 5. przejezdnosc trasy
        for (long seed : seeds) {
            World w = new World(seed);
            WorldGenerator g = w.getGenerator();
            EverestRegion rg = g.region();
            double maxSlopeWalk = 0, maxSlopeFace = 0, maxStep = 0; int blocked = 0, holes = 0; int samples = 0; float[] n = new float[3];
            float px = 0, pz = 0, py = 0, pty = 0; boolean pInCrev = false; boolean first = true;
            for (int i = 0; i < rg.sampleCount() - 1; i++) {
                float x0 = rg.sampleX(i), z0 = rg.sampleZ(i), x1 = rg.sampleX(i + 1), z1 = rg.sampleZ(i + 1);
                float L = (float) Math.hypot(x1 - x0, z1 - z0);
                for (float t = 0; t < L; t += 0.5f) {
                    float x = x0 + (x1 - x0) * t / L, z = z0 + (z1 - z0) * t / L;
                    float y = w.groundHeight(x, z, 1e4f);        // z mostami z drabin
                    float ty = g.groundHeight(x, z);              // sam teren
                    boolean inCrev = rg.crevasseCarve(x, z) > 0.01f || rg.nearCrevasse(x, z, -10f);
                    samples++;
                    if (!first) {
                        double step = Math.abs(y - py);
                        double dd = Math.hypot(x - px, z - pz); double slope = dd < 0.2 ? 0 : Math.abs(ty - pty) / dd;
                        if (!inCrev && !pInCrev) { if (rg.sampleZone(i) == EverestRegion.Zone.FACE.ordinal()) maxSlopeFace = Math.max(maxSlopeFace, slope); else maxSlopeWalk = Math.max(maxSlopeWalk, slope); }
                        maxStep = Math.max(maxStep, step);
                        if (step > 1.0) holes++;
                    }
                    if (w.hitsTree(x, z, 0.45f)) blocked++;
                    px = x; pz = z; py = y; pty = ty; pInCrev = inCrev; first = false;
                }
            }
            check(blocked == 0, "seed " + seed + ": trasa wolna od przeszkod (drzewa, skaly, namioty): " + blocked + " kolizji na " + samples + " probek");
            check(holes == 0, "seed " + seed + ": brak skokow wysokosci >1.0 j. wzdluz trasy (max krok " + String.format("%.2f", maxStep) + ")");
            check(maxSlopeWalk < 0.95, "seed " + seed + ": max nachylenie trasy (marsz) tan=" + String.format("%.2f", maxSlopeWalk) + " < 0.95");
            check(maxSlopeFace < 1.6, "seed " + seed + ": max nachylenie Lhotse Face tan=" + String.format("%.2f", maxSlopeFace) + " (wspinaczka < 1.6)");
            // szczeliny z mostami
            int noBridge = 0;
            for (EverestRegion.Crevasse c : rg.crevasses()) {
                boolean has = false;
                for (Props.Bridge b : w.getProps().bridgesInCell(Math.floorDiv((int) Math.floor(c.cx), Props.CELL), Math.floorDiv((int) Math.floor(c.cz), Props.CELL))) {
                    float dx = b.midX() - c.cx, dz = b.midZ() - c.cz;
                    if (dx * dx + dz * dz < 1f) has = true;
                }
                if (!has) noBridge++;
            }
            check(noBridge == 0, "seed " + seed + ": " + rg.crevasses().size() + " szczelin na trasie, wszystkie z mostem");
        }
        System.out.println(fails == 0 ? "WSZYSTKIE TESTY OK" : ("BLEDY: " + fails));
        if (fails != 0) System.exit(1);
        // mapa
        dumpMap(8848L, "/home/claude/map_8848.png");
        dumpMap(1L, "/home/claude/map_1.png");
    }

    static boolean crevEq(WorldGenerator a, WorldGenerator b) {
        List<EverestRegion.Crevasse> x = a.region().crevasses(), y = b.region().crevasses();
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) if (x.get(i).cx != y.get(i).cx || x.get(i).cz != y.get(i).cz) return false;
        return true;
    }
    static boolean structEq(WorldGenerator a, WorldGenerator b) {
        List<EverestRegion.Structure> x = a.region().allStructures(), y = b.region().allStructures();
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) if (x.get(i).x != y.get(i).x) return false;
        return true;
    }

    static void dumpMap(long seed, String file) throws Exception {
        WorldGenerator g = new WorldGenerator(seed);
        int W = 1300, H = 1500; float step = 2f; float x0 = -150, z0 = -2000;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        float[][] h = new float[W + 1][H + 1];
        long t0 = System.nanoTime();
        for (int i = 0; i <= W; i++) for (int j = 0; j <= H; j++) h[i][j] = g.heightAt(x0 + i * step, z0 + j * step);
        System.out.println("heightAt: " + (System.nanoTime() - t0) / 1e6 / ((W + 1.0) * (H + 1)) * 1e3 + " us/probka");
        for (int i = 0; i < W; i++) for (int j = 0; j < H; j++) {
            float hh = h[i][j];
            float shade = 0.65f + (h[i][j] - h[i + 1][j + 1]) * 0.09f; shade = Math.max(0.3f, Math.min(1.3f, shade));
            float alt = WorldGenerator.altitudeMeters(hh);
            float r, gg, b;
            if (hh < 76) { r = 0.45f; gg = 0.50f; b = 0.30f; if (hh > 20) { r = 0.52f; gg = 0.47f; b = 0.38f; } }
            else { r = 0.88f; gg = 0.92f; b = 0.98f; }
            if (g.icefallAt(x0 + i * step, z0 + j * step, hh) > 0.25f) { r = 0.55f; gg = 0.80f; b = 0.98f; }
            r *= shade; gg *= shade; b *= shade;
            img.setRGB(i, j, (Math.min(255, (int) (r * 255)) << 16) | (Math.min(255, (int) (gg * 255)) << 8) | Math.min(255, (int) (b * 255)));
        }
        EverestRegion rg = g.region();
        for (int i = 0; i < rg.sampleCount(); i++) { int px = (int) ((rg.sampleX(i) - x0) / step), pz = (int) ((rg.sampleZ(i) - z0) / step); if (px >= 0 && px < W && pz >= 0 && pz < H) img.setRGB(px, pz, 0xFF2020); }
        for (EverestRegion.Waypoint p : rg.waypoints()) { int px = (int) ((p.x - x0) / step), pz = (int) ((p.z - z0) / step); for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) if (px + dx >= 0 && px + dx < W && pz + dz >= 0 && pz + dz < H) img.setRGB(px + dx, pz + dz, 0xFFFF00); }
        for (EverestRegion.Crevasse c : rg.crevasses()) { int px = (int) ((c.cx - x0) / step), pz = (int) ((c.cz - z0) / step); if (px >= 0 && px < W && pz >= 0 && pz < H) img.setRGB(px, pz, 0x000000); }
        ImageIO.write(img, "png", new File(file));
    }
}
