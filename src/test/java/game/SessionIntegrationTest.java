package game;

import game.items.ItemRegistry;
import game.items.ItemSource;
import game.items.ItemType;
import game.modding.Bootstrap;
import game.save.SaveStore;
import game.util.GameDirs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/** Testy integracyjne bez OpenGL: prawdziwa sesja (swiat, gracz, wyprawa), zapis JSON, migracja 0.3.1, przedmioty w swiecie. */
public class SessionIntegrationTest {
    private Path root;
    private final Settings settings = new Settings();

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); Bootstrap.init(false); }
    @AfterEach void tearDown() {
        try { game.util.SafeFiles.deleteRecursive(root.resolve("mods")); } catch (IOException ignored) { }
        Bootstrap.init(false);
        ItemRegistry.reload(List.of());
        TestSupport.cleanup(root);
    }

    private static Weather calm(long seed) { Weather w = new Weather(seed); w.load(Weather.Type.CLEAR, 99999f, 300f); return w; }

    @Test void fullSaveLoadRoundTrip() {
        long seed = 9_007_199_254_740_993L;                    // seed powyzej 2^53 - musi przezyc zapis jako tekst
        Session s = new Session(seed, settings, Float.NaN, Float.NaN);
        Expedition ex = s.exp;
        ex.pack.add(ItemType.ICE_SCREW, 3, 0f);
        ex.worn[ItemType.Slot.AXE.ordinal()].durability = 41f;
        ex.depotAt("ebc").takeOne(0);
        s.vitals.loadSickness(4300f, 37f);
        s.lastCampX = 123f; s.lastCampZ = -456f;
        s.playTime = 3725f;
        Weather w = s.weather; w.load(Weather.Type.SNOW, 77f, 210f);
        String pack = ex.pack.encode(), ebc = ex.depotAt("ebc").encode();
        s.dropped.drop(new Stack(ItemType.OXYGEN_BOTTLE, 1, 33f), s.player.getX() + 5f, s.player.getZ() + 5f);
        assertTrue(SaveGame.save(s, new Camera()));
        assertNotNull(s.saveId);

        Session l = SaveGame.load(settings, s.saveId);
        assertNotNull(l, SaveGame.consumeError());
        assertEquals(seed, l.seed);
        assertEquals(pack, l.exp.pack.encode());
        assertEquals(ebc, l.exp.depotAt("ebc").encode());
        assertEquals(41f, l.exp.worn[ItemType.Slot.AXE.ordinal()].durability, 1e-4f);
        assertEquals(4300f, l.vitals.getAcclimAlt(), 0.1f);
        assertEquals(37f, l.vitals.getAms(), 0.1f);
        assertEquals(123f, l.lastCampX, 0f);
        assertEquals(3725f, l.playTime, 0f);
        assertEquals(Weather.Type.SNOW, l.weather.getType());
        assertEquals(1, l.dropped.size());
        assertEquals(33f, l.dropped.all().get(0).stack.charge, 1e-4f);
        assertEquals(1, l.world.dynamicStructures().size());       // znacznik przedmiotu w swiecie
        assertEquals(s.player.getX(), l.player.getX(), 1e-3f);
    }

    @Test void saveWritesAllDocumentsWithSameGeneration() throws IOException {
        Session s = new Session(42, settings, Float.NaN, Float.NaN);
        assertTrue(SaveGame.save(s, null));
        assertTrue(SaveGame.save(s, null));
        Path d = SaveStore.dir(s.saveId);
        for (String f : new String[]{"metadata.json", "world.json", "player.json", "inventory.json", "equipment.json", "camps.json", "dropped_items.json", "mods.json"})
            assertTrue(Files.isRegularFile(d.resolve(f)), f);
        assertFalse(Files.exists(d.resolve(".staging")));
        SaveStore.Loaded l = SaveStore.read(d);
        assertEquals(SaveStore.Status.OK, l.status);
        for (game.util.Json.Obj o : l.docs.values()) assertEquals(2, o.integer("generation", -1));
        assertFalse(new String(Files.readAllBytes(d.resolve("world.json"))).contains("chunk"));   // teren nie jest zapisywany
    }

    @Test void multipleIndependentSaves() {
        Session a = new Session(1, settings, Float.NaN, Float.NaN), b = new Session(2, settings, Float.NaN, Float.NaN);
        a.saveName = "Alfa"; b.saveName = "Beta";
        a.exp.pack.add(ItemType.ICE_SCREW, 4, 0f);
        assertTrue(SaveGame.save(a, null));
        assertTrue(SaveGame.save(b, null));
        assertNotEquals(a.saveId, b.saveId);
        assertEquals(2, SaveStore.list().size());
        assertEquals(1L, SaveGame.load(settings, a.saveId).seed);
        assertEquals(2L, SaveGame.load(settings, b.saveId).seed);
        assertTrue(SaveStore.rename(a.saveId, "Alfa 2"));
        assertEquals("Alfa 2", SaveGame.load(settings, a.saveId).saveName);
    }

    @Test void saveWithModItemsSurvivesMissingMod() {
        TestSupport.write(GameDirs.mods().resolve("tm/mod.json"), "{\"id\":\"tm\",\"modFormat\":1,\"version\":\"1\"}");
        TestSupport.write(GameDirs.mods().resolve("tm/data/items/coat.json"), "{\"schemaVersion\":1,\"id\":\"tm:coat\",\"category\":\"clothes\",\"weight\":1,\"maxDurability\":100,\"equipmentSlot\":\"jacket\",\"properties\":{\"insulation\":0.5}}");
        TestSupport.write(GameDirs.mods().resolve("tm/data/items/nut.json"), "{\"schemaVersion\":1,\"id\":\"tm:nut\",\"category\":\"food\",\"weight\":0.1,\"maxStack\":10,\"use\":\"eat\"}");
        Bootstrap.init(false);
        Session s = new Session(5, settings, Float.NaN, Float.NaN);
        s.exp.pack.add(ItemRegistry.get("tm:nut"), 4, 0f);
        s.exp.pack.add(ItemRegistry.get("tm:coat"), 1, 100f);
        assertTrue(SaveGame.save(s, null));

        game.modding.ModManager.setEnabled("tm", false);
        Bootstrap.apply();
        Session l = SaveGame.load(settings, s.saveId);                  // mod wylaczony - zapis nadal sie wczytuje
        assertNotNull(l);
        assertEquals(4, l.exp.pack.count(ItemRegistry.getOrMissing("tm:nut")));
        assertTrue(l.exp.pack.count(ItemRegistry.getOrMissing("tm:nut")) == 4 && ItemRegistry.getOrMissing("tm:nut").isMissing());
        assertFalse(SaveGame.consumeWarnings().isEmpty());              // ostrzezenie o brakujacym modzie
        assertTrue(SaveGame.save(l, null));                              // zapis bez moda NIE kasuje danych...
        game.modding.ModManager.setEnabled("tm", true);
        Bootstrap.apply();
        Session again = SaveGame.load(settings, s.saveId);
        assertEquals(4, again.exp.pack.count(ItemRegistry.get("tm:nut")));
        assertTrue(again.exp.pack.count(ItemRegistry.get("tm:coat")) == 1);
        assertTrue(ItemRegistry.get("tm:nut").isDefined());
    }

    @Test void modItemWithInsulationReallyAffectsGameplay() {
        ItemSource src = new ItemSource("tm", "test");
        src.files.put("c.json", "{\"schemaVersion\":1,\"id\":\"tm:parka\",\"category\":\"clothes\",\"weight\":1,\"maxDurability\":100,\"equipmentSlot\":\"jacket\",\"properties\":{\"insulation\":0.9}}");
        src.files.put("a.json", "{\"schemaVersion\":1,\"id\":\"tm:axe2\",\"category\":\"climb\",\"weight\":1,\"maxDurability\":100,\"equipmentSlot\":\"axe\",\"properties\":{\"iceAxe\":true,\"brakingMultiplier\":1.5}}");
        ItemRegistry.reload(List.of(src));
        Session s = new Session(42, settings, Float.NaN, Float.NaN);
        Weather w = calm(42);
        s.exp.update(0.02f, s, w);
        float base = s.exp.gear().insulation, arrest = s.exp.gear().arrestMul();
        s.exp.pack.add(ItemRegistry.get("tm:parka"), 1, 100f);
        s.exp.pack.add(ItemRegistry.get("tm:axe2"), 1, 100f);
        for (int i = 0; i < s.exp.pack.size(); i++) if (s.exp.pack.get(i) != null && s.exp.pack.get(i).type.source.equals("tm")) s.exp.equip(i);
        for (int i = 0; i < s.exp.pack.size(); i++) if (s.exp.pack.get(i) != null && s.exp.pack.get(i).type.source.equals("tm")) s.exp.equip(i);
        s.exp.update(0.02f, s, w);
        assertTrue(s.exp.gear().insulation > base + 0.5f, "izolacja " + base + " -> " + s.exp.gear().insulation);
        assertTrue(s.exp.gear().arrestMul() > arrest * 1.4f, "hamowanie " + arrest + " -> " + s.exp.gear().arrestMul());
        assertTrue(s.exp.gear().coldMul() < 1f);
    }

    @Test void droppedItemsPersistPickupAndRespectCap() {
        Session s = new Session(42, settings, Float.NaN, Float.NaN);
        float px = s.player.getX(), pz = s.player.getZ();
        // start jest w Lukli (wioska = depozyt) - wymus teren: przesun gracza daleko od obozu
        Session far = new Session(42, settings, px + 400f, pz + 400f);
        far.exp.drop(firstIndex(far.exp.pack, ItemType.TENT), far);
        assertEquals(1, far.dropped.size());
        assertEquals(0, far.exp.pack.count(ItemType.TENT));
        // nie znika po "opuszczeniu chunka": dane sa niezalezne od siatki, zapis i wczytanie zachowuja
        far.world.markAllDirty();
        assertTrue(SaveGame.save(far, null));
        Session back = SaveGame.load(settings, far.saveId);
        assertEquals(1, back.dropped.size());
        // podniesienie: wszystko albo nic
        back.player.teleport(back.world, back.dropped.all().get(0).x, back.dropped.all().get(0).z);
        assertTrue(back.exp.pickupNearby(back));
        assertEquals(1, back.exp.pack.count(ItemType.TENT));
        assertEquals(0, back.dropped.size());
        assertEquals(0, back.world.dynamicStructures().size());
        // limit liczby przedmiotow
        for (int i = 0; i < DroppedItems.MAX_ITEMS; i++) assertTrue(back.dropped.drop(new Stack(ItemType.CHOCOLATE, 1, 0f), i, 0));
        assertFalse(back.dropped.drop(new Stack(ItemType.CHOCOLATE, 1, 0f), 0, 0));
        int tentsBefore = back.exp.pack.count(ItemType.CHOCOLATE);
        back.exp.drop(firstIndex(back.exp.pack, ItemType.CHOCOLATE), back);       // limit: przedmiot zostaje w plecaku
        assertEquals(tentsBefore, back.exp.pack.count(ItemType.CHOCOLATE));
    }

    private static int firstIndex(Inventory inv, ItemType t) {
        for (int i = 0; i < inv.size(); i++) if (inv.get(i) != null && inv.get(i).type == t) return i;
        return -1;
    }

    @Test void pickupIntoFullPackKeepsItemOnGround() {
        Session s = new Session(42, settings, 400f, 400f);
        Inventory p = s.exp.pack;
        for (int i = 0; i < p.size(); i++) p.set(i, null);
        s.dropped.drop(new Stack(ItemType.HELMET, 1, 100f), s.player.getX(), s.player.getZ());
        s.exp.pack.setCapacityKg(0.1f);
        assertFalse(s.exp.pickupNearby(s));
        assertEquals(1, s.dropped.size());
        assertEquals(0, p.all().size());
    }

    // ---------------------------------------------------------------- migracja 0.3.1

    private Path legacyFile(String extra, int worldGen) throws IOException {
        Path f = GameDirs.saves().resolve("slot1.properties");
        Files.createDirectories(f.getParent());
        Properties p = new Properties();
        p.setProperty("version", "3"); p.setProperty("worldGen", String.valueOf(worldGen)); p.setProperty("gameVersion", "0.3.1");
        p.setProperty("seed", "-777"); p.setProperty("x", "50"); p.setProperty("z", "60"); p.setProperty("yaw", "10"); p.setProperty("pitch", "-5");
        p.setProperty("playTime", "1234"); p.setProperty("stamina", "88"); p.setProperty("oxygen", "90"); p.setProperty("bodyTemp", "36.1");
        p.setProperty("hydration", "70"); p.setProperty("calories", "1800"); p.setProperty("acclimatization", "0.2"); p.setProperty("waterSips", "4"); p.setProperty("foodBars", "2");
        p.setProperty("weather", "CLEAR"); p.setProperty("weatherLeft", "100"); p.setProperty("windFrom", "280");
        p.setProperty("exp.pack", "0:ICE_SCREW:7:0.0;1:ENERGY_BAR:3:0.0;2:WATER_BOTTLE:1:2.0;3:ROPE:1:45.5;4:NIEZNANY_PRZEDMIOT:1:0.0");
        p.setProperty("exp.worn", "ICE_AXE:63.0;PACK_LARGE:100.0;DOWN_JACKET:80.0");
        p.setProperty("exp.quick", "WATER_BOTTLE,ENERGY_BAR,-,-,-");
        p.setProperty("exp.o2on", "false"); p.setProperty("exp.o2flow", "4");
        p.setProperty("exp.depots", "1"); p.setProperty("exp.depot.0.key", "ebc"); p.setProperty("exp.depot.0.inv", "0:OXYGEN_BOTTLE:1:55.0");
        p.setProperty("exp.tents", "0"); p.setProperty("exp.lines", "0");
        if (extra != null) p.setProperty("extra", extra);
        try (OutputStream os = Files.newOutputStream(f)) { p.store(os, "0.3.1"); }
        return f;
    }

    @Test void imports031SaveAndKeepsOriginal() throws IOException {
        Path f = legacyFile(null, Version.WORLD_GEN);
        Session s = LegacySave.importFile(f, settings);
        assertNotNull(s, LegacySave.consumeError());
        assertEquals(-777L, s.seed);
        assertEquals(63f, s.exp.worn[ItemType.Slot.AXE.ordinal()].durability, 1e-4f);      // stary "ladunek" sprzetu = wytrzymalosc
        assertSame(ItemType.PACK_LARGE, s.exp.worn[ItemType.Slot.BACKPACK.ordinal()].type);
        assertEquals(7, s.exp.pack.count(ItemType.ICE_SCREW));
        assertEquals(45.5f, s.exp.pack.find(ItemType.ROPE, -1f).charge, 1e-4f);
        assertEquals(4, s.exp.o2Flow);
        assertSame(ItemType.WATER_BOTTLE, s.exp.quick[0]);
        assertEquals(1, s.exp.depotAt("ebc").count(ItemType.OXYGEN_BOTTLE));
        assertEquals(55f, s.exp.depotAt("ebc").find(ItemType.OXYGEN_BOTTLE, -1f).charge, 1e-4f);
        assertTrue(ItemRegistry.getOrMissing("summit:nieznany_przedmiot").isMissing());      // nieznany przedmiot nie zostal skasowany
        assertEquals(1, s.exp.pack.count(ItemRegistry.getOrMissing("summit:nieznany_przedmiot")));
        assertEquals(88f, s.vitals.getStamina(), 1e-3f);
        // oryginal zachowany: kopia w backups + plik .imported
        assertTrue(Files.exists(SaveStore.dir(s.saveId).resolve("backups/slot1.properties.0.3.1")));
        assertTrue(Files.exists(GameDirs.saves().resolve("slot1.properties.imported")));
        assertFalse(Files.exists(f));
        // nowy zapis da sie wczytac w formacie JSON
        Session again = SaveGame.load(settings, s.saveId);
        assertNotNull(again);
        assertEquals(s.exp.pack.encode(), again.exp.pack.encode());
        // 'zapis Properties' nie jest listowany jako zapis JSON
        assertEquals(1, SaveStore.list().size());
    }

    @Test void refusesToImportSaveWithDifferentGeneratorAndLeavesItUntouched() throws IOException {
        Path f = legacyFile(null, 2);
        assertNull(LegacySave.importFile(f, settings));
        assertNotNull(LegacySave.consumeError());
        assertTrue(Files.exists(f));
        assertTrue(LegacySave.describe(f).contains("nie do wczytania"));
        assertTrue(SaveStore.list().isEmpty());
    }

    @Test void newFormatSaveWithOtherGeneratorIsRefused() throws IOException {
        Session s = new Session(42, settings, Float.NaN, Float.NaN);
        assertTrue(SaveGame.save(s, null));
        Path meta = SaveStore.dir(s.saveId).resolve("metadata.json");
        String t = new String(Files.readAllBytes(meta), java.nio.charset.StandardCharsets.UTF_8).replace("\"worldGen\": " + Version.WORLD_GEN, "\"worldGen\": 99");
        Files.write(meta, t.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNull(SaveGame.load(settings, s.saveId));
        assertNotNull(SaveGame.consumeError());
    }

    @Test void corruptNewSaveRecoversFromBackup() throws IOException {
        Session s = new Session(42, settings, Float.NaN, Float.NaN);
        assertTrue(SaveGame.save(s, null));
        s.exp.pack.add(ItemType.ICE_SCREW, 2, 0f);
        assertTrue(SaveGame.save(s, null));
        Files.write(SaveStore.dir(s.saveId).resolve("inventory.json"), "{rozwalony".getBytes());
        Session l = SaveGame.load(settings, s.saveId);
        assertNotNull(l);                                           // odzyskane z kopii zapasowej (poprzednia generacja)
        assertFalse(SaveGame.consumeWarnings().isEmpty());
    }

    // ---------------------------------------------------------------- determinizm generatora

    @Test void generatorIsDeterministicAndUnchanged() {
        WorldGenerator a = new WorldGenerator(42), b = new WorldGenerator(42), c = new WorldGenerator(43);
        boolean diff = false;
        for (int i = 0; i < 50; i++) {
            float x = i * 37.3f - 600f, z = i * 11.9f + 100f;
            assertEquals(a.heightAt(x, z), b.heightAt(x, z), 0f);
            assertEquals(a.groundHeight(x, z), b.groundHeight(x, z), 0f);
            if (a.heightAt(x, z) != c.heightAt(x, z)) diff = true;
        }
        assertTrue(diff);
        assertEquals(3, Version.WORLD_GEN);                           // generator nie byl zmieniany w 0.3.2
    }
}
