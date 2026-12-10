package game;

/**
 * Geometria rekwizytow gorskich (mosty z drabin, szczyty z chorągiewkami, liny stale).
 * Ruch na wietrze nie jest tu liczony - wierzcholki dostaja wage/rodzaj animacji
 * (MeshBuilder.anim), a przesuniecie wykonuje block.vert.
 */
public final class PropMesh {

    private PropMesh() {}

    /** Pięc kolorow flag modlitewnych: niebieski, bialy, czerwony, zielony, zolty. */
    private static final float[][] PRAYER = {
        {0.15f, 0.35f, 0.85f}, {0.95f, 0.95f, 0.95f}, {0.85f, 0.15f, 0.15f},
        {0.15f, 0.65f, 0.30f}, {0.95f, 0.80f, 0.15f}
    };

    private static final float[] WOOD = {0.56f, 0.40f, 0.25f};
    private static final float[] METAL = {0.62f, 0.68f, 0.76f};
    private static final float[] ROPE_ORANGE = {0.92f, 0.45f, 0.12f};

    private static float phaseOf(int seed) {
        return (seed & 1023) * 0.0125f;
    }

    // ============================================================ most z drabin

    /**
     * Most: dwie szyny drabiny, szczeble, poreczy z lin i slupki na obu koncach.
     * Caly pomost (szyny, szczeble, poreczy) ma ANIM_ROPE z waga 4t(1-t) - kolysze sie
     * jak jeden obiekt, a kotwice sa nieruchome.
     */
    public static void bridge(MeshBuilder mb, Props.Bridge b) {
        final Props.Bridge br = b;
        float sx = -b.dirZ, sz = b.dirX;
        float len = b.length;
        float phase = phaseOf(b.seed);
        float amp = Math.min(1.0f, 0.05f * len);

        mb.anim(MeshBuilder.ANIM_ROPE, amp, phase, (x, y, z) -> {
            float t = Math.max(0f, Math.min(1f, br.t(x, z)));
            return 4f * t * (1f - t);
        });

        int segs = Math.max(4, Math.round(len / 1.5f));
        for (int side = -1; side <= 1; side += 2) {
            float lat = side * 0.42f;
            for (int i = 0; i < segs; i++) {
                float t0 = (float) i / segs, t1 = (float) (i + 1) / segs;
                mb.rod(px(b, t0, lat, sx), b.deckY(t0), pz(b, t0, lat, sz),
                       px(b, t1, lat, sx), b.deckY(t1), pz(b, t1, lat, sz),
                       0.045f, METAL[0], METAL[1], METAL[2]);
                // poreczy (lina) 1 m nad pomostem
                float hl = side * 0.52f;
                mb.rod(px(b, t0, hl, sx), b.deckY(t0) + 1.05f, pz(b, t0, hl, sz),
                       px(b, t1, hl, sx), b.deckY(t1) + 1.05f, pz(b, t1, hl, sz),
                       0.03f, ROPE_ORANGE[0], ROPE_ORANGE[1], ROPE_ORANGE[2]);
            }
            // slupki lin co ok. 3 jednostki
            int posts = Math.max(1, Math.round(len / 3f));
            for (int i = 1; i < posts; i++) {
                float t = (float) i / posts;
                mb.rod(px(b, t, side * 0.45f, sx), b.deckY(t), pz(b, t, side * 0.45f, sz),
                       px(b, t, side * 0.52f, sx), b.deckY(t) + 1.05f, pz(b, t, side * 0.52f, sz),
                       0.022f, ROPE_ORANGE[0] * 0.85f, ROPE_ORANGE[1] * 0.85f, ROPE_ORANGE[2] * 0.85f);
            }
        }

        // szczeble (plaskie, szerokie) - tu chodzi gracz
        int rungs = Math.max(4, Math.round(len / 0.45f));
        for (int i = 1; i < rungs; i++) {
            float t = (float) i / rungs;
            float shade = 0.9f + 0.1f * (i % 2);
            mb.box(px(b, t, 0f, sx), b.deckY(t), pz(b, t, 0f, sz), sx, sz,
                   0.47f, 0.05f, 0.02f, 0.80f * shade, 0.82f * shade, 0.86f * shade);
        }
        mb.clearAnim();

        // slupki kotwiczace i choragiewki na koncach
        anchorPost(mb, b.ax, b.ay, b.az, sx, sz, phase, 0.12f, 0.35f, 0.85f);
        anchorPost(mb, b.bx, b.by, b.bz, sx, sz, phase + 1.7f, 0.92f, 0.20f, 0.15f);
    }

    private static float px(Props.Bridge b, float t, float lat, float sx) {
        return b.ax + (b.bx - b.ax) * t + sx * lat;
    }

    private static float pz(Props.Bridge b, float t, float lat, float sz) {
        return b.az + (b.bz - b.az) * t + sz * lat;
    }

    private static void anchorPost(MeshBuilder mb, float x, float y, float z, float sx, float sz,
                                   float phase, float r, float g, float bl) {
        for (int side = -1; side <= 1; side += 2) {
            float cx = x + sx * 0.55f * side, cz = z + sz * 0.55f * side;
            float gy = y;
            mb.trunk(cx, cz, gy - 0.5f, gy + 1.5f, 0.07f, 0.05f, 5, WOOD[0], WOOD[1], WOOD[2]);
            if (side > 0) pennant(mb, cx, gy + 1.5f, cz, 0.9f, 0.45f, r, g, bl, phase);
        }
    }

    // ============================================================ chorągwie

    /** Choragiewka (trojkatny proporczyk) na szczycie masztu: zbudowana wzdluz +X, shader obraca ja z wiatrem. */
    public static void pennant(MeshBuilder mb, final float x, float topY, float z, final float length,
                               float height, float r, float g, float b, float phase) {
        mb.anim(MeshBuilder.ANIM_PENNANT, length, phase, (vx, vy, vz) -> (vx - x) / length);
        mb.clothTriangle(x, topY, z,
                         x + length, topY - height * 0.5f, z,
                         x, topY - height, z, r, g, b);
        mb.clearAnim();
    }

    // ============================================================ szczyt

    /** Kopiec kamieni, maszt z czerwona choragwia i trzy sznury kolorowych flag modlitewnych. */
    public static void summit(MeshBuilder mb, WorldGenerator gen, Props.Summit s) {
        float x = s.x, y = s.y, z = s.z;
        float phase = phaseOf(s.seed);

        // kopiec (kamienie + czapa sniegu)
        mb.cone(x, y - 0.25f, z, 1.5f, 1.25f, 6, 0.46f, 0.46f, 0.50f, 0f);
        mb.cone(x + 0.2f, y + 0.65f, z - 0.1f, 0.95f, 0.9f, 6, 0.50f, 0.50f, 0.54f, 0.5f);
        mb.cone(x, y + 1.15f, z, 0.7f, 0.5f, 6, 0.95f, 0.97f, 1.0f, 0.3f);

        // maszt + choragiew
        float poleTop = y + 4.8f;
        mb.trunk(x, z, y - 0.2f, poleTop, 0.10f, 0.07f, 5, WOOD[0], WOOD[1], WOOD[2]);
        pennant(mb, x, poleTop - 0.05f, z, 1.7f, 0.85f, 0.85f, 0.12f, 0.12f, phase);

        // sznury flag modlitewnych do trzech palikow
        float baseAng = (s.seed & 255) / 255f * 6.2831853f;
        for (int i = 0; i < 3; i++) {
            float ang = baseAng + i * 2.09f + ((s.seed >> (8 + i * 3)) & 7) * 0.06f;
            float dist = 6.5f + 3.0f * (((s.seed >>> (4 + i * 5)) & 15) / 15f);
            float stX = x + (float) Math.cos(ang) * dist;
            float stZ = z + (float) Math.sin(ang) * dist;
            float stY = gen.groundHeight(stX, stZ);
            float stakeTop = stY + 2.3f;
            mb.trunk(stX, stZ, stY - 0.3f, stakeTop, 0.07f, 0.05f, 5, WOOD[0], WOOD[1], WOOD[2]);
            prayerString(mb, x, poleTop - 0.35f, z, stX, stakeTop, stZ, phase + i * 1.3f);
        }
    }

    /** Sznur z zwisajacymi, kolorowymi flagami; lina ugina sie i faluje, flagi trzepocza. */
    private static void prayerString(MeshBuilder mb, final float x0, final float y0, final float z0,
                                     float x1, float y1, float z1, float phase) {
        final float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        final float hl2 = Math.max(1e-4f, dx * dx + dz * dz);
        float len = (float) Math.sqrt(hl2 + dy * dy);
        float sag = 0.25f + 0.05f * len;

        mb.anim(MeshBuilder.ANIM_ROPE, 0.3f, phase, (x, y, z) -> {
            float t = Math.max(0f, Math.min(1f, ((x - x0) * dx + (z - z0) * dz) / hl2));
            return 4f * t * (1f - t);
        });
        int segs = Math.max(4, Math.round(len / 1.2f));
        for (int i = 0; i < segs; i++) {
            float t0 = (float) i / segs, t1 = (float) (i + 1) / segs;
            mb.rod(x0 + dx * t0, y0 + dy * t0 - sag * 4f * t0 * (1f - t0), z0 + dz * t0,
                   x0 + dx * t1, y0 + dy * t1 - sag * 4f * t1 * (1f - t1), z0 + dz * t1,
                   0.025f, 0.85f, 0.80f, 0.70f);
        }
        mb.clearAnim();

        float hlen = (float) Math.sqrt(hl2);
        float ux = dx / hlen, uz = dz / hlen;
        int flags = Math.max(2, (int) (len / 0.9f));
        final float fh = 0.55f;
        for (int i = 0; i < flags; i++) {
            float t = (i + 0.5f) / flags;
            float cy = y0 + dy * t - sag * 4f * t * (1f - t);
            float cx = x0 + dx * t, cz = z0 + dz * t;
            final float top = cy - 0.02f;
            float[] col = PRAYER[i % PRAYER.length];
            mb.anim(MeshBuilder.ANIM_HANGING_FLAG, fh, phase + i * 0.7f, (vx, vy, vz) -> (top - vy) / fh);
            mb.clothQuad(cx - ux * 0.27f, top, cz - uz * 0.27f,
                         cx + ux * 0.27f, top, cz + uz * 0.27f,
                         cx + ux * 0.27f, top - fh, cz + uz * 0.27f,
                         cx - ux * 0.27f, top - fh, cz - uz * 0.27f,
                         col[0], col[1], col[2]);
            mb.clearAnim();
        }
    }

    // ============================================================ lina stala

    /** Paliki lin stalych: jeden odcinek liny (anchor i -> i+1) i palik w punkcie i. */
    public static void ropeSegment(MeshBuilder mb, WorldGenerator gen, Props.FixedRope r, int i) {
        float x0 = r.x[i], y0 = r.y[i], z0 = r.z[i];
        float phase = phaseOf(r.seed + i * 31);

        // palik z chorągiewka (na przemian pomaranczowa i biala)
        mb.trunk(x0, z0, y0 - 0.25f, y0 + 0.95f, 0.05f, 0.04f, 5, ROPE_ORANGE[0], ROPE_ORANGE[1], ROPE_ORANGE[2]);
        boolean white = ((r.seed + i) & 1) == 0;
        pennant(mb, x0, y0 + 0.95f, z0, 0.55f, 0.30f,
                white ? 0.95f : 0.92f, white ? 0.95f : 0.35f, white ? 0.95f : 0.10f, phase);

        if (i + 1 >= r.anchors()) return;
        float x1 = r.x[i + 1], z1 = r.z[i + 1];
        float len = (float) Math.hypot(x1 - x0, z1 - z0);
        int n = Math.max(2, (int) Math.ceil(len / 1.6f));

        mb.anim(MeshBuilder.ANIM_ROPE, 0.4f, phase, (x, y, z) -> 0.3f);
        float px = x0, pz = z0, py = y0 + 0.95f;
        for (int k = 1; k <= n; k++) {
            float t = (float) k / n;
            float x = x0 + (x1 - x0) * t, z = z0 + (z1 - z0) * t;
            float u = 2f * t - 1f;
            float y = gen.groundHeight(x, z) + 0.32f + 0.63f * u * u;   // przy palikach wyzej, w polowie lezy przy gruncie
            mb.rod(px, py, pz, x, y, z, 0.03f, ROPE_ORANGE[0], ROPE_ORANGE[1], ROPE_ORANGE[2]);
            px = x; py = y; pz = z;
        }
        mb.clearAnim();
    }
}
