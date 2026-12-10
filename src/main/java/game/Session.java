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
    public final DroppedItems dropped = new DroppedItems();   // przedmioty upuszczone w terenie (0.3.2)
    /** Identyfikator slotu zapisu (null = jeszcze nie zapisywano), nazwa i data utworzenia wyprawy. */
    public String saveId, saveName, createdAt;
    /** Ostatnia klatka sceny do miniatury zapisu (0.3.4; null = brak). Tablica nie jest modyfikowana po utworzeniu. */
    public volatile game.save.Thumbnail.Image thumbnail;
    public final Expedition exp;                              // plecak, wyposazenie, obozy, liny (0.3.1)
    public final float baseX, baseZ;                         // Lukla: punkt startu gry
    /** Ostatni odwiedzony oboz/wioska: tu budzi sie gracz po utracie przytomnosci (0.3.0). */
    public float lastCampX, lastCampZ;
    public final List<float[]> trail = new ArrayList<>();   // slad GPS {x, z}

    public float playTime;      // sekundy
    public float startYaw = 20f;
    public float startPitch = -6f;

    /** Nowa gra lub wczytanie: loadX/loadZ = pozycja z zapisu (NaN = start w obozie). */
    public Session(long seed, Settings settings, float loadX, float loadZ) {
        this(seed, settings, loadX, loadZ, null);
    }

    /**
     * Jak wyzej, ale zglasza postep ladowania (etykiety etapow + procent) do {@code task} - wywolywane
     * w watku tla przez ekran ladowania. Kolejnosc operacji jest taka, jak w grze, nie sztuczna.
     */
    public Session(long seed, Settings settings, float loadX, float loadZ, Loader.Task task) {
        this.seed = seed;
        stage(task, "loading.terrain", 0.00f);
        this.world = new World(seed);
        this.world.setLoadRadius(settings.viewDistance);

        float[] spawn = world.getGenerator().findSpawn();
        baseX = spawn[0];
        baseZ = spawn[1];
        lastCampX = baseX;
        lastCampZ = baseZ;
        stage(task, "loading.terrain", 0.30f);

        // patrz wzdluz szlaku w strone Phakding / Namche Bazaar
        startYaw = world.getGenerator().region().startYaw();
        startPitch = 4f;
        stage(task, "loading.terrain", 0.60f);

        float px = Float.isNaN(loadX) ? baseX : loadX;
        float pz = Float.isNaN(loadZ) ? baseZ : loadZ;
        world.preload(px, pz, 4);
        stage(task, "loading.weather", 0.75f);

        this.weather = new Weather(seed);
        stage(task, "loading.player", 0.88f);

        player = new Player(world, px, pz);
        exp = new Expedition(seed);
        dropped.attach(world);
        stage(task, "loading.player", 1.00f);
    }

    private static void stage(Loader.Task t, String labelKey, float progress) {
        if (t == null) return;
        t.label(labelKey);
        t.progress(progress);
    }

    /** Czy gracz jest w wiosce lub obozie (zapasy, brak lawin) - zapamietuje tez ostatni odwiedzony oboz. */
    public boolean isSheltered() {
        Expedition.Tent tent = exp.nearestTent(player.getX(), player.getZ(), 3.5f);
        if (tent != null) {                                   // wlasny namiot tez jest schronieniem
            lastCampX = tent.x;
            lastCampZ = tent.z;
            return true;
        }
        EverestRegion.Waypoint w = world.getGenerator().region().shelterOf(player.getX(), player.getZ());
        if (w == null) return false;
        lastCampX = w.x;
        lastCampZ = w.z;
        return true;
    }

    /** Nazwa miejsca, w ktorym stoi gracz (wioska, oboz, wlasny namiot) albo null. */
    public String placeLabel() {
        if (exp.nearestTent(player.getX(), player.getZ(), 3.5f) != null) return Lang.t("place.tent");
        EverestRegion.Waypoint w = world.getGenerator().region().shelterOf(player.getX(), player.getZ());
        return w == null ? null : Lang.opt("place." + w.key, w.key);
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
