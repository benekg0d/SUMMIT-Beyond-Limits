package game;

import game.items.ItemRegistry;
import game.save.SaveStore;
import game.util.GameDirs;
import game.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Zapis i odczyt gry (0.3.2): katalog {@code saves/<id>/} z plikami JSON (metadata, world, player, inventory,
 * equipment, camps, dropped_items, mods). Teren nie jest zapisywany - wynika z ziarna i wersji generatora.
 * Migawke wszystkich dokumentow budujemy w jednej chwili (spojnosc), a zapis na dysk idzie przez {@link SaveStore}.
 */
public final class SaveGame {
    private SaveGame() {}

    public static final int SCHEMA = 1;

    /** Dostawca listy wymaganych modow (ustawiany przez ModManager): lista {id, version, name}. */
    public static Supplier<List<Map<String, Object>>> modsSupplier = ArrayList::new;
    /** Sprawdza, czy mod o danym id jest aktualnie zaladowany. */
    public static java.util.function.Predicate<String> modLoaded = id -> false;

    private static String lastError;
    private static final List<String> lastWarnings = new ArrayList<>();

    public static String consumeError() { String e = lastError; lastError = null; return e; }

    public static List<String> consumeWarnings() {
        List<String> w = new ArrayList<>(lastWarnings);
        lastWarnings.clear();
        return w;
    }

    // ------------------------------------------------------------ migawka

    /** Komplet dokumentow zapisu zbudowany w jednej chwili. */
    public static final class Snapshot {
        public final Map<String, Map<String, Object>> docs = new LinkedHashMap<>();
        public final Map<String, Object> meta = new LinkedHashMap<>();
        /** Miniatura (0.3.4) - kodowana do PNG dopiero przy zapisie plikow (tez w watku tla). */
        public game.save.Thumbnail.Image thumbnail;
    }

    public static Snapshot snapshot(Session s, Camera cam, String name, String createdAt) {
        Snapshot sn = new Snapshot();
        Vitals v = s.vitals;

        sn.docs.put("world.json", Json.obj(
                "schemaVersion", SCHEMA,
                "seed", String.valueOf(s.seed),
                "generator", "summit:everest",
                "generatorVersion", Version.WORLD_GEN,
                "weather", Json.obj("type", s.weather.getType().name(), "timeLeft", s.weather.getTimeLeft(), "windFromDeg", s.weather.getWindFromDeg()),
                "lastCamp", Json.obj("x", s.lastCampX, "z", s.lastCampZ),
                "playTimeSec", s.playTime));

        sn.docs.put("player.json", Json.obj(
                "schemaVersion", SCHEMA,
                "position", Json.obj("x", s.player.getX(), "z", s.player.getZ()),
                "camera", Json.obj("yaw", cam == null ? s.startYaw : cam.getYaw(), "pitch", cam == null ? s.startPitch : cam.getPitch()),
                "vitals", Json.obj("stamina", v.getStamina(), "arms", v.getArms(), "oxygen", v.getOxygen(), "bodyTemp", v.getBodyTemp(),
                        "hydration", v.getHydration(), "calories", v.getCalories(), "waterSips", v.getWaterSips(), "foodBars", v.getFoodBars()),
                "acclimatization", Json.obj("level", v.getAcclimatization(), "altitudeM", v.getAcclimAlt(), "ams", v.getAms())));

        sn.docs.put("inventory.json", s.exp.inventoryJson());
        sn.docs.put("equipment.json", s.exp.equipmentJson());
        sn.docs.put("camps.json", s.exp.campsJson());
        sn.docs.put("dropped_items.json", s.dropped.toJson());
        List<Object> mods = new ArrayList<>(modsSupplier.get());
        sn.docs.put("mods.json", Json.obj("schemaVersion", SCHEMA, "requiredMods", mods));

        sn.meta.put("schemaVersion", SCHEMA);
        sn.meta.put("saveFormat", Version.SAVE_FORMAT);
        sn.meta.put("id", s.saveId);
        sn.meta.put("name", name);
        sn.meta.put("createdAt", createdAt);
        sn.meta.put("savedAt", SaveStore.timestamp());
        sn.meta.put("gameVersion", Version.GAME);
        sn.meta.put("worldGen", Version.WORLD_GEN);
        sn.meta.put("seed", String.valueOf(s.seed));
        sn.meta.put("playTimeSec", s.playTime);
        sn.meta.put("altitudeM", Math.round(s.player.getAltitudeMeters()));
        sn.meta.put("requiredMods", new ArrayList<Object>(mods));
        sn.thumbnail = s.thumbnail;
        return sn;
    }

    // ------------------------------------------------------------ zapis

    /** Zapis synchroniczny do slotu sesji (tworzy nowy slot przy pierwszym zapisie). */
    public static boolean save(Session s, Camera cam) {
        try {
            GameDirs.ensure();
            Path d = prepareSlot(s);
            writeSnapshot(d, snapshot(s, cam, s.saveName, s.createdAt));
            return true;
        } catch (IOException | RuntimeException e) {
            Log.error("Blad zapisu gry", e);
            return false;
        }
    }

    /** Zapis w tle: migawka powstaje TERAZ (w watku gry), zapis plikow w watku roboczym. */
    public static void saveAsync(Session s, Camera cam, java.util.function.Consumer<Boolean> done) {
        final Snapshot sn;
        final Path d;
        try {
            GameDirs.ensure();
            d = prepareSlot(s);
            sn = snapshot(s, cam, s.saveName, s.createdAt);
        } catch (IOException | RuntimeException e) {
            Log.error("Blad przygotowania zapisu", e);
            if (done != null) done.accept(false);
            return;
        }
        Thread t = new Thread(() -> {
            boolean ok = true;
            try { writeSnapshot(d, sn); } catch (IOException | RuntimeException e) { Log.error("Blad zapisu gry (tlo)", e); ok = false; }
            if (done != null) done.accept(ok);
        }, "summit-save");
        t.setDaemon(false);
        t.start();
    }

    private static Path prepareSlot(Session s) throws IOException {
        if (s.saveId == null || s.saveId.isEmpty()) {
            s.saveId = SaveStore.freshId();
            if (s.saveName == null || s.saveName.isEmpty()) s.saveName = defaultName(s.saveId);
            s.createdAt = SaveStore.timestamp();
        }
        if (s.createdAt == null) s.createdAt = SaveStore.timestamp();
        if (s.saveName == null || s.saveName.isEmpty()) s.saveName = defaultName(s.saveId);
        Path d = SaveStore.dir(s.saveId);
        Files.createDirectories(d);
        return d;
    }

    private static String defaultName(String id) {
        String n = id.replaceAll("\\D+", "");
        try { return "Wyprawa " + Integer.parseInt(n); } catch (NumberFormatException e) { return "Wyprawa"; }
    }

    private static synchronized void writeSnapshot(Path d, Snapshot sn) throws IOException {
        byte[] png = null;
        if (sn.thumbnail != null) {
            try { png = game.save.Thumbnail.encodePng(sn.thumbnail); }
            catch (IOException | RuntimeException e) { Log.warn("Miniatura zapisu pominieta: " + e.getMessage()); }
        }
        SaveStore.write(d, sn.docs, sn.meta, png);
    }

    // ------------------------------------------------------------ odczyt

    /** Czy istnieje jakikolwiek zapis (do aktywacji przycisku "Wczytaj"). */
    public static boolean exists() { return !SaveStore.list().isEmpty(); }

    /** Najnowszy zapis, ktory da sie wczytac (albo null). */
    public static SaveStore.Info latest() {
        for (SaveStore.Info i : SaveStore.list()) if (i.status != SaveStore.Status.CORRUPT) return i;
        return null;
    }

    /** Krotki opis zapisu do menu, np. "5 120 m | 1h 05m | 2026-12-04 18:30". */
    public static String describe(SaveStore.Info i) {
        if (i == null) return null;
        int t = Math.round(i.playTime);
        String time = t >= 3600 ? (t / 3600) + "h " + String.format("%02d", (t / 60) % 60) + "m" : (t / 60) + "m " + String.format("%02d", t % 60) + "s";
        String s = i.altitude + " m n.p.m.  |  " + time + "  |  " + i.savedAt;
        if (i.status == SaveStore.Status.CORRUPT) return "Uszkodzony zapis";
        if (i.worldGen != Version.WORLD_GEN) s += "  |  STARA WERSJA ŚWIATA (" + i.gameVersion + ")";
        if (i.status == SaveStore.Status.RECOVERED) s += "  |  z kopii zapasowej";
        return s;
    }

    public static String describe() { return describe(latest()); }

    /** Wczytuje zapis o danym id albo zwraca null (powod w {@link #consumeError()}). */
    public static Session load(Settings settings, String id) {
        lastWarnings.clear();
        if (id == null) { lastError = "Brak zapisu."; return null; }
        Path d = SaveStore.dir(id);
        SaveStore.Loaded l = SaveStore.read(d);
        if (l.status == SaveStore.Status.CORRUPT) {
            lastError = "Zapis jest uszkodzony i nie ma dobrej kopii zapasowej (" + String.join("; ", l.problems) + ").";
            Log.warn(lastError);
            return null;
        }
        lastWarnings.addAll(l.problems);
        Json.Obj meta = l.meta;
        int fmt = meta.integer("saveFormat", 0);
        if (fmt > Version.SAVE_FORMAT) {
            lastError = "Zapis pochodzi z nowszej wersji gry (format " + fmt + ", obslugiwany " + Version.SAVE_FORMAT + ").";
            return null;
        }
        int gen = meta.integer("worldGen", -1);
        if (gen != Version.WORLD_GEN) {
            lastError = "Zapis z wersji " + meta.str("gameVersion", "?") + " ma inny teren (generator " + gen + ", obecny " + Version.WORLD_GEN
                    + "). Wczytanie pominięte - zacznij nową grę.";
            Log.warn("Odmowa wczytania zapisu: " + lastError);
            return null;
        }
        // brakujace mody: zapis i tak sie wczyta, a ich przedmioty zostana jako "nieznane" (dane nie gina)
        Json.Obj modsDoc = l.docs.getOrDefault("mods.json", new Json.Obj(null));
        for (Object o : modsDoc.list("requiredMods")) {
            String mid = new Json.Obj(o).str("id", null);
            if (mid != null && !modLoaded.test(mid)) lastWarnings.add("Brakuje moda \"" + mid + "\" - jego przedmioty zostaną zachowane, ale nieaktywne.");
        }
        try {
            Json.Obj world = l.docs.get("world.json"), player = l.docs.get("player.json");
            if (world == null || player == null) throw new IllegalStateException("brak world.json lub player.json");
            long seed = Long.parseLong(world.str("seed", meta.str("seed", "")));
            Json.Obj pos = player.obj("position");
            float x = pos.flt("x", Float.NaN), z = pos.flt("z", Float.NaN);
            if (Float.isNaN(x) || Float.isNaN(z)) throw new IllegalStateException("zla pozycja gracza");
            Session s = new Session(seed, settings, x, z);
            s.saveId = id;
            s.saveName = meta.str("name", id);
            s.createdAt = meta.str("createdAt", null);
            Json.Obj cam = player.obj("camera");
            s.startYaw = cam.flt("yaw", 0f);
            s.startPitch = cam.flt("pitch", 0f);
            s.playTime = world.flt("playTimeSec", 0f);
            Json.Obj v = player.obj("vitals"), ac = player.obj("acclimatization");
            s.vitals.load(v.flt("stamina", 100f), v.flt("oxygen", 95f), v.flt("bodyTemp", 36.6f), v.flt("hydration", 100f),
                    v.flt("calories", 2400f), ac.flt("level", 0f), v.integer("waterSips", 5), v.integer("foodBars", 3), v.flt("arms", 100f));
            s.vitals.loadSickness(ac.flt("altitudeM", Vitals.ACCLIM_BASE_M), ac.flt("ams", 0f));
            Json.Obj lc = world.obj("lastCamp");
            s.lastCampX = lc.flt("x", s.baseX);
            s.lastCampZ = lc.flt("z", s.baseZ);
            Json.Obj w = world.obj("weather");
            Weather.Type type;
            try { type = Weather.Type.valueOf(w.str("type", "CLEAR")); } catch (IllegalArgumentException e) { type = Weather.Type.CLEAR; }
            s.weather.load(type, w.flt("timeLeft", 120f), w.flt("windFromDeg", 300f));
            Json.Obj inv = l.docs.get("inventory.json"), eq = l.docs.get("equipment.json"), camps = l.docs.get("camps.json");
            if (inv == null || eq == null) s.exp.startKit();
            else lastWarnings.addAll(s.exp.loadItems(inv, eq));
            if (camps != null) s.exp.loadCamps(camps, s.world);
            s.dropped.attach(s.world);
            Json.Obj dr = l.docs.get("dropped_items.json");
            if (dr != null) lastWarnings.addAll(s.dropped.fromJson(dr));
            for (String warn : lastWarnings) Log.warn("Zapis " + id + ": " + warn);
            return s;
        } catch (RuntimeException e) {
            lastError = "Uszkodzony zapis (" + e.getMessage() + ").";
            Log.warn("Uszkodzony zapis " + id + ": " + e);
            return null;
        }
    }

    /** Wczytuje najnowszy zapis. */
    public static Session load(Settings settings) {
        SaveStore.Info i = latest();
        return load(settings, i == null ? null : i.id);
    }

    /** Sprawdza w tle, ze rejestr przedmiotow zna przedmiot (do testow). */
    static boolean known(String id) { return ItemRegistry.get(id) != null; }
}
