package game;

import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.util.Random;

import static org.lwjgl.opengl.GL33.*;

/**
 * Czastki 3D w swiecie gry (0.2.1) - zastepuja plaskie platki rysowane na ekranie:
 *  - padajacy snieg (platki spadaja, znosi je wiatr, w silnym wietrze zamieniaja sie w smugi),
 *  - wiejacy wiatr (smugi powietrza, widoczne od ok. 8 m/s),
 *  - wiatr sniezny (snieg unoszony tuz nad gruntem, "spindrift"),
 *  - czastki lawin (kleby pylu sniezno-lodowego i odlamki lodu) - dostarcza AvalancheSystem.
 *
 * Symulacja jest na CPU w pudle wokol kamery (zawijanie torusowe, bez "wyskakiwania" czastek).
 * Kolizje z terenem korzystaja z buforowanej siatki wysokosci (bez pytania generatora co klatke).
 * Rysowanie: punkty (GL_POINTS z rozmiarem w shaderze) i linie (smugi), bez zapisu do depth.
 */
public class ParticleSystem {

    private static final int SNOW_MAX = 3600;
    private static final int DRIFT_MAX = 2400;
    private static final int STREAK_MAX = 360;
    private static final int BURST_MAX = 3600;

    private static final float R = 36f;                  // polowa boku pudla (poziomo)
    private static final float Y_BELOW = 12f, Y_ABOVE = 24f;
    private static final int FLOATS = 8;                 // pos3 rgba4 size1

    // siatka wysokosci wokol kamery
    private static final int GRID = 45;                  // pol; krok = WorldGenerator.CELL
    private final float[] gridH = new float[GRID * GRID];
    private int gridX0, gridZ0;
    private boolean gridValid;
    private World gridWorld;

    private final Random rng = new Random(11);
    private boolean seeded;
    private float time;

    // padajacy snieg
    private final float[] sx = new float[SNOW_MAX], sy = new float[SNOW_MAX], sz = new float[SNOW_MAX];
    private final float[] svx = new float[SNOW_MAX], svy = new float[SNOW_MAX], svz = new float[SNOW_MAX];
    private final float[] sFall = new float[SNOW_MAX], sPh = new float[SNOW_MAX], sSize = new float[SNOW_MAX];
    // snieg unoszony przy gruncie
    private final float[] dx = new float[DRIFT_MAX], dz = new float[DRIFT_MAX], dOff = new float[DRIFT_MAX];
    private final float[] dSpd = new float[DRIFT_MAX], dSize = new float[DRIFT_MAX];
    // smugi wiatru
    private final float[] wx = new float[STREAK_MAX], wy = new float[STREAK_MAX], wz = new float[STREAK_MAX];
    private final float[] wSpd = new float[STREAK_MAX];
    // czastki lawin / rozbryzgow
    private final float[] bx = new float[BURST_MAX], by = new float[BURST_MAX], bz = new float[BURST_MAX];
    private final float[] bvx = new float[BURST_MAX], bvy = new float[BURST_MAX], bvz = new float[BURST_MAX];
    private final float[] bAge = new float[BURST_MAX], bLife = new float[BURST_MAX], bSize = new float[BURST_MAX];
    private final float[] bR = new float[BURST_MAX], bG = new float[BURST_MAX], bB = new float[BURST_MAX], bA = new float[BURST_MAX];
    private final boolean[] bChunk = new boolean[BURST_MAX];
    private int burstCursor;
    private int chunkCount;

    private int nSnow, nDrift, nStreak;
    private float density = 1f;     // mnoznik liczby czastek z opcji jakosci (0..1.5)
    private float windMs, windK, windX, windZ;
    private float camX, camY, camZ;

    // GL
    private Shader shader;
    private int pointVao, pointVbo, lineVao, lineVbo;
    private final float[] pointData = new float[(SNOW_MAX + DRIFT_MAX + BURST_MAX) * FLOATS];
    private final float[] lineData = new float[(SNOW_MAX + STREAK_MAX) * 2 * FLOATS];
    private int pointCount, lineVerts;
    private FloatBuffer upload;

    // ============================================================ GL

    public void init() {
        shader = new Shader("/shaders/particle.vert", "/shaders/particle.frag");
        upload = BufferUtils.createFloatBuffer(pointData.length);
        int[] vao = new int[2], vbo = new int[2];
        for (int i = 0; i < 2; i++) {
            vao[i] = glGenVertexArrays();
            vbo[i] = glGenBuffers();
            glBindVertexArray(vao[i]);
            glBindBuffer(GL_ARRAY_BUFFER, vbo[i]);
            int stride = FLOATS * Float.BYTES;
            glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(1, 4, GL_FLOAT, false, stride, 3L * Float.BYTES);
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(2, 1, GL_FLOAT, false, stride, 7L * Float.BYTES);
            glEnableVertexAttribArray(2);
        }
        glBindVertexArray(0);
        pointVao = vao[0]; pointVbo = vbo[0];
        lineVao = vao[1]; lineVbo = vbo[1];
    }

    public void dispose() {
        if (shader != null) shader.dispose();
        glDeleteBuffers(pointVbo);
        glDeleteBuffers(lineVbo);
        glDeleteVertexArrays(pointVao);
        glDeleteVertexArrays(lineVao);
    }

    /** Rysuje czastki po terenie (w FBO sceny). viewportH = wysokosc framebuffera w pikselach. */
    public void render(Camera cam, Atmosphere atm, float fogEnd, int viewportH) {
        if (pointCount == 0 && lineVerts == 0) return;
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        glDisable(GL_CULL_FACE);
        glEnable(GL_PROGRAM_POINT_SIZE);

        shader.bind();
        shader.setMatrix4f("uProjection", cam.getProjection());
        shader.setMatrix4f("uView", cam.getView());
        shader.setFloat("uProjScale", viewportH * cam.getProjection().m11() * 0.5f);
        shader.setVec3("uFogColor", atm.fog[0], atm.fog[1], atm.fog[2]);
        shader.setFloat("uFogStart", fogEnd * 0.3f);
        shader.setFloat("uFogEnd", fogEnd);

        if (pointCount > 0) {
            shader.setFloat("uSoft", 1f);
            uploadAndBind(pointVao, pointVbo, pointData, pointCount * FLOATS);
            glDrawArrays(GL_POINTS, 0, pointCount);
        }
        if (lineVerts > 0) {
            shader.setFloat("uSoft", 0f);
            uploadAndBind(lineVao, lineVbo, lineData, lineVerts * FLOATS);
            glDrawArrays(GL_LINES, 0, lineVerts);
        }
        glBindVertexArray(0);

        glDisable(GL_PROGRAM_POINT_SIZE);
        glEnable(GL_CULL_FACE);
        glDepthMask(true);
        glDisable(GL_BLEND);
    }

    private void uploadAndBind(int vao, int vbo, float[] data, int floats) {
        upload.clear();
        upload.put(data, 0, floats).flip();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, upload, GL_STREAM_DRAW);
    }

    // ============================================================ symulacja

    /** Gestosc czastek z opcji (0 = wylaczone, 1 = standard, do 1.5). */
    public void setDensity(float d) { density = Math.max(0f, Math.min(1.5f, d)); }

    public float getDensity() { return density; }

    public void reset() {
        seeded = false;
        gridValid = false;
        gridWorld = null;
        for (int i = 0; i < BURST_MAX; i++) bLife[i] = 0f;
        chunkCount = 0;
        pointCount = lineVerts = 0;
    }

    /** Liczba aktywnych czastek (debug). */
    public int activeCount() {
        return nSnow + nDrift + nStreak + liveBursts();
    }

    private int liveBursts() {
        int n = 0;
        for (int i = 0; i < BURST_MAX; i++) if (bLife[i] > 0f) n++;
        return n;
    }

    /** Dodaje czastke lawiny/rozbryzgu. chunk=true: odlamek lodu (grawitacja, odbicia od terenu), false: kleb pylu. */
    public void spawnBurst(float x, float y, float z, float vx, float vy, float vz, float life, float size,
                           float r, float g, float b, float a, boolean chunk) {
        if (chunk && chunkCount > 220) return;
        int i = burstCursor;
        burstCursor = (burstCursor + 1) % BURST_MAX;
        if (bLife[i] > 0f && bChunk[i]) chunkCount--;
        bx[i] = x; by[i] = y; bz[i] = z;
        bvx[i] = vx; bvy[i] = vy; bvz[i] = vz;
        bAge[i] = 0f; bLife[i] = life; bSize[i] = size;
        bR[i] = r; bG[i] = g; bB[i] = b; bA[i] = a;
        bChunk[i] = chunk;
        if (chunk) chunkCount++;
    }

    public void update(float dt, float cx, float cy, float cz, Weather w, World world) {
        time += dt;
        camX = cx; camY = cy; camZ = cz;
        refreshGrid(world, cx, cz);

        windMs = w.getWindSpeedMs();
        windX = w.windToX() * windMs;
        windZ = w.windToZ() * windMs;
        windK = clamp((windMs - 4f) / 18f, 0f, 1f);
        float snowD = clamp(w.getSnow(), 0f, 1f);

        if (!seeded) seed();

        float dk = density / 1.5f;                         // pule sa zwymiarowane na gestosc 1.5
        nSnow = (int) (SNOW_MAX * snowD * dk);
        nDrift = (int) (DRIFT_MAX * (float) Math.pow(windK, 1.5) * (0.4f + 0.6f * snowD) * dk);
        nStreak = (int) (STREAK_MAX * (float) Math.pow(windK, 1.2) * dk);

        updateSnow(dt, snowD);
        updateDrift(dt);
        updateStreaks(dt);
        updateBursts(dt, world);
        buildBuffers(snowD);
    }

    private void seed() {
        for (int i = 0; i < SNOW_MAX; i++) {
            respawnSnow(i, true);
            sFall[i] = 1.1f + 1.5f * rng.nextFloat();
            sPh[i] = rng.nextFloat() * 6.2831853f;
            sSize[i] = 0.045f + 0.05f * rng.nextFloat();
        }
        for (int i = 0; i < DRIFT_MAX; i++) {
            dx[i] = camX + (rng.nextFloat() * 2f - 1f) * R;
            dz[i] = camZ + (rng.nextFloat() * 2f - 1f) * R;
            float u = rng.nextFloat();
            dOff[i] = 0.05f + 1.6f * u * u;              // wiecej tuz przy gruncie
            dSpd[i] = 0.55f + 0.45f * rng.nextFloat();
            dSize[i] = 0.10f + 0.20f * rng.nextFloat();
        }
        for (int i = 0; i < STREAK_MAX; i++) {
            wx[i] = camX + (rng.nextFloat() * 2f - 1f) * R;
            wz[i] = camZ + (rng.nextFloat() * 2f - 1f) * R;
            wy[i] = camY - Y_BELOW + rng.nextFloat() * (Y_BELOW + Y_ABOVE) * 0.8f;
            wSpd[i] = 0.8f + 0.5f * rng.nextFloat();
        }
        seeded = true;
    }

    private void respawnSnow(int i, boolean anywhere) {
        sx[i] = camX + (rng.nextFloat() * 2f - 1f) * R;
        sz[i] = camZ + (rng.nextFloat() * 2f - 1f) * R;
        sy[i] = anywhere ? camY - Y_BELOW + rng.nextFloat() * (Y_BELOW + Y_ABOVE)
                         : camY + Y_ABOVE - rng.nextFloat() * 4f;
    }

    private void updateSnow(float dt, float snowD) {
        for (int i = 0; i < nSnow; i++) {
            float turb = (float) Math.sin(time * 0.9f + sPh[i]) * (0.5f + 0.8f * windK);
            float turb2 = (float) Math.cos(time * 0.7f + sPh[i] * 1.7f) * (0.5f + 0.8f * windK);
            svx[i] = windX * 0.85f + turb;
            svz[i] = windZ * 0.85f + turb2;
            svy[i] = -sFall[i] * (1f + 0.3f * snowD);
            sx[i] += svx[i] * dt;
            sy[i] += svy[i] * dt;
            sz[i] += svz[i] * dt;
            sx[i] = wrap(sx[i], camX, R);
            sz[i] = wrap(sz[i], camZ, R);
            if (sy[i] > camY + Y_ABOVE) sy[i] -= Y_BELOW + Y_ABOVE;
            else if (sy[i] < camY - Y_BELOW) sy[i] += Y_BELOW + Y_ABOVE;
            if (sy[i] < ground(sx[i], sz[i]) + 0.03f) respawnSnow(i, false);
        }
    }

    private void updateDrift(float dt) {
        for (int i = 0; i < nDrift; i++) {
            float sw = (float) Math.sin(time * 1.3f + i * 0.37f) * 0.8f * windK;
            dx[i] += (windX * dSpd[i] + sw) * dt;
            dz[i] += (windZ * dSpd[i] - sw) * dt;
            dx[i] = wrap(dx[i], camX, R);
            dz[i] = wrap(dz[i], camZ, R);
        }
    }

    private void updateStreaks(float dt) {
        for (int i = 0; i < nStreak; i++) {
            float sw = (float) Math.sin(time * 2.1f + i) * 1.5f;
            wx[i] += (windX * wSpd[i] + sw) * dt;
            wz[i] += (windZ * wSpd[i] - sw) * dt;
            wy[i] += (float) Math.sin(time * 1.7f + i * 0.9f) * 0.4f * dt;
            wx[i] = wrap(wx[i], camX, R);
            wz[i] = wrap(wz[i], camZ, R);
            if (wy[i] > camY + Y_ABOVE * 0.8f) wy[i] = camY - Y_BELOW;
            else if (wy[i] < camY - Y_BELOW) wy[i] = camY + Y_ABOVE * 0.8f;
        }
    }

    private void updateBursts(float dt, World world) {
        for (int i = 0; i < BURST_MAX; i++) {
            if (bLife[i] <= 0f) continue;
            bAge[i] += dt;
            if (bAge[i] >= bLife[i]) {
                bLife[i] = 0f;
                if (bChunk[i]) chunkCount--;
                continue;
            }
            if (bChunk[i]) {
                bvy[i] -= 16f * dt;
                bx[i] += bvx[i] * dt; by[i] += bvy[i] * dt; bz[i] += bvz[i] * dt;
                float g = world != null ? world.groundHeight(bx[i], bz[i]) : -1e9f;
                if (by[i] < g + 0.1f) {
                    by[i] = g + 0.1f;
                    if (bvy[i] < 0f) bvy[i] = -bvy[i] * 0.35f;
                    bvx[i] *= 0.92f; bvz[i] *= 0.92f;
                }
            } else {
                float drag = (float) Math.exp(-0.9f * dt);
                bvx[i] *= drag; bvz[i] *= drag;
                bvy[i] += 0.9f * dt;                              // pyl unosi sie
                bvx[i] += windX * 0.1f * dt; bvz[i] += windZ * 0.1f * dt;
                bx[i] += bvx[i] * dt; by[i] += bvy[i] * dt; bz[i] += bvz[i] * dt;
            }
        }
    }

    // ============================================================ bufory do rysowania

    private void buildBuffers(float snowD) {
        pointCount = 0;
        lineVerts = 0;
        float[] cols = {0.97f, 0.98f, 1.0f};
        boolean streaky = windK > 0.35f;

        for (int i = 0; i < nSnow; i++) {
            if (streaky) {
                float k = 0.045f;
                addLine(sx[i], sy[i], sz[i], sx[i] - svx[i] * k, sy[i] - svy[i] * k, sz[i] - svz[i] * k, 0.97f, 0.98f, 1f, 0.55f);
            } else {
                addPoint(sx[i], sy[i], sz[i], 0.97f, 0.98f, 1f, 0.85f, sSize[i]);
            }
        }
        float driftA = 0.28f + 0.2f * snowD;
        for (int i = 0; i < nDrift; i++) {
            float g = ground(dx[i], dz[i]);
            if (g < -1e8f) continue;
            addPoint(dx[i], g + dOff[i], dz[i], cols[0], cols[1], cols[2], driftA, dSize[i] * (1f + 0.6f * windK));
        }
        for (int i = 0; i < nStreak; i++) {
            if (wy[i] < ground(wx[i], wz[i]) + 0.2f) continue;
            float vx = windX * wSpd[i], vz = windZ * wSpd[i];
            addLine(wx[i], wy[i], wz[i], wx[i] - vx * 0.07f, wy[i], wz[i] - vz * 0.07f, 1f, 1f, 1f, 0.22f * windK + 0.08f);
        }
        for (int i = 0; i < BURST_MAX; i++) {
            if (bLife[i] <= 0f) continue;
            float t = bAge[i] / bLife[i];
            if (bChunk[i]) {
                addPoint(bx[i], by[i], bz[i], bR[i], bG[i], bB[i], bA[i] * (1f - t * t), bSize[i]);
            } else {
                float fadeIn = Math.min(1f, bAge[i] * 4f);
                float size = bSize[i] * (1f + 1.2f * t);
                addPoint(bx[i], by[i], bz[i], bR[i], bG[i], bB[i], bA[i] * fadeIn * (1f - t), size);
            }
        }
    }

    private void addPoint(float x, float y, float z, float r, float g, float b, float a, float size) {
        int o = pointCount * FLOATS;
        if (o + FLOATS > pointData.length) return;
        pointData[o] = x; pointData[o + 1] = y; pointData[o + 2] = z;
        pointData[o + 3] = r; pointData[o + 4] = g; pointData[o + 5] = b; pointData[o + 6] = a;
        pointData[o + 7] = size;
        pointCount++;
    }

    private void addLine(float x0, float y0, float z0, float x1, float y1, float z1, float r, float g, float b, float a) {
        int o = lineVerts * FLOATS;
        if (o + 2 * FLOATS > lineData.length) return;
        for (int k = 0; k < 2; k++) {
            lineData[o + k * FLOATS] = k == 0 ? x0 : x1;
            lineData[o + k * FLOATS + 1] = k == 0 ? y0 : y1;
            lineData[o + k * FLOATS + 2] = k == 0 ? z0 : z1;
            lineData[o + k * FLOATS + 3] = r; lineData[o + k * FLOATS + 4] = g;
            lineData[o + k * FLOATS + 5] = b; lineData[o + k * FLOATS + 6] = a;
            lineData[o + k * FLOATS + 7] = 1f;
        }
        lineVerts += 2;
    }

    // ============================================================ siatka wysokosci

    private void refreshGrid(World world, float cx, float cz) {
        int cgx = (int) Math.floor(cx / WorldGenerator.CELL);
        int cgz = (int) Math.floor(cz / WorldGenerator.CELL);
        if (gridValid && world == gridWorld
                && Math.abs(cgx - (gridX0 + GRID / 2)) < 6 && Math.abs(cgz - (gridZ0 + GRID / 2)) < 6) return;
        gridWorld = world;
        gridX0 = cgx - GRID / 2;
        gridZ0 = cgz - GRID / 2;
        WorldGenerator gen = world.getGenerator();
        for (int i = 0; i < GRID; i++)
            for (int j = 0; j < GRID; j++)
                gridH[i * GRID + j] = gen.vertexHeight(gridX0 + i, gridZ0 + j);
        gridValid = true;
    }

    /** Wysokosc terenu z siatki (dwuliniowo); -1e9 poza siatka. */
    private float ground(float x, float z) {
        float fx = x / WorldGenerator.CELL - gridX0;
        float fz = z / WorldGenerator.CELL - gridZ0;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        if (ix < 0 || iz < 0 || ix >= GRID - 1 || iz >= GRID - 1) return -1e9f;
        float u = fx - ix, v = fz - iz;
        float h00 = gridH[ix * GRID + iz], h10 = gridH[(ix + 1) * GRID + iz];
        float h01 = gridH[ix * GRID + iz + 1], h11 = gridH[(ix + 1) * GRID + iz + 1];
        return (h00 * (1f - u) + h10 * u) * (1f - v) + (h01 * (1f - u) + h11 * u) * v;
    }

    private static float wrap(float p, float c, float r) {
        float rel = p - c;
        if (rel > r) return p - 2f * r;
        if (rel < -r) return p + 2f * r;
        return p;
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
