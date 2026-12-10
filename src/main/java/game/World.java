package game;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Swiat = mapa chunkow wokol gracza + zapytania o teren i drzewa (do kolizji). */
public class World {

    /** Domyslny promien (w chunkach), w ktorym swiat jest zaladowany. */
    public static final int DEFAULT_LOAD_RADIUS = 14;
    private static final int CHUNKS_PER_FRAME = 6;

    private int loadRadius = DEFAULT_LOAD_RADIUS;

    private final Map<Long, Chunk> chunks = new HashMap<>();
    private final List<Chunk> removed = new ArrayList<>();
    private final WorldGenerator generator;
    private final Props props;
    private final long seed;

    public World(long seed) {
        this.seed = seed;
        this.generator = new WorldGenerator(seed);
        this.props = new Props(generator);
    }

    public long getSeed() { return seed; }

    public int getLoadRadius() { return loadRadius; }

    /** Zasieg widocznosci w chunkach (opcje gry). */
    public void setLoadRadius(int radius) { this.loadRadius = Math.max(4, Math.min(24, radius)); }

    private int unloadRadius() { return loadRadius + 2; }
    public WorldGenerator getGenerator() { return generator; }
    public Props getProps() { return props; }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    public Chunk getChunk(int cx, int cz) { return chunks.get(key(cx, cz)); }
    public Collection<Chunk> getChunks() { return chunks.values(); }
    public int getLoadedChunkCount() { return chunks.size(); }

    /** Chunki usuniete od ostatniego wywolania (Renderer zwalnia ich siatki GPU). */
    public List<Chunk> drainRemoved() {
        List<Chunk> copy = new ArrayList<>(removed);
        removed.clear();
        return copy;
    }

    // ------------------------------------------------------------ teren i kolizje

    /** Rodzaj podloza w punkcie (+ jednostkowa normalna w normal[0..2], moze byc null). */
    public SurfaceType surfaceAt(float x, float z, float[] normal) {
        return generator.surfaceAt(x, z, normal);
    }

    // --- dynamiczne struktury gracza: namioty (0.3.1)
    private final java.util.List<EverestRegion.Structure> dynamicStructures = new java.util.ArrayList<>();

    public void addDynamicStructure(EverestRegion.Structure s) {
        dynamicStructures.add(s);
        markDirtyAround(s.x, s.z, 6f);
    }

    public void removeDynamicStructure(EverestRegion.Structure s) {
        dynamicStructures.remove(s);
        markDirtyAround(s.x, s.z, 6f);
    }

    public java.util.List<EverestRegion.Structure> dynamicStructures() { return dynamicStructures; }

    /** Oznacza do przebudowy chunki w promieniu r od punktu (np. po rozstawieniu namiotu lub liny). */
    public void markDirtyAround(float x, float z, float r) {
        int c0x = Math.floorDiv((int) Math.floor(x - r), Chunk.SIZE), c1x = Math.floorDiv((int) Math.floor(x + r), Chunk.SIZE);
        int c0z = Math.floorDiv((int) Math.floor(z - r), Chunk.SIZE), c1z = Math.floorDiv((int) Math.floor(z + r), Chunk.SIZE);
        for (int cx = c0x; cx <= c1x; cx++) {
            for (int cz = c0z; cz <= c1z; cz++) {
                Chunk c = getChunk(cx, cz);
                if (c != null) c.markDirty();
            }
        }
    }

    /** Czy w (x, z) jest lina stala w zasiegu reki (punkt asekuracji). */
    public boolean hasRopeSupport(float x, float z) {
        return props.ropeSupportAt(x, z);
    }

    /** Wysokosc samego terenu (bez mostow) - do rysowania, czastek, zapytan nieosobowych. */
    public float groundHeight(float x, float z) {
        return generator.groundHeight(x, z);
    }

    /**
     * Wysokosc, na ktorej stoi postac znajdujaca sie na wysokosci fromY: teren albo pomost mostu
     * z drabin, jesli gracz jest na nim lub nad nim. Pod mostem (w szczelinie) most sie nie liczy.
     */
    public float groundHeight(float x, float z, float fromY) {
        float g = generator.groundHeight(x, z);
        float d = props.deckAt(x, z, fromY, g);
        return Float.isNaN(d) ? g : d;
    }

    /** Czy okrag o promieniu 'radius' w (x, z) zahacza o pien drzewa. */
    public boolean hitsTree(float x, float z, float radius) {
        int cx = Math.floorDiv((int) Math.floor(x), WorldGenerator.TREE_CELL);
        int cz = Math.floorDiv((int) Math.floor(z), WorldGenerator.TREE_CELL);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Tree t = generator.treeInCell(cx + dx, cz + dz);
                if (t == null) continue;
                float ox = x - t.x, oz = z - t.z;
                float r = radius + t.trunkRadius;
                if (ox * ox + oz * oz < r * r) return true;
            }
        }
        // glazy (0.3.0)
        int rx = Math.floorDiv((int) Math.floor(x), WorldGenerator.ROCK_CELL);
        int rz = Math.floorDiv((int) Math.floor(z), WorldGenerator.ROCK_CELL);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Rock rk = generator.rockInCell(rx + dx, rz + dz);
                if (rk == null) continue;
                float ox = x - rk.x, oz = z - rk.z;
                float r = radius + rk.radius * 0.85f;
                if (ox * ox + oz * oz < r * r) return true;
            }
        }
        // namioty, domy i czortenie obozowisk (0.3.0) oraz namioty gracza (0.3.1)
        for (int i = 0; i < dynamicStructures.size(); i++) {
            EverestRegion.Structure st = dynamicStructures.get(i);
            float ox = x - st.x, oz = z - st.z, rs = st.radius * 0.8f + radius;
            if (ox * ox + oz * oz < rs * rs) return true;
        }
        return generator.region().hitsStructure(x, z, radius);
    }

    // ------------------------------------------------------------ ladowanie chunkow

    /** Synchronicznie tworzy wszystko w promieniu (start gry). */
    public void preload(float px, float pz, int radius) {
        int pcx = Math.floorDiv((int) Math.floor(px), Chunk.SIZE);
        int pcz = Math.floorDiv((int) Math.floor(pz), Chunk.SIZE);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radius * radius && getChunk(pcx + dx, pcz + dz) == null) {
                    chunks.put(key(pcx + dx, pcz + dz), new Chunk(pcx + dx, pcz + dz));
                }
            }
        }
    }

    /** Oznacza wszystkie chunki jako wymagajace przebudowy siatki (po zwolnieniu siatek GPU). */
    public void markAllDirty() {
        for (Chunk c : chunks.values()) c.markDirty();
    }

    /** Co klatke: dodaje najblizsze brakujace chunki, usuwa dalekie. */
    public void update(float px, float pz) {
        int pcx = Math.floorDiv((int) Math.floor(px), Chunk.SIZE);
        int pcz = Math.floorDiv((int) Math.floor(pz), Chunk.SIZE);

        Iterator<Chunk> it = chunks.values().iterator();
        while (it.hasNext()) {
            Chunk c = it.next();
            int dx = c.getChunkX() - pcx;
            int dz = c.getChunkZ() - pcz;
            if (dx * dx + dz * dz > unloadRadius() * unloadRadius()) {
                it.remove();
                removed.add(c);
            }
        }

        List<int[]> missing = new ArrayList<>();
        for (int dx = -loadRadius; dx <= loadRadius; dx++) {
            for (int dz = -loadRadius; dz <= loadRadius; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 <= loadRadius * loadRadius && getChunk(pcx + dx, pcz + dz) == null) {
                    missing.add(new int[]{pcx + dx, pcz + dz, d2});
                }
            }
        }
        missing.sort((a, b) -> Integer.compare(a[2], b[2]));

        for (int i = 0; i < Math.min(CHUNKS_PER_FRAME, missing.size()); i++) {
            int cx = missing.get(i)[0], cz = missing.get(i)[1];
            chunks.put(key(cx, cz), new Chunk(cx, cz));
        }
    }
}
