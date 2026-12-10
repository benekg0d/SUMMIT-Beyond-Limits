package game;

import java.util.Arrays;

/**
 * Buduje siatke low poly: kazdy trojkat ma jeden kolor (plaskie cieniowanie),
 * a oswietlenie liczone jest tu na CPU z normalnej trojkata.
 * Layout wierzcholka (0.2.1): x y z | r g b | waga rodzaj faza parametr | material
 *   - "animacja wiatrowa": waga 0..1 (jak mocno wierzcholek reaguje na wiatr), rodzaj
 *     (ANIM_*), faza i parametr (amplituda / dlugosc) - przesuniecie liczy vertex shader,
 *     dzieki czemu liny, mosty, chorągiewki i drzewa ruszaja sie bez przebudowy siatek.
 *   - material: MAT_* z WorldGenerator (0 = obiekt, 1 = snieg, 2 = lod).
 */
public final class MeshBuilder {

    public static final int FLOATS_PER_VERTEX = 11;

    /** Rodzaje animacji wiatrowej (musza zgadzac sie z block.vert). */
    public static final int ANIM_NONE = 0;
    public static final int ANIM_HANGING_FLAG = 1;   // chorągiewka zwisajaca z liny; waga = odleglosc od liny
    public static final int ANIM_PENNANT = 2;        // choragiew na maszcie, zbudowana wzdluz +X; waga = s (0..1), parametr = dlugosc
    public static final int ANIM_ROPE = 3;           // lina / most; waga = ugiecie (0 na kotwicach)
    public static final int ANIM_TREE = 4;           // drzewo; waga rosnie z wysokoscia

    /** Wylicza wage animacji dla wierzcholka o danym polozeniu. */
    public interface Sway { float weight(float x, float y, float z); }

    /** Kierunek slonca (znormalizowany). */
    private static final float SX = 0.45f, SY = 0.80f, SZ = 0.40f;
    private static final float AMBIENT = 0.48f;

    private float[] data = new float[FLOATS_PER_VERTEX * 3 * 512];
    private int size = 0;

    private int animKind = ANIM_NONE;
    private float animParam, animPhase;
    private Sway sway;
    private float material = WorldGenerator.MAT_NONE;

    /** Kolejne trojkaty dostaja animacje wiatrowa (do clearAnim()). */
    public void anim(int kind, float param, float phase, Sway weight) {
        animKind = kind;
        animParam = param;
        animPhase = phase;
        sway = weight;
    }

    public void clearAnim() {
        animKind = ANIM_NONE;
        sway = null;
    }

    public void material(float m) { material = m; }

    /** Czysci zawartosc bez zwalniania tablicy (siatki przebudowywane co klatke, np. model gracza). */
    public void reset() {
        size = 0;
        clearAnim();
        material = WorldGenerator.MAT_NONE;
    }

    // scratch dla orientedBox - bez alokacji w petli renderowania
    private final float[] obx = new float[8], oby = new float[8], obz = new float[8];
    private static final int[][] OB_FACES = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};

    /**
     * Prostopadloscian o dowolnej orientacji (0.3.3): srodek (cx,cy,cz), trzy wzajemnie prostopadle osie jednostkowe
     * a, b, c i polowy wymiarow wzdluz nich. Nie alokuje pamieci. Oswietlenie z normalnych scian (jak triangle()).
     */
    public void orientedBox(float cx, float cy, float cz,
                            float ax, float ay, float az, float ha,
                            float bx, float by, float bz, float hb,
                            float qx, float qy, float qz, float hc,
                            float r, float g, float b) {
        for (int i = 0; i < 8; i++) {
            float sa = (i & 1) == 0 ? -ha : ha;
            float sb = (i & 2) == 0 ? -hb : hb;
            float sc = (i & 4) == 0 ? -hc : hc;
            obx[i] = cx + ax * sa + bx * sb + qx * sc;
            oby[i] = cy + ay * sa + by * sb + qy * sc;
            obz[i] = cz + az * sa + bz * sb + qz * sc;
        }
        for (int[] q : OB_FACES) {
            triangle(obx[q[0]], oby[q[0]], obz[q[0]], obx[q[1]], oby[q[1]], obz[q[1]], obx[q[2]], oby[q[2]], obz[q[2]], r, g, b, cx, cy, cz);
            triangle(obx[q[0]], oby[q[0]], obz[q[0]], obx[q[2]], oby[q[2]], obz[q[2]], obx[q[3]], oby[q[3]], obz[q[3]], r, g, b, cx, cy, cz);
        }
    }

    public float[] data() { return data; }
    public int size() { return size; }
    public int vertexCount() { return size / FLOATS_PER_VERTEX; }

    private void vertex(float x, float y, float z, float r, float g, float b) {
        if (size + FLOATS_PER_VERTEX > data.length) {
            data = Arrays.copyOf(data, data.length * 2);
        }
        float w = 0f;
        if (animKind != ANIM_NONE && sway != null) {
            w = Math.max(0f, Math.min(1f, sway.weight(x, y, z)));
        }
        data[size++] = x;
        data[size++] = y;
        data[size++] = z;
        data[size++] = r;
        data[size++] = g;
        data[size++] = b;
        data[size++] = w;
        data[size++] = animKind;
        data[size++] = animPhase;
        data[size++] = animParam;
        data[size++] = material;
    }

    /**
     * Dodaje trojkat. Kolejnosc wierzcholkow jest poprawiana automatycznie tak, aby
     * front trojkata byl zwrocony OD punktu (refX, refY, refZ) - to eliminuje bledy nawiniecia.
     */
    public void triangle(float ax, float ay, float az,
                         float bx, float by, float bz,
                         float cx, float cy, float cz,
                         float r, float g, float b,
                         float refX, float refY, float refZ) {
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
        float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float nx = e1y * e2z - e1z * e2y;
        float ny = e1z * e2x - e1x * e2z;
        float nz = e1x * e2y - e1y * e2x;

        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) return; // zdegenerowany
        nx /= len; ny /= len; nz /= len;

        float mx = (ax + bx + cx) / 3f - refX;
        float my = (ay + by + cy) / 3f - refY;
        float mz = (az + bz + cz) / 3f - refZ;
        if (nx * mx + ny * my + nz * mz < 0f) {
            // zamiana b <-> c odwraca front
            float tx = bx, ty = by, tz = bz;
            bx = cx; by = cy; bz = cz;
            cx = tx; cy = ty; cz = tz;
            nx = -nx; ny = -ny; nz = -nz;
        }

        float light = AMBIENT + (1f - AMBIENT) * Math.max(0f, nx * SX + ny * SY + nz * SZ);
        r *= light; g *= light; b *= light;

        vertex(ax, ay, az, r, g, b);
        vertex(bx, by, bz, r, g, b);
        vertex(cx, cy, cz, r, g, b);
    }

    /** Trojkat terenu: front zawsze ku gorze. mat = WorldGenerator.MAT_SNOW / MAT_ICE. */
    public void terrainTriangle(float ax, float ay, float az,
                                float bx, float by, float bz,
                                float cx, float cy, float cz,
                                float r, float g, float b, float mat) {
        float rx = (ax + bx + cx) / 3f;
        float ry = (ay + by + cy) / 3f - 1f;
        float rz = (az + bz + cz) / 3f;
        float prev = material;
        material = mat;
        triangle(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b, rx, ry, rz);
        material = prev;
    }

    // ------------------------------------------------------------ bryly drzew

    /** Stozek (korona sosny): podstawa na y, wierzcholek na y + h. */
    public void cone(float x, float y, float z, float radius, float h, int sides,
                     float r, float g, float b, float phase) {
        float apexY = y + h;
        float refY = y + h * 0.3f;
        for (int i = 0; i < sides; i++) {
            float a0 = phase + (float) (2 * Math.PI * i / sides);
            float a1 = phase + (float) (2 * Math.PI * (i + 1) / sides);
            float x0 = x + (float) Math.cos(a0) * radius, z0 = z + (float) Math.sin(a0) * radius;
            float x1 = x + (float) Math.cos(a1) * radius, z1 = z + (float) Math.sin(a1) * radius;
            triangle(x0, y, z0, x1, y, z1, x, apexY, z, r, g, b, x, refY, z);   // bok
            triangle(x0, y, z0, x1, y, z1, x, y, z, r * 0.8f, g * 0.8f, b * 0.8f, x, refY, z); // spod
        }
    }

    /** Walec zwezajacy sie (pien): od y0 (promien r0) do y1 (promien r1) wokol osi (x, z). */
    public void trunk(float x, float z, float y0, float y1, float r0, float r1, int sides,
                      float r, float g, float b) {
        float refY = (y0 + y1) / 2f;
        for (int i = 0; i < sides; i++) {
            float a0 = (float) (2 * Math.PI * i / sides);
            float a1 = (float) (2 * Math.PI * (i + 1) / sides);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float bx0 = x + c0 * r0, bz0 = z + s0 * r0, bx1 = x + c1 * r0, bz1 = z + s1 * r0;
            float tx0 = x + c0 * r1, tz0 = z + s0 * r1, tx1 = x + c1 * r1, tz1 = z + s1 * r1;
            triangle(bx0, y0, bz0, bx1, y0, bz1, tx1, y1, tz1, r, g, b, x, refY, z);
            triangle(bx0, y0, bz0, tx1, y1, tz1, tx0, y1, tz0, r, g, b, x, refY, z);
        }
    }

    /**
     * Nieregularna "kula" low poly (korona drzewa liscastego): gora, pierscien, dol.
     * Wierzcholki pierscienia sa lekko przesuwane (jitter), zeby bryla nie byla idealna.
     */
    public void blob(float cx, float cy, float cz, float radius, float squash, int sides,
                     float r, float g, float b, int seed) {
        float topY = cy + radius * squash;
        float botY = cy - radius * squash * 0.8f;
        float[] rx = new float[sides], rz = new float[sides], ry = new float[sides];
        for (int i = 0; i < sides; i++) {
            float a = (float) (2 * Math.PI * i / sides);
            float j1 = 0.82f + 0.36f * frac(seed * 31 + i * 7 + 1);
            float j2 = (frac(seed * 17 + i * 13 + 5) - 0.5f) * radius * 0.35f;
            rx[i] = cx + (float) Math.cos(a) * radius * j1;
            rz[i] = cz + (float) Math.sin(a) * radius * j1;
            ry[i] = cy + j2;
        }
        for (int i = 0; i < sides; i++) {
            int k = (i + 1) % sides;
            float v = 0.92f + 0.16f * frac(seed * 7 + i * 3 + 2); // roznice kolorow miedzy scianami
            triangle(rx[i], ry[i], rz[i], rx[k], ry[k], rz[k], cx, topY, cz, r * v, g * v, b * v, cx, cy, cz);
            triangle(rx[i], ry[i], rz[i], rx[k], ry[k], rz[k], cx, botY, cz, r * v * 0.75f, g * v * 0.75f, b * v * 0.75f, cx, cy, cz);
        }
    }

    // ------------------------------------------------------------ rekwizyty gorskie (0.2.1)

    /** Cienki trojkatny pret (lina, szczebel, poreczy): od (x0,y0,z0) do (x1,y1,z1). */
    public void rod(float x0, float y0, float z0, float x1, float y1, float z1,
                    float radius, float r, float g, float b) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return;
        dx /= len; dy /= len; dz /= len;
        // u = dir x up (albo dir x X, gdy pret jest pionowy)
        float ux, uy, uz;
        if (Math.abs(dy) > 0.95f) { ux = 0f; uy = 0f; uz = 1f; }
        else { ux = dz; uy = 0f; uz = -dx; }
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;

        float[] px = new float[3], py = new float[3], pz = new float[3];
        for (int i = 0; i < 3; i++) {
            float a = (float) (2 * Math.PI * i / 3);
            float c = (float) Math.cos(a) * radius, sn = (float) Math.sin(a) * radius;
            px[i] = ux * c + vx * sn;
            py[i] = uy * c + vy * sn;
            pz[i] = uz * c + vz * sn;
        }
        float mx = (x0 + x1) / 2f, my = (y0 + y1) / 2f, mz = (z0 + z1) / 2f;
        for (int i = 0; i < 3; i++) {
            int k = (i + 1) % 3;
            float shade = 0.85f + 0.15f * i / 2f;
            triangle(x0 + px[i], y0 + py[i], z0 + pz[i], x1 + px[i], y1 + py[i], z1 + pz[i],
                     x1 + px[k], y1 + py[k], z1 + pz[k], r * shade, g * shade, b * shade, mx, my, mz);
            triangle(x0 + px[i], y0 + py[i], z0 + pz[i], x1 + px[k], y1 + py[k], z1 + pz[k],
                     x0 + px[k], y0 + py[k], z0 + pz[k], r * shade, g * shade, b * shade, mx, my, mz);
        }
    }

    /** Prostopadloscian o srodku (cx,cy,cz); os \"dlugosci\" skierowana wzdluz (fx, fz) (poziomo). */
    public void box(float cx, float cy, float cz, float fx, float fz,
                    float halfLen, float halfWid, float halfHei, float r, float g, float b) {
        float fl = (float) Math.sqrt(fx * fx + fz * fz);
        if (fl < 1e-5f) { fx = 1f; fz = 0f; fl = 1f; }
        fx /= fl; fz /= fl;
        float sx = -fz, sz = fx;   // bok
        float[][] c = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float a = (i & 1) == 0 ? -halfLen : halfLen;
            float w = (i & 2) == 0 ? -halfWid : halfWid;
            float h = (i & 4) == 0 ? -halfHei : halfHei;
            c[i][0] = cx + fx * a + sx * w;
            c[i][1] = cy + h;
            c[i][2] = cz + fz * a + sz * w;
        }
        int[][] faces = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
        float[] shade = {0.7f, 1.0f, 0.85f, 0.85f, 0.8f, 0.8f};
        for (int f = 0; f < 6; f++) {
            int[] q = faces[f];
            triangle(c[q[0]][0], c[q[0]][1], c[q[0]][2], c[q[1]][0], c[q[1]][1], c[q[1]][2],
                     c[q[2]][0], c[q[2]][1], c[q[2]][2], r * shade[f], g * shade[f], b * shade[f], cx, cy, cz);
            triangle(c[q[0]][0], c[q[0]][1], c[q[0]][2], c[q[2]][0], c[q[2]][1], c[q[2]][2],
                     c[q[3]][0], c[q[3]][1], c[q[3]][2], r * shade[f], g * shade[f], b * shade[f], cx, cy, cz);
        }
    }

    /** Dwustronny trojkat (tkanina): oba lica widoczne. */
    public void clothTriangle(float ax, float ay, float az, float bx, float by, float bz,
                              float cx, float cy, float cz, float r, float g, float b) {
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
        float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) return;
        nx /= len; ny /= len; nz /= len;
        float mx = (ax + bx + cx) / 3f, my = (ay + by + cy) / 3f, mz = (az + bz + cz) / 3f;
        triangle(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b, mx - nx, my - ny, mz - nz);
        triangle(ax, ay, az, bx, by, bz, cx, cy, cz, r * 0.9f, g * 0.9f, b * 0.9f, mx + nx, my + ny, mz + nz);
    }

    /** Dwustronny czworokat (a-b-c-d po kolei) z dwoch trojkatow tkaniny. */
    public void clothQuad(float ax, float ay, float az, float bx, float by, float bz,
                          float cx, float cy, float cz, float dx, float dy, float dz,
                          float r, float g, float b) {
        clothTriangle(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b);
        clothTriangle(ax, ay, az, cx, cy, cz, dx, dy, dz, r, g, b);
    }

    private static float frac(int n) {
        n = (n << 13) ^ n;
        int v = (n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff;
        return v / (float) 0x7fffffff;
    }
}
