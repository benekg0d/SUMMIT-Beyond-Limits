package game;

/**
 * Chunk 16x16 jednostek. Nie trzyma danych - teren i drzewa wynikaja z WorldGenerator,
 * wiec chunk to po prostu "kawalek swiata, ktory ma wlasna siatke".
 */
public class Chunk {

    public static final int SIZE = 16;
    /** Pol siatki terenu na bok chunka. */
    public static final int CELLS = (int) (SIZE / WorldGenerator.CELL);

    private final int chunkX;
    private final int chunkZ;
    private boolean dirty = true;

    public Chunk(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public int getChunkX() { return chunkX; }
    public int getChunkZ() { return chunkZ; }
    public int getWorldX() { return chunkX * SIZE; }
    public int getWorldZ() { return chunkZ * SIZE; }

    public boolean isDirty() { return dirty; }
    public void markDirty() { dirty = true; }

    public MeshBuilder buildMesh(World world) {
        WorldGenerator gen = world.getGenerator();
        MeshBuilder mb = new MeshBuilder();
        float cell = WorldGenerator.CELL;
        int gx0 = chunkX * CELLS;
        int gz0 = chunkZ * CELLS;

        // wysokosci wierzcholkow (CELLS+1)^2, liczone raz
        float[][] h = new float[CELLS + 1][CELLS + 1];
        for (int i = 0; i <= CELLS; i++)
            for (int j = 0; j <= CELLS; j++)
                h[i][j] = gen.vertexHeight(gx0 + i, gz0 + j);

        float[] col = new float[4];
        for (int i = 0; i < CELLS; i++) {
            for (int j = 0; j < CELLS; j++) {
                int gx = gx0 + i, gz = gz0 + j;
                float x0 = gx * cell, x1 = x0 + cell, z0 = gz * cell, z1 = z0 + cell;
                float h00 = h[i][j], h10 = h[i + 1][j], h01 = h[i][j + 1], h11 = h[i + 1][j + 1];

                if (gen.diagonalA(gx, gz)) {
                    tri(mb, gen, gx, gz, 0, x0, h00, z0, x0, h01, z1, x1, h11, z1, col);
                    tri(mb, gen, gx, gz, 1, x0, h00, z0, x1, h11, z1, x1, h10, z0, col);
                } else {
                    tri(mb, gen, gx, gz, 0, x0, h00, z0, x0, h01, z1, x1, h10, z0, col);
                    tri(mb, gen, gx, gz, 1, x1, h10, z0, x0, h01, z1, x1, h11, z1, col);
                }
            }
        }

        addTrees(mb, gen);
        addRocks(mb, gen);
        addStructures(mb, gen, world);
        addProps(mb, world);
        addPlayerRopes(mb, world);
        dirty = false;
        return mb;
    }

    private static void tri(MeshBuilder mb, WorldGenerator gen, int gx, int gz, int idx,
                            float ax, float ay, float az, float bx, float by, float bz,
                            float cx, float cy, float cz, float[] col) {
        // normalna do doboru koloru (nachylenie)
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
        float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float nx = e1y * e2z - e1z * e2y;
        float ny = e1z * e2x - e1x * e2z;
        float nz = e1x * e2y - e1y * e2x;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float slope = Math.abs(ny) / len;
        gen.terrainColor(slope, (ay + by + cy) / 3f, (ax + bx + cx) / 3f, (az + bz + cz) / 3f, gx, gz, idx, col);
        mb.terrainTriangle(ax, ay, az, bx, by, bz, cx, cy, cz, col[0], col[1], col[2], col[3]);
    }

    /** Drzewo nalezy do chunka, w ktorym lezy jego pien (korona moze wystawac poza chunk). */
    private void addTrees(MeshBuilder mb, WorldGenerator gen) {
        int wx0 = getWorldX(), wz0 = getWorldZ();
        int cx0 = Math.floorDiv(wx0, WorldGenerator.TREE_CELL);
        int cx1 = Math.floorDiv(wx0 + SIZE - 1, WorldGenerator.TREE_CELL);
        int cz0 = Math.floorDiv(wz0, WorldGenerator.TREE_CELL);
        int cz1 = Math.floorDiv(wz0 + SIZE - 1, WorldGenerator.TREE_CELL);

        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                Tree t = gen.treeInCell(cx, cz);
                if (t == null) continue;
                if (t.x < wx0 || t.x >= wx0 + SIZE || t.z < wz0 || t.z >= wz0 + SIZE) continue;
                addTree(mb, t);
            }
        }
    }

    /** Glaz nalezy do chunka, w ktorym lezy jego srodek. */
    private void addRocks(MeshBuilder mb, WorldGenerator gen) {
        int wx0 = getWorldX(), wz0 = getWorldZ(), rc = WorldGenerator.ROCK_CELL;
        int cx0 = Math.floorDiv(wx0, rc), cx1 = Math.floorDiv(wx0 + SIZE - 1, rc);
        int cz0 = Math.floorDiv(wz0, rc), cz1 = Math.floorDiv(wz0 + SIZE - 1, rc);
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                Rock r = gen.rockInCell(cx, cz);
                if (r == null || r.x < wx0 || r.x >= wx0 + SIZE || r.z < wz0 || r.z >= wz0 + SIZE) continue;
                CampMesh.rock(mb, r);
            }
        }
    }

    /** Namioty, domy i czortenie obozowisk Everestu. */
    private void addStructures(MeshBuilder mb, WorldGenerator gen, World world) {
        for (EverestRegion.Structure s : gen.region().structuresIn(chunkX, chunkZ)) CampMesh.structure(mb, gen, s);
        for (EverestRegion.Structure s : world.dynamicStructures()) {          // namioty gracza
            if (inside(s.x, s.z)) CampMesh.structure(mb, gen, s);
        }
    }

    /** Mosty, szczyty i liny stale nalezace do tego chunka (wlasciciel = chunk z punktem odniesienia). */
    private void addProps(MeshBuilder mb, World world) {
        Props props = world.getProps();
        WorldGenerator gen = world.getGenerator();
        int cellX = Props.cellOfChunk(chunkX), cellZ = Props.cellOfChunk(chunkZ);
        for (Props.Bridge b : props.bridgesInCell(cellX, cellZ)) {
            if (inside(b.midX(), b.midZ())) PropMesh.bridge(mb, b);
        }
        for (Props.Summit s : props.summitsInCell(cellX, cellZ)) {
            if (inside(s.x, s.z)) PropMesh.summit(mb, gen, s);
        }
        for (Props.FixedRope r : props.ropesInCell(cellX, cellZ)) {
            for (int i = 0; i < r.anchors(); i++) {
                if (inside(r.x[i], r.z[i])) PropMesh.ropeSegment(mb, gen, r, i);
            }
        }
    }

    private void addPlayerRopes(MeshBuilder mb, World world) {
        WorldGenerator gen = world.getGenerator();
        for (Props.FixedRope r : world.getProps().dynamicRopes()) {
            for (int i = 0; i < r.anchors(); i++) {
                if (inside(r.x[i], r.z[i])) PropMesh.ropeSegment(mb, gen, r, i);
            }
        }
    }

    private boolean inside(float x, float z) {
        int wx0 = getWorldX(), wz0 = getWorldZ();
        return x >= wx0 && x < wx0 + SIZE && z >= wz0 && z < wz0 + SIZE;
    }

    /**
     * Drzewa pod sniegiem (0.2.1): ciemna zielen mieszana z bielą, "oszronione" drzewa liscaste.
     * Wszystkie ruszaja sie lekko na wietrze (ANIM_TREE; waga rosnie z wysokoscia nad gruntem).
     */
    private static void addTree(MeshBuilder mb, Tree t) {
        float v = 0.90f + 0.2f * frac(t.seed, 1);   // wariacja koloru miedzy drzewami
        float baseY = t.groundY - 0.3f;             // pien lekko zakopany w zboczu
        final float gy = t.groundY;
        final float hh = t.height;
        float phase = frac(t.seed, 7) * 6.2831853f;

        if (t.kind == Tree.PINE) {
            float trunkTop = t.groundY + t.height * 0.4f;
            mb.anim(MeshBuilder.ANIM_TREE, 0.45f, phase, (x, y, z) -> (float) Math.pow(Math.max(0f, (y - gy) / hh), 2.0));
            mb.trunk(t.x, t.z, baseY, trunkTop, t.trunkRadius, t.trunkRadius * 0.7f, 6, 0.36f, 0.25f, 0.15f);

            float R = 1.2f + t.height * 0.19f;
            for (int i = 0; i < 3; i++) {
                float by = t.groundY + t.height * (0.22f + 0.23f * i);
                float radius = R * (1f - 0.27f * i);
                float ch = t.height * 0.36f;
                float snowMix = 0.50f + 0.12f * i;                // wyzsze pietra bardziej zasniezone
                float gr = 0.12f * v, gg = (0.34f + 0.05f * i) * v, gb = 0.17f * v;
                mb.cone(t.x, by, t.z, radius, ch, 7,
                        gr + (0.93f - gr) * snowMix, gg + (0.96f - gg) * snowMix, gb + (1.0f - gb) * snowMix,
                        frac(t.seed, 2 + i) * 3f);
            }
        } else {
            float trunkTop = t.groundY + t.height * 0.55f;
            mb.anim(MeshBuilder.ANIM_TREE, 0.6f, phase, (x, y, z) -> (float) Math.pow(Math.max(0f, (y - gy) / hh), 2.0));
            mb.trunk(t.x, t.z, baseY, trunkTop, t.trunkRadius, t.trunkRadius * 0.75f, 6, 0.34f, 0.27f, 0.20f);

            float R = 1.7f + t.height * 0.20f;
            // oszronione korony: szaro-biale z lekkim blekitem (zamiast zielonych / jesiennych)
            float tint = 0.90f + 0.10f * frac(t.seed, 9);
            float r = 0.80f * tint, g = 0.87f * tint, b = 0.92f * tint;
            float cy = t.groundY + t.height * 0.68f;
            mb.blob(t.x, cy, t.z, R, 0.85f, 7, r * v, g * v, b * v, t.seed);
            mb.blob(t.x + (frac(t.seed, 4) - 0.5f) * R * 0.6f, cy + R * 0.55f,
                    t.z + (frac(t.seed, 5) - 0.5f) * R * 0.6f, R * 0.65f, 0.9f, 6,
                    Math.min(1f, r * v * 1.08f), Math.min(1f, g * v * 1.08f), Math.min(1f, b * v * 1.08f), t.seed + 99);
        }
        mb.clearAnim();
    }

    private static float frac(int seed, int salt) {
        int n = seed * 374761393 + salt * 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        n ^= n >>> 16;
        return (n & 0xFFFFFF) / (float) 0x1000000;
    }
}
