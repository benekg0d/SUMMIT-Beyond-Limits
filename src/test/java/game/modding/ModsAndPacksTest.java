package game.modding;

import game.TestSupport;
import game.items.ItemRegistry;
import game.items.ItemType;
import game.resources.ResourceManager;
import game.util.Diagnostic;
import game.util.GameDirs;
import game.util.ResourceId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ModsAndPacksTest {
    private Path root;

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); }
    @AfterEach void tearDown() {
        try {
            for (String d : new String[]{"mods", "resourcepacks", "data", "config"}) game.util.SafeFiles.deleteRecursive(root.resolve(d));
        } catch (IOException ignored) { }
        GameDirs.ensure();
        Bootstrap.init(false);                 // pusty katalog danych = tylko zasoby bazowe
        TestSupport.cleanup(root);
    }

    private void mod(String id, String manifestExtra, String... itemJson) {
        Path d = GameDirs.mods().resolve(id);
        TestSupport.write(d.resolve("mod.json"), "{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"version\":\"1.0.0\",\"modFormat\":1" + manifestExtra + "}");
        for (int i = 0; i < itemJson.length; i++) TestSupport.write(d.resolve("data/items/i" + i + ".json"), itemJson[i]);
    }

    private static String item(String ns, String name) { return "{\"schemaVersion\":1,\"id\":\"" + ns + ":" + name + "\",\"weight\":0.5,\"category\":\"tools\"}"; }

    @Test void validModRegistersItemsWithoutJavaCode() {
        mod("testmod", "", item("testmod", "gadget"));
        Bootstrap.init(false);
        ItemType t = ItemRegistry.get("testmod:gadget");
        assertNotNull(t);
        assertEquals("testmod", t.source);
        assertTrue(ModManager.isLoaded("testmod"));
    }

    @Test void itemWithForeignNamespaceIsRejectedButModStillLoads() {
        mod("modb", "", item("modb", "ok"), item("summit", "ice_axe"), item("other", "x"));
        Bootstrap.init(false);
        assertNotNull(ItemRegistry.get("modb:ok"));
        assertNull(ItemRegistry.get("other:x"));
        assertEquals("summit", ItemRegistry.get("summit:ice_axe").source);          // przedmiotu bazowego nie da sie nadpisac
        assertEquals(0.6f, ItemRegistry.get("summit:ice_axe").weight, 1e-6f);
    }

    @Test void brokenModManifestsDoNotCrash() {
        TestSupport.write(GameDirs.mods().resolve("zepsuty/mod.json"), "{ nie json");
        TestSupport.write(GameDirs.mods().resolve("zlyformat/mod.json"), "{\"id\":\"zlyformat\",\"modFormat\":99}");
        TestSupport.write(GameDirs.mods().resolve("zleid/mod.json"), "{\"id\":\"../../zle\",\"modFormat\":1}");
        TestSupport.write(GameDirs.mods().resolve("summit/mod.json"), "{\"id\":\"summit\",\"modFormat\":1}");
        mod("dobry", "", item("dobry", "a"));
        Bootstrap.init(false);
        assertNotNull(ItemRegistry.get("dobry:a"));
        int errors = 0;
        for (ModInfo m : ModManager.mods()) if (m.state == ModInfo.State.ERROR) errors++;
        assertEquals(4, errors);
    }

    @Test void missingDependencyDisablesDependentMod() {
        mod("needs", ",\"dependencies\":[{\"id\":\"absent\"}]", item("needs", "a"));
        Bootstrap.init(false);
        assertNull(ItemRegistry.get("needs:a"));
        assertTrue(ModManager.mods().get(0).reason.contains("absent"));
    }

    @Test void dependenciesLoadBeforeDependents() {
        mod("zeta", "", item("zeta", "z"));
        mod("alfa", ",\"dependencies\":[{\"id\":\"zeta\",\"minVersion\":\"0.5\"}]", item("alfa", "a"));
        Bootstrap.init(false);
        List<ModInfo> mods = ModManager.mods();
        assertEquals("zeta", mods.get(0).id);
        assertEquals("alfa", mods.get(1).id);
        assertNotNull(ItemRegistry.get("alfa:a"));
    }

    @Test void dependencyVersionTooLowIsRejected() {
        mod("base1", "", item("base1", "z"));
        mod("child", ",\"dependencies\":[{\"id\":\"base1\",\"minVersion\":\"2.0\"}]", item("child", "a"));
        Bootstrap.init(false);
        assertNull(ItemRegistry.get("child:a"));
    }

    @Test void cyclicDependenciesAreDetected() {
        mod("cyca", ",\"dependencies\":[{\"id\":\"cycb\"}]", item("cyca", "a"));
        mod("cycb", ",\"dependencies\":[{\"id\":\"cyca\"}]", item("cycb", "b"));
        Bootstrap.init(false);
        for (ModInfo m : ModManager.mods()) assertEquals(ModInfo.State.ERROR, m.state);
    }

    @Test void incompatibleGameVersionAndConflictsAreReported() {
        mod("oldmod", ",\"supportedGameVersions\":[\"0.2.*\"]", item("oldmod", "a"));
        mod("friend", "", item("friend", "a"));
        mod("foe", ",\"conflicts\":[\"friend\"]", item("foe", "a"));
        Bootstrap.init(false);
        assertNull(ItemRegistry.get("oldmod:a"));
        assertNotNull(ItemRegistry.get("friend:a"));
        assertNull(ItemRegistry.get("foe:a"));
    }

    @Test void safeModeLoadsNoMods() {
        mod("m1", "", item("m1", "a"));
        Bootstrap.init(true);
        assertNull(ItemRegistry.get("m1:a"));
        assertEquals(25, ItemRegistry.all().size());
        assertEquals(ModInfo.State.SAFE_MODE, ModManager.mods().get(0).state);
        assertTrue(ModManager.safeMode());
    }

    @Test void disablingAModRemovesItsItemsButKeepsHandleAsMissing() {
        mod("toggle", "", item("toggle", "a"));
        Bootstrap.init(false);
        ItemType t = ItemRegistry.get("toggle:a");
        assertNotNull(t);
        ModManager.setEnabled("toggle", false);
        Bootstrap.apply();
        assertNull(ItemRegistry.get("toggle:a"));
        assertTrue(t.isMissing());
        ModManager.setEnabled("toggle", true);
        Bootstrap.apply();
        assertTrue(t.isDefined());                          // ten sam uchwyt wraca do zycia
    }

    @Test void userDataItemsUseUserNamespace() {
        TestSupport.write(GameDirs.data().resolve("items/moj.json"), item("user", "moj"));
        TestSupport.write(GameDirs.data().resolve("items/zly.json"), item("summit", "oszust"));
        Bootstrap.init(false);
        assertNotNull(ItemRegistry.get("user:moj"));
        assertNull(ItemRegistry.get("summit:oszust"));
    }

    @Test void modLocalizationProvidesNames() {
        mod("lmod", "", item("lmod", "a"));
        TestSupport.write(GameDirs.mods().resolve("lmod/localization/pl.properties"), "item.lmod.a.name=Rzecz testowa\n");
        game.Lang.load("pl");
        Bootstrap.init(false);
        assertEquals("Rzecz testowa", ItemRegistry.get("lmod:a").nameText());
    }

    @Test void modAssetsResolveOnlyForOwnNamespace() throws IOException {
        mod("amod", "", item("amod", "a"));
        TestSupport.write(GameDirs.mods().resolve("amod/assets/textures/items/a.txt"), "hello");
        Bootstrap.init(false);
        assertNotNull(ResourceManager.load(ResourceId.parse("amod:textures/items/a.txt")));
        assertNull(ResourceManager.load(ResourceId.parse("summit:textures/items/a.txt")));
        assertEquals("mod:amod", ResourceManager.sourceOf(ResourceId.parse("amod:textures/items/a.txt")));
    }

    // ---------------------------------------------------------------- paczki zasobow

    private void pack(String dir, int format, String file, String content) {
        Path d = GameDirs.resourcePacks().resolve(dir);
        TestSupport.write(d.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"" + dir + "\",\"packFormat\":" + format + "}");
        TestSupport.write(d.resolve("assets/summit/" + file), content);
    }

    @Test void packOverridesBaseAssetAndPriorityIsRespected() {
        ResourceId id = ResourceId.parse("summit:textures/items/ice_axe.png");
        assertEquals("base", ResourceManager.sourceOf(id));
        pack("packA", 1, "textures/items/ice_axe.png", "A");
        pack("packB", 1, "textures/items/ice_axe.png", "B");
        ResourcePacks.scan();
        ResourcePacks.setEnabled("packA", true);
        ResourcePacks.setEnabled("packB", true);
        ResourcePacks.move("packB", -5);                                   // B na gore
        Bootstrap.apply();
        assertEquals("B", new String(ResourceManager.load(id)));
        ResourcePacks.move("packB", 1);
        Bootstrap.apply();
        assertEquals("A", new String(ResourceManager.load(id)));
        ResourcePacks.setEnabled("packA", false);
        ResourcePacks.setEnabled("packB", false);
        Bootstrap.apply();
        assertEquals("base", ResourceManager.sourceOf(id));
    }

    @Test void packCannotChangeGameplayData() {
        float before = ItemType.ICE_AXE.weight;
        Path d = GameDirs.resourcePacks().resolve("cheat");
        TestSupport.write(d.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"cheat\",\"packFormat\":1}");
        TestSupport.write(d.resolve("data/summit/items/ice_axe.json"), "{\"schemaVersion\":1,\"id\":\"summit:ice_axe\",\"weight\":0}");
        TestSupport.write(d.resolve("assets/summit/data/items/ice_axe.json"), "{\"schemaVersion\":1,\"id\":\"summit:ice_axe\",\"weight\":0}");
        ResourcePacks.scan();
        ResourcePacks.setEnabled("cheat", true);
        Bootstrap.apply();
        assertEquals(before, ItemType.ICE_AXE.weight, 0f);
        assertEquals(0.6f, ItemRegistry.get("summit:ice_axe").weight, 1e-6f);
    }

    @Test void invalidPacksAreListedButNotActivated() {
        pack("future", 99, "x.txt", "x");
        TestSupport.write(GameDirs.resourcePacks().resolve("nojson/dummy.txt"), "x");
        ResourcePacks.scan();
        for (ResourcePacks.Pack p : ResourcePacks.packs()) assertFalse(p.valid());
        ResourcePacks.setEnabled("future", true);
        assertTrue(ResourcePacks.activeNames().isEmpty());
    }

    @Test void oversizedAndTraversalResourcesAreRefused() throws IOException {
        Path d = GameDirs.resourcePacks().resolve("big");
        TestSupport.write(d.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"big\",\"packFormat\":1}");
        Files.createDirectories(d.resolve("assets/summit/textures"));
        Files.write(d.resolve("assets/summit/textures/huge.png"), new byte[(int) ResourceManager.MAX_TEXTURE_BYTES + 10]);
        ResourcePacks.scan();
        ResourcePacks.setEnabled("big", true);
        Bootstrap.apply();
        assertNull(ResourceManager.load(ResourceId.parse("summit:textures/huge.png")));      // za duzy plik: odrzucony, brak zasobu bazowego
        assertFalse(ResourceManager.problems().isEmpty());
        assertNull(ResourceId.parse("summit:../../config/settings.properties"));
    }

    @Test void imageDecodingEnforcesDimensionLimit() throws IOException {
        java.awt.image.BufferedImage ok = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(ok, "png", bo);
        assertEquals(8, ResourceManager.decodeImage(bo.toByteArray()).w);
        java.awt.image.BufferedImage big = new java.awt.image.BufferedImage(ResourceManager.MAX_TEXTURE_SIZE + 1, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        bo.reset();
        javax.imageio.ImageIO.write(big, "png", bo);
        assertThrows(IOException.class, () -> ResourceManager.decodeImage(bo.toByteArray()));
        assertThrows(IOException.class, () -> ResourceManager.decodeImage(new byte[]{1, 2, 3}));
        assertThrows(IOException.class, () -> ResourceManager.decodeImage(new byte[0]));
    }

    @Test void everyBaseItemIconExistsInBaseResources() {
        for (ItemType t : ItemRegistry.all()) {
            if (t.icon != null) assertNotNull(ResourceManager.load(t.icon), "ikona " + t.icon);
        }
        for (String n : new String[]{"stat_temp", "stat_stamina", "stat_hunger", "stat_oxygen", "stat_hydration", "stat_condition"}) {
            assertNotNull(ResourceManager.load(ResourceId.parse("summit:textures/ui/" + n + ".png")), n);
        }
    }

    // ---------------------------------------------------------------- 0.3.3: walidacja manifestow i zaleznosci

    private static ModInfo modInfo(String id) {
        for (ModInfo m : ModManager.mods()) if (m.id.equals(id)) return m;
        return null;
    }

    private static boolean hasIssue(List<Diagnostic> l, Diagnostic.Level level, String field, String reasonPart) {
        for (Diagnostic d : l) if (d.level == level && d.field.equals(field) && d.reason.contains(reasonPart)) return true;
        return false;
    }

    private void rawMod(String dir, String manifest) {
        TestSupport.write(GameDirs.mods().resolve(dir + "/mod.json"), manifest);
    }

    @Test void manifestTypeErrorsPutModInErrorWithField() {
        rawMod("tdeps", "{\"id\":\"tdeps\",\"modFormat\":1,\"dependencies\":\"other\"}");
        rawMod("tconf", "{\"id\":\"tconf\",\"modFormat\":1,\"conflicts\":[5]}");
        rawMod("tvers", "{\"id\":\"tvers\",\"modFormat\":1,\"supportedGameVersions\":\"0.3.*\"}");
        rawMod("tmin", "{\"id\":\"tmin\",\"modFormat\":1,\"dependencies\":[{\"id\":\"tdeps\",\"minVersion\":2}]}");
        rawMod("tfmt", "{\"id\":\"tfmt\",\"modFormat\":\"1\"}");
        Bootstrap.init(false);
        String[][] expect = {{"tdeps", "dependencies"}, {"tconf", "conflicts"}, {"tvers", "supportedGameVersions"}, {"tmin", "dependencies"}, {"tfmt", "modFormat"}};
        for (String[] e : expect) {
            ModInfo m = modInfo(e[0]);
            assertNotNull(m, e[0]);
            assertEquals(ModInfo.State.ERROR, m.state, e[0]);
            assertEquals(e[1], m.reasonField, e[0] + ": " + m.reason);
            assertTrue(hasIssue(m.issues, Diagnostic.Level.ERROR, e[1], ""), m.issues.toString());
            assertEquals("mods/" + e[0] + "/mod.json", m.issues.get(0).source);
        }
    }

    @Test void manifestSchemaVersionIsChecked() {
        rawMod("sv2", "{\"schemaVersion\":2,\"id\":\"sv2\",\"modFormat\":1}");
        rawMod("svnone", "{\"id\":\"svnone\",\"modFormat\":1,\"homepage\":\"x\"}");
        Bootstrap.init(false);
        assertEquals(ModInfo.State.ERROR, modInfo("sv2").state);
        assertTrue(modInfo("sv2").reason.contains("nieobslugiwana wersja schematu 2"), modInfo("sv2").reason);
        ModInfo ok = modInfo("svnone");
        assertEquals(ModInfo.State.LOADED, ok.state);                       // brak schemaVersion = ostrzezenie (zgodnosc z 0.3.2)
        assertTrue(hasIssue(ok.issues, Diagnostic.Level.WARNING, "schemaVersion", "brak pola"));
        assertTrue(hasIssue(ok.issues, Diagnostic.Level.WARNING, "homepage", "nieznane pole"));
    }

    @Test void missingDependencyPropagatesThroughChain() {
        mod("lvl1", ",\"dependencies\":[{\"id\":\"ghost\"}]", item("lvl1", "a"));
        mod("lvl2", ",\"dependencies\":[{\"id\":\"lvl1\"}]", item("lvl2", "a"));
        mod("lvl3", ",\"dependencies\":[{\"id\":\"lvl2\"}]", item("lvl3", "a"));
        Bootstrap.init(false);
        assertTrue(modInfo("lvl1").reason.contains("\"ghost\""));
        assertTrue(modInfo("lvl2").reason.contains("\"lvl1\" ma blad"), modInfo("lvl2").reason);
        assertTrue(modInfo("lvl3").reason.contains("\"lvl2\" ma blad"), modInfo("lvl3").reason);
        for (String id : new String[]{"lvl1", "lvl2", "lvl3"}) assertNull(ItemRegistry.get(id + ":a"), id);
        assertEquals(25, ItemRegistry.all().size());
    }

    @Test void dependentOfConflictedModIsAlsoDisabled() {
        mod("friend2", "", item("friend2", "a"));
        mod("foe2", ",\"conflicts\":[\"friend2\"]", item("foe2", "a"));
        mod("needsfoe", ",\"dependencies\":[{\"id\":\"foe2\"}]", item("needsfoe", "a"));
        Bootstrap.init(false);
        assertEquals(ModInfo.State.ERROR, modInfo("foe2").state);
        assertEquals(ModInfo.State.ERROR, modInfo("needsfoe").state);      // 0.3.2: ladowal sie bez swojej zaleznosci
        assertNull(ItemRegistry.get("needsfoe:a"));
        assertNotNull(ItemRegistry.get("friend2:a"));
    }

    @Test void mutualConflictsDisableBothRegardlessOfOrder() {
        mod("mutua", ",\"conflicts\":[\"mutub\"]", item("mutua", "a"));
        mod("mutub", ",\"conflicts\":[\"mutua\"]", item("mutub", "a"));
        Bootstrap.init(false);
        assertEquals(ModInfo.State.ERROR, modInfo("mutua").state);
        assertEquals(ModInfo.State.ERROR, modInfo("mutub").state);
    }

    @Test void cycleIsDescribedAndDependentsOfCycleAreDisabled() {
        mod("cyc1", ",\"dependencies\":[{\"id\":\"cyc2\"}]", item("cyc1", "a"));
        mod("cyc2", ",\"dependencies\":[{\"id\":\"cyc3\"}]", item("cyc2", "a"));
        mod("cyc3", ",\"dependencies\":[{\"id\":\"cyc1\"}]", item("cyc3", "a"));
        mod("oncyc", ",\"dependencies\":[{\"id\":\"cyc2\"}]", item("oncyc", "a"));
        mod("selfdep", ",\"dependencies\":[{\"id\":\"selfdep\"}]", item("selfdep", "a"));
        Bootstrap.init(false);
        assertEquals("cykliczna zaleznosc: cyc1 -> cyc2 -> cyc3 -> cyc1", modInfo("cyc1").reason);
        assertTrue(modInfo("oncyc").reason.contains("\"cyc2\" jest w cyklu"), modInfo("oncyc").reason);
        assertEquals(ModInfo.State.ERROR, modInfo("selfdep").state);
        assertTrue(modInfo("selfdep").reason.contains("samego siebie"));
        for (String id : new String[]{"cyc1", "cyc2", "cyc3", "oncyc", "selfdep"}) assertNull(ItemRegistry.get(id + ":a"), id);
    }

    @Test void duplicateModIdKeepsFirstAndReportsSecond() {
        mod("twin", "", item("twin", "a"));
        TestSupport.write(GameDirs.mods().resolve("twin_copy/mod.json"), "{\"id\":\"twin\",\"name\":\"twin\",\"version\":\"1.0.0\",\"modFormat\":1}");
        Bootstrap.init(false);
        int loaded = 0, errors = 0;
        for (ModInfo m : ModManager.mods()) if (m.id.equals("twin")) { if (m.active()) loaded++; if (m.state == ModInfo.State.ERROR) errors++; }
        assertEquals(1, loaded);
        assertEquals(1, errors);
        boolean dirWarning = false;
        for (Diagnostic d : ModManager.issues()) if (d.source.equals("mods/twin_copy/mod.json") && d.field.equals("id") && d.level == Diagnostic.Level.WARNING) dirWarning = true;
        assertTrue(dirWarning);
    }

    @Test void brokenModDoesNotStopOtherModsOrBaseData() {
        rawMod("crash", "{\"id\":\"crash\",\"modFormat\":1}");
        TestSupport.write(GameDirs.mods().resolve("crash/data/items/a.json"), "{\"schemaVersion\":1,\"id\":\"crash:a\",\"weight\":\"x\"}");
        TestSupport.write(GameDirs.mods().resolve("crash/data/items/b.json"), "{ uszkodzony");
        TestSupport.write(GameDirs.mods().resolve("crash/localization/pl.properties"), "item.crash.c.name=\\uZZZZ\n");
        TestSupport.write(GameDirs.mods().resolve("crash/data/items/c.json"), item("crash", "c"));
        mod("fine", "", item("fine", "a"));
        assertDoesNotThrow(() -> Bootstrap.init(false));
        assertNotNull(ItemRegistry.get("crash:c"));
        assertNotNull(ItemRegistry.get("fine:a"));
        assertNull(ItemRegistry.get("crash:a"));
        assertEquals(27, ItemRegistry.all().size());
        List<Diagnostic> all = Bootstrap.issues();
        assertTrue(hasIssue(all, Diagnostic.Level.ERROR, "weight", "oczekiwano liczby"), all.toString());
        assertTrue(hasIssue(all, Diagnostic.Level.ERROR, "", "niepoprawny JSON"), all.toString());
        assertTrue(hasIssue(modInfo("crash").loadIssues, Diagnostic.Level.WARNING, "", "uZZZZ") || hasIssue(modInfo("crash").loadIssues, Diagnostic.Level.WARNING, "", "Malformed"),
                modInfo("crash").loadIssues.toString());
        boolean menuLine = false;
        for (String line : Bootstrap.diagnostics()) if (line.startsWith("[ERROR] [ITEM_VALIDATION] mods/crash/data/items/a.json: weight:")) menuLine = true;
        assertTrue(menuLine, Bootstrap.diagnostics().toString());
    }

    // ---------------------------------------------------------------- 0.3.3: paczki zasobow

    private static ResourcePacks.Pack packInfo(String dir) {
        for (ResourcePacks.Pack p : ResourcePacks.packs()) if (p.dirName.equals(dir)) return p;
        return null;
    }

    @Test void symlinkedPackManifestOrAssetsAreRejected() throws IOException {
        Path outside = Files.createTempDirectory("summit-outside");
        try {
            TestSupport.write(outside.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"evil\",\"packFormat\":1}");
            Files.createDirectories(outside.resolve("assets/summit"));
            Path a = GameDirs.resourcePacks().resolve("linkjson"), b = GameDirs.resourcePacks().resolve("linkassets");
            Files.createDirectories(a.resolve("assets"));
            TestSupport.write(b.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"b\",\"packFormat\":1}");
            try {
                Files.createSymbolicLink(a.resolve("pack.json"), outside.resolve("pack.json"));
                Files.createSymbolicLink(b.resolve("assets"), outside.resolve("assets"));
            } catch (UnsupportedOperationException | IOException e) { return; /* system bez symlinkow */ }
            ResourcePacks.scan();
            assertFalse(packInfo("linkjson").valid());
            assertTrue(packInfo("linkjson").problem.contains("dowiazanie"), packInfo("linkjson").problem);
            assertFalse(packInfo("linkassets").valid());
            assertTrue(packInfo("linkassets").problem.contains("assets"), packInfo("linkassets").problem);
            ResourcePacks.setEnabled("linkjson", true);
            ResourcePacks.setEnabled("linkassets", true);
            assertTrue(ResourcePacks.activeNames().isEmpty());
        } finally {
            TestSupport.cleanup(outside);
        }
    }

    @Test void brokenPackManifestsAreInvalidWithReason() {
        TestSupport.write(GameDirs.resourcePacks().resolve("p_json/pack.json"), "{\"name\": }");
        TestSupport.write(GameDirs.resourcePacks().resolve("p_schema/pack.json"), "{\"schemaVersion\":2,\"packFormat\":1}");
        TestSupport.write(GameDirs.resourcePacks().resolve("p_fmt/pack.json"), "{\"schemaVersion\":1,\"packFormat\":\"1\"}");
        TestSupport.write(GameDirs.resourcePacks().resolve("p_noassets/pack.json"), "{\"schemaVersion\":1,\"packFormat\":1}");
        TestSupport.write(GameDirs.resourcePacks().resolve("p_ok/pack.json"), "{\"packFormat\":1,\"name\":7,\"extra\":true}");
        TestSupport.write(GameDirs.resourcePacks().resolve("p_ok/assets/summit/textures/x.txt"), "x");
        ResourcePacks.scan();
        assertTrue(packInfo("p_json").problem.startsWith("pack.json:"), packInfo("p_json").problem);
        assertTrue(packInfo("p_schema").problem.contains("schematu 2"), packInfo("p_schema").problem);
        assertTrue(packInfo("p_fmt").problem.contains("packFormat"), packInfo("p_fmt").problem);
        assertTrue(packInfo("p_noassets").problem.contains("assets"), packInfo("p_noassets").problem);
        ResourcePacks.Pack ok = packInfo("p_ok");
        assertTrue(ok.valid(), ok.problem);
        assertEquals("p_ok", ok.name);                                         // zly typ nazwy = ostrzezenie i nazwa katalogu
        assertEquals(3, Diagnostic.count(ok.issues, Diagnostic.Level.WARNING), ok.issues.toString());
    }

    @Test void corruptedAndUnusableAssetsAreReportedButPackStaysUsable() throws IOException {
        Path d = GameDirs.resourcePacks().resolve("damaged");
        TestSupport.write(d.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"damaged\",\"packFormat\":1}");
        TestSupport.write(d.resolve("assets/summit/textures/items/ice_axe.png"), "to nie jest png");
        TestSupport.write(d.resolve("assets/summit/textures/items/Ice_Axe.png"), "x");
        TestSupport.write(d.resolve("assets/loose.png"), "x");
        TestSupport.write(d.resolve("assets/summit/textures/items/new_thing.txt"), "x");
        TestSupport.write(d.resolve("data/summit/items/ice_axe.json"), "{}");
        Files.createDirectories(d.resolve("assets/summit/textures/ui"));
        Files.write(d.resolve("assets/summit/textures/ui/huge.png"), new byte[(int) ResourceManager.MAX_TEXTURE_BYTES + 1]);
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        javax.imageio.ImageIO.write(img, "png", d.resolve("assets/summit/textures/items/helmet.png").toFile());
        ResourcePacks.scan();
        ResourcePacks.Pack p = packInfo("damaged");
        assertTrue(p.valid(), p.problem);
        List<Diagnostic> l = ResourcePacks.inspect(p);
        String all = l.toString();
        assertTrue(hasIssue(l, Diagnostic.Level.ERROR, "", "uszkodzony lub niepoprawny obraz"), all);
        assertTrue(hasIssue(l, Diagnostic.Level.ERROR, "", "plik za duzy"), all);
        assertTrue(hasIssue(l, Diagnostic.Level.WARNING, "", "nazwa niezgodna"), all);          // Ice_Axe.png
        assertTrue(hasIssue(l, Diagnostic.Level.WARNING, "", "poza katalogiem przestrzeni"), all);  // assets/loose.png
        assertTrue(hasIssue(l, Diagnostic.Level.WARNING, "", "data/ w paczce"), all);
        assertTrue(hasIssue(l, Diagnostic.Level.INFO, "", "nie nadpisuje"), all);                // new_thing.txt
        for (Diagnostic x : l) assertFalse(x.source.endsWith("helmet.png"), x.toString());       // poprawny PNG bez uwag
        assertEquals(2, Diagnostic.count(l, Diagnostic.Level.ERROR), all);
    }

    @Test void configReferencingMissingOrInvalidPacksIsReported() {
        pack("present", 1, "x.txt", "x");
        pack("broken", 7, "x.txt", "x");
        TestSupport.write(GameDirs.config().resolve("resourcepacks.json"), "{\"schemaVersion\":1,\"enabled\":[\"gone\",\"broken\",\"present\"]}");
        ResourcePacks.scan();
        assertEquals(List.of("present"), ResourcePacks.activeNames());
        List<Diagnostic> l = ResourcePacks.issues();
        assertTrue(hasIssue(l, Diagnostic.Level.WARNING, "enabled", "\"gone\" nie istnieje"), l.toString());
        assertTrue(hasIssue(l, Diagnostic.Level.WARNING, "enabled", "\"broken\" jest wlaczona, ale niepoprawna"), l.toString());
    }
}
