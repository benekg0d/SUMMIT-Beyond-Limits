package game;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Generowane lawiny sniezne i lodowe (0.2.1).
 *
 * Lawina to "glowa" plynaca po linii najwiekszego spadku terenu: przyspiesza na stromiznach
 * (siły ciezkosci - tarcie), skreca z terenem, rozszerza sie i hamuje na lagodnym stoku.
 * Zrodlo losowane jest powyzej gracza (najczesciej wzdluz stoku nad nim), wiec trasa lawiny
 * realnie zagraza wspinaczowi. Lawina lodowa startuje z lodospadow i niesie odlamki lodu.
 *
 * Wizualnie: kleby pylu + odlamki (ParticleSystem). Zagrozenie: hit() zwraca sile uderzenia.
 * Poprzedza ja ok. 3 s grzmotu (ostrzezenie), wiec da sie uciec w bok.
 */
public class AvalancheSystem {

    private static final float WARN_TIME = 3.2f;
    private static final int TRAIL_MAX = 80;

    private static final class Slide {
        float x, y, z, dirX, dirZ, speed = 3f, width = 5f, maxWidth;
        float age, emitPuff, emitChunk;
        boolean ice, moving = true;
        final float[] tx = new float[TRAIL_MAX], tz = new float[TRAIL_MAX], ty = new float[TRAIL_MAX];
        final float[] tw = new float[TRAIL_MAX], tt = new float[TRAIL_MAX];
        int tn;
        float sinceTrail;
        float srcX, srcZ;
    }

    private final List<Slide> slides = new ArrayList<>();
    private final Random rng;
    private float timer;
    private float sinceStart;
    private int event;                    // 1 = lawina sniezna ruszyla, 2 = lodowa
    private String message;
    private float hitDirX, hitDirZ;

    public AvalancheSystem(long seed) {
        this.rng = new Random(seed * 6151L + 29L);
        this.timer = 110f + rng.nextFloat() * 90f;
    }

    public void reset() {
        slides.clear();
        sinceStart = 0f;
        timer = 110f + rng.nextFloat() * 90f;
        event = 0;
        message = null;
    }

    public int activeCount() { return slides.size(); }

    /** 0 = nic, 1 = ruszyla lawina sniezna, 2 = lodowa (do dzwieku). Odczyt zeruje. */
    public int consumeEvent() { int e = event; event = 0; return e; }

    /** Komunikat dla gracza (albo null). Odczyt zeruje. */
    public String consumeMessage() { String m = message; message = null; return m; }

    /** Debug / HUD: {x, z, y, predkosc, szerokosc} pierwszej lawiny albo null. */
    public float[] debugHead() {
        if (slides.isEmpty()) return null;
        Slide s = slides.get(0);
        return new float[]{s.x, s.z, s.y, s.speed, s.width};
    }

    public float getHitDirX() { return hitDirX; }
    public float getHitDirZ() { return hitDirZ; }

    // ============================================================ aktualizacja

    /**
     * @param allowSpawn czy wolno losowac nowe lawiny (nie w obozie bazowym, nie w menu)
     */
    public void update(float dt, World world, Weather weather, ParticleSystem ps,
                       float px, float py, float pz, boolean allowSpawn) {
        sinceStart += dt;
        if (allowSpawn && sinceStart > 45f) {
            float windK = Math.max(0f, Math.min(1f, (weather.getWindSpeedMs() - 4f) / 18f));
            timer -= dt * (1f + 1.8f * weather.getSnow() + 0.5f * windK);
            if (timer <= 0f) {
                if (!spawn(world, px, py, pz, false)) timer = 15f;           // nie znaleziono stoku - sprobuj wkrotce
                else timer = 120f + rng.nextFloat() * 140f;
            }
        }
        Iterator<Slide> it = slides.iterator();
        while (it.hasNext()) {
            Slide s = it.next();
            step(s, dt, world, ps);
            if (!s.moving && s.age - lastTrailTime(s) > 4f) it.remove();
        }
    }

    private static float lastTrailTime(Slide s) {
        return s.tn > 0 ? s.tt[s.tn - 1] : 0f;
    }

    private void step(Slide s, float dt, World world, ParticleSystem ps) {
        s.age += dt;
        WorldGenerator gen = world.getGenerator();

        if (s.age < WARN_TIME) {                    // grzmot: pekniecie na zrodle, pierwsze obloki
            emit(s, ps, 0.8f * dt * 60f, 0f, gen);
            return;
        }
        if (!s.moving) return;

        float gx = (gen.heightAt(s.x + 1.5f, s.z) - gen.heightAt(s.x - 1.5f, s.z)) / 3f;
        float gz = (gen.heightAt(s.x, s.z + 1.5f) - gen.heightAt(s.x, s.z - 1.5f)) / 3f;
        float slope = (float) Math.hypot(gx, gz);
        if (slope > 0.04f) {
            float k = Math.min(1f, dt * 2.5f);
            s.dirX += (-gx / slope - s.dirX) * k;
            s.dirZ += (-gz / slope - s.dirZ) * k;
            float dl = (float) Math.hypot(s.dirX, s.dirZ);
            s.dirX /= dl; s.dirZ /= dl;
        }
        float inv = (float) (1.0 / Math.sqrt(1.0 + slope * slope));
        float sinT = slope * inv, cosT = inv;
        float mu = s.ice ? 0.16f : 0.24f;
        s.speed += (9.8f * (sinT - mu * cosT) * 1.3f - 0.06f * s.speed) * dt;
        s.speed = Math.max(0f, Math.min(38f, s.speed));

        s.x += s.dirX * s.speed * dt;
        s.z += s.dirZ * s.speed * dt;
        s.y = gen.groundHeight(s.x, s.z);
        s.width = Math.min(s.maxWidth, s.width + dt * 2.5f);

        s.sinceTrail += s.speed * dt;
        if (s.sinceTrail >= 3f || s.tn == 0) {
            s.sinceTrail = 0f;
            if (s.tn == TRAIL_MAX) {                 // przesun okno sladu
                System.arraycopy(s.tx, 1, s.tx, 0, TRAIL_MAX - 1);
                System.arraycopy(s.tz, 1, s.tz, 0, TRAIL_MAX - 1);
                System.arraycopy(s.ty, 1, s.ty, 0, TRAIL_MAX - 1);
                System.arraycopy(s.tw, 1, s.tw, 0, TRAIL_MAX - 1);
                System.arraycopy(s.tt, 1, s.tt, 0, TRAIL_MAX - 1);
                s.tn--;
            }
            s.tx[s.tn] = s.x; s.tz[s.tn] = s.z; s.ty[s.tn] = s.y; s.tw[s.tn] = s.width; s.tt[s.tn] = s.age;
            s.tn++;
        }

        emit(s, ps, s.speed * s.width * 0.35f * dt, s.speed * (s.ice ? 0.8f : 0.3f) * dt, gen);

        if ((s.speed < 2f && s.age > WARN_TIME + 5f) || s.age > 70f) s.moving = false;
    }

    private void emit(Slide s, ParticleSystem ps, float puffs, float chunks, WorldGenerator gen) {
        float sx = -s.dirZ, sz = s.dirX;
        float dens = ps.getDensity();
        s.emitPuff += Math.min(puffs * dens, 6f);
        s.emitChunk += Math.min(chunks * dens, 3f);
        float[] pc = s.ice ? new float[]{0.80f, 0.90f, 1.0f} : new float[]{0.95f, 0.97f, 1.0f};

        while (s.emitPuff >= 1f) {
            s.emitPuff -= 1f;
            float u = rng.nextFloat();
            u *= u;                                              // gestsze przy glowie
            int idx = s.tn - 1 - (int) (u * Math.min(s.tn, 8));
            float bx, bz, by;
            if (s.age < WARN_TIME || idx < 0) { bx = s.x; bz = s.z; by = s.y; }
            else { bx = s.tx[idx]; bz = s.tz[idx]; by = s.ty[idx]; }
            float lat = (rng.nextFloat() - 0.5f) * s.width;
            float fwd = rng.nextFloat() < 0.3f ? 6f + 6f * rng.nextFloat() : 0f;   // oblok przed czolem
            ps.spawnBurst(bx + sx * lat + s.dirX * fwd, by + 0.3f + rng.nextFloat() * 1.5f, bz + sz * lat + s.dirZ * fwd,
                    s.dirX * s.speed * 0.4f + (rng.nextFloat() - 0.5f) * 5f, 1f + 3f * rng.nextFloat(),
                    s.dirZ * s.speed * 0.4f + (rng.nextFloat() - 0.5f) * 5f,
                    2.5f + 2.5f * rng.nextFloat(), 1.6f + 2.0f * rng.nextFloat(),
                    pc[0], pc[1], pc[2], 0.22f + 0.18f * rng.nextFloat(), false);
        }
        while (s.emitChunk >= 1f) {
            s.emitChunk -= 1f;
            float lat = (rng.nextFloat() - 0.5f) * s.width * 0.8f;
            float back = rng.nextFloat() * 8f;
            float cx = s.x - s.dirX * back + sx * lat, cz = s.z - s.dirZ * back + sz * lat;
            float blue = s.ice ? 1f : 0.6f;
            ps.spawnBurst(cx, gen.groundHeight(cx, cz) + 0.4f, cz,
                    s.dirX * s.speed * (0.5f + 0.5f * rng.nextFloat()) + (rng.nextFloat() - 0.5f) * 4f,
                    2f + 5f * rng.nextFloat(),
                    s.dirZ * s.speed * (0.5f + 0.5f * rng.nextFloat()) + (rng.nextFloat() - 0.5f) * 4f,
                    2f + 2f * rng.nextFloat(), 0.2f + 0.25f * rng.nextFloat(),
                    0.60f + 0.2f * blue * rng.nextFloat(), 0.78f + 0.12f * rng.nextFloat(), 0.96f, 0.9f, true);
        }
    }

    // ============================================================ zagrozenie

    /** Sila uderzenia lawiny w gracza 0..1 (kierunek: getHitDirX/Z). */
    public float hit(float px, float py, float pz) {
        float best = 0f;
        for (Slide s : slides) {
            if (s.age < WARN_TIME) continue;
            float speedK = Math.max(0.3f, Math.min(1f, s.speed / 18f));
            // glowa
            best = Math.max(best, contact(s, px, py, pz, s.x, s.y, s.z, s.width, speedK));
            // swiezy fragment sladu (tulow lawiny tuz za glowa)
            for (int i = Math.max(0, s.tn - 10); i < s.tn; i++) {
                if (s.age - s.tt[i] > 3.5f) continue;
                best = Math.max(best, contact(s, px, py, pz, s.tx[i], s.ty[i], s.tz[i], s.tw[i], speedK));
            }
        }
        return best;
    }

    private float contact(Slide s, float px, float py, float pz, float x, float y, float z, float w, float speedK) {
        float half = w * 0.5f + 1.5f;
        float d = (float) Math.hypot(px - x, pz - z);
        if (d >= half || Math.abs(py - y) > 10f) return 0f;
        hitDirX = s.dirX;
        hitDirZ = s.dirZ;
        return (1f - d / half) * speedK;
    }

    /** Sila grzmotu/drzenia 0..1 zaleznie od odleglosci do najblizszej lawiny. */
    public float rumble(float px, float pz) {
        float best = 0f;
        for (Slide s : slides) {
            float d = (float) Math.hypot(px - s.x, pz - s.z);
            float base = s.age < WARN_TIME ? 0.35f : (s.moving ? Math.max(0.3f, Math.min(1f, s.speed / 25f)) : 0f);
            best = Math.max(best, base * Math.max(0f, 1f - d / 170f));
        }
        return best;
    }

    // ============================================================ tworzenie

    /** Wymusza lawine (klawisz F6 - test/debug). */
    public boolean forceSpawn(World world, float px, float py, float pz) {
        return spawn(world, px, py, pz, true);
    }

    private boolean spawn(World world, float px, float py, float pz, boolean force) {
        WorldGenerator gen = world.getGenerator();
        float[] g = new float[2];
        for (int attempt = 0; attempt < 16; attempt++) {
            // start z punktu obok gracza, potem w gore po linii najwiekszego wzniosu
            float x = px + (rng.nextFloat() - 0.5f) * 90f;
            float z = pz + (rng.nextFloat() - 0.5f) * 90f;
            float target = 50f + rng.nextFloat() * 90f, travelled = 0f;
            while (travelled < target) {
                if (!grad(gen, x, z, g)) break;
                float gl = (float) Math.hypot(g[0], g[1]);
                x += g[0] / gl * 4f;
                z += g[1] / gl * 4f;
                travelled += 4f;
            }
            if (grad(gen, x, z, g)) {                  // cofnij z grani w dol, na stok
                float gl = (float) Math.hypot(g[0], g[1]);
                x -= g[0] / gl * 12f;
                z -= g[1] / gl * 12f;
            }
            if (!grad(gen, x, z, g)) continue;
            float slope = (float) Math.hypot(g[0], g[1]);
            float h = gen.groundHeight(x, z);
            float dist = (float) Math.hypot(x - px, z - pz);
            if (slope < 0.7f || slope > 2.6f) continue;
            if (h < py + 12f) continue;
            if (dist < 45f || dist > 230f) continue;

            Slide s = new Slide();
            s.x = x; s.z = z; s.y = h; s.srcX = x; s.srcZ = z;
            s.dirX = -g[0] / slope;
            s.dirZ = -g[1] / slope;
            s.ice = gen.icefallAt(x, z, h) > 0.12f || rng.nextFloat() < 0.2f;
            s.maxWidth = s.ice ? 14f + 8f * rng.nextFloat() : 18f + 10f * rng.nextFloat();
            s.width = 5f;
            slides.add(s);
            event = s.ice ? 2 : 1;
            message = s.ice ? "Grzmot z lodospadu – lawina lodowa! Uciekaj w bok!" : "Grzmot na stokach – lawina! Uciekaj w bok!";
            return true;
        }
        return false;
    }

    private static boolean grad(WorldGenerator gen, float x, float z, float[] out) {
        out[0] = (gen.heightAt(x + 1.5f, z) - gen.heightAt(x - 1.5f, z)) / 3f;
        out[1] = (gen.heightAt(x, z + 1.5f) - gen.heightAt(x, z - 1.5f)) / 3f;
        return Math.hypot(out[0], out[1]) > 0.03;
    }
}
