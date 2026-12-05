package game;

import java.util.ArrayList;
import java.util.List;

/** Jedna rozgrywka: swiat + gracz + parametry + pogoda + dane zapisu. */
public class Session {

    public final long seed;
    public final World world;
    public final Player player;
    public final Vitals vitals = new Vitals();
    public final Weather weather;
    public final float baseX, baseZ;
    public final List<float[]> trail = new ArrayList<>();   // slad GPS {x, z}

    public float playTime;      // sekundy
    public float startYaw = 20f;
    public float startPitch = -6f;

    /** Nowa gra lub wczytanie: loadX/loadZ = pozycja z zapisu (NaN = start w obozie). */
    public Session(long seed, Settings settings, float loadX, float loadZ) {
        this.seed = seed;
        this.world = new World(seed);
        this.world.setLoadRadius(settings.viewDistance);
        this.weather = new Weather(seed);

        float[] spawn = world.getGenerator().findSpawn();
        baseX = spawn[0];
        baseZ = spawn[1];

        float px = Float.isNaN(loadX) ? baseX : loadX;
        float pz = Float.isNaN(loadZ) ? baseZ : loadZ;
        world.preload(px, pz, 4);
        player = new Player(world, px, pz);

        // patrz od obozu w strone najwyzszego szczytu w okolicy
        float[] peak = world.getGenerator().findHighest(baseX, baseZ, 700f);
        float dx = peak[0] - baseX, dz = peak[1] - baseZ;
        startYaw = (float) Math.toDegrees(Math.atan2(dx, -dz));
        startPitch = 4f;
    }

    public boolean isSheltered() {
        float dx = player.getX() - baseX, dz = player.getZ() - baseZ;
        return dx * dx + dz * dz < 14f * 14f;
    }

    public void recordTrail() {
        float x = player.getX(), z = player.getZ();
        if (trail.isEmpty()) {
            trail.add(new float[]{x, z});
            return;
        }
        float[] last = trail.get(trail.size() - 1);
        float dx = x - last[0], dz = z - last[1];
        if (dx * dx + dz * dz > 100f) {      // co 10 jednostek
            trail.add(new float[]{x, z});
            if (trail.size() > 300) trail.remove(0);
        }
    }
}
