package game.validation;

import game.TestSupport;
import game.items.ItemRegistry;
import game.modding.Bootstrap;
import game.util.Diagnostic;
import game.util.GameDirs;
import game.util.Json;
import game.util.SafeFiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Walidator danych (0.3.3): dziala bez okna i bez OpenGL, na izolowanym katalogu roboczym. */
public class DataValidatorTest {
    private Path work, input;

    @BeforeEach void setUp() throws IOException {
        work = Files.createTempDirectory("summit-validate");
        input = Files.createTempDirectory("summit-validate-in");
    }

    @AfterEach void tearDown() {
        TestSupport.cleanup(work);
        TestSupport.cleanup(input);
        Path root = TestSupport.tempRoot();             // przywroc stan gry: tylko zasoby bazowe
        Bootstrap.init(false);
        TestSupport.cleanup(root);
    }

    /** Katalog examples/ projektu (Gradle ustawia summit.examples; domyslnie wzgledem katalogu roboczego). */
    private static Path examples() {
        return Paths.get(System.getProperty("summit.examples", "examples")).toAbsolutePath().normalize();
    }

    private DataValidator.Options options() {
        DataValidator.Options o = new DataValidator.Options();
        o.workDir = work;
        return o;
    }

    @Test void baseDataAndShippedExamplesPass() throws IOException {
        assertTrue(Files.isDirectory(examples().resolve("mods")), "brak " + examples());
        DataValidator.Options o = options();
        o.modDirs.add(examples().resolve("mods"));
        o.packDirs.add(examples().resolve("resourcepacks"));
        ValidationReport r = DataValidator.run(o);
        assertTrue(r.passed(), r.toText());
        assertEquals(0, r.warnings(), r.toText());
        assertEquals(25, (int) r.itemsPerSource.get("summit"));
        assertEquals(3, (int) r.itemsPerSource.get("alpine_extras"));
        assertEquals("LOADED", r.mods.get(0).get("state"));
        assertEquals(Boolean.TRUE, r.packs.get(0).get("enabled"));
        assertEquals(work.toAbsolutePath().normalize(), GameDirs.root());
    }

    @Test void brokenModIsReportedWithSourceFieldAndReason() throws IOException {
        Path m = input.resolve("broken_mod");
        TestSupport.write(m.resolve("mod.json"), "{\"schemaVersion\":1,\"id\":\"broken_mod\",\"version\":\"1.0\",\"modFormat\":1}");
        TestSupport.write(m.resolve("data/items/a.json"), "{\"schemaVersion\":1,\"id\":\"broken_mod:a\",\"category\":\"bron\"}");
        TestSupport.write(m.resolve("data/items/b.json"), "{\"schemaVersion\":1,\"id\":\"broken_mod:b\",\"icon\":\"broken_mod:textures/items/b.png\"}");
        DataValidator.Options o = options();
        o.modDirs.add(m);                                // pojedynczy mod (katalog z mod.json)
        ValidationReport r = DataValidator.run(o);
        assertFalse(r.passed());
        Diagnostic cat = null, icon = null;
        for (Diagnostic d : r.diagnostics()) {
            if (d.field.equals("category")) cat = d;
            if (d.field.equals("icon")) icon = d;
        }
        assertNotNull(cat, r.toText());
        assertEquals(Diagnostic.Level.ERROR, cat.level);
        assertEquals("mods/broken_mod/data/items/a.json", cat.source);
        assertTrue(cat.reason.contains("bron"), cat.reason);
        assertNotNull(icon, r.toText());                 // b.json jest poprawny, ale wskazuje brakujaca ikone
        assertEquals(Diagnostic.Level.WARNING, icon.level);
        assertEquals("mods/broken_mod/data/items/b.json", icon.source);
        assertNotNull(ItemRegistry.get("broken_mod:b"));
        assertNull(ItemRegistry.get("broken_mod:a"));
    }

    @Test void dependencyProblemsAndCorruptPackFailValidation() throws IOException {
        Path mods = input.resolve("mods"), packs = input.resolve("packs");
        TestSupport.write(mods.resolve("orphan/mod.json"), "{\"schemaVersion\":1,\"id\":\"orphan\",\"modFormat\":1,\"dependencies\":[{\"id\":\"nowhere\"}]}");
        TestSupport.write(mods.resolve("loop_a/mod.json"), "{\"schemaVersion\":1,\"id\":\"loop_a\",\"modFormat\":1,\"dependencies\":[{\"id\":\"loop_b\"}]}");
        TestSupport.write(mods.resolve("loop_b/mod.json"), "{\"schemaVersion\":1,\"id\":\"loop_b\",\"modFormat\":1,\"dependencies\":[{\"id\":\"loop_a\"}]}");
        TestSupport.write(packs.resolve("bad_pack/pack.json"), "{\"schemaVersion\":1,\"name\":\"bad\",\"packFormat\":1}");
        TestSupport.write(packs.resolve("bad_pack/assets/summit/textures/items/ice_axe.png"), "uszkodzony");
        DataValidator.Options o = options();
        o.modDirs.add(mods);
        o.packDirs.add(packs);
        ValidationReport r = DataValidator.run(o);
        assertEquals(4, r.errors(), r.toText());
        String text = r.toText();
        assertTrue(text.contains("Wynik: FAILED"));
        assertTrue(text.contains("Source: mods/orphan/mod.json\nField: dependencies\nReason: brak wymaganego moda \"nowhere\""), text);
        assertTrue(text.contains("cykliczna zaleznosc: loop_a -> loop_b -> loop_a"), text);
        assertTrue(text.contains("Source: resourcepacks/bad_pack/assets/summit/textures/items/ice_axe.png"), text);
        assertEquals(25, ItemRegistry.all().size());     // dane bazowe nietkniete
    }

    @Test void reportFilesAreWrittenAndParseable() throws IOException {
        TestSupport.write(input.resolve("m1/mod.json"), "{\"schemaVersion\":1,\"id\":\"m1\",\"modFormat\":1}");
        TestSupport.write(input.resolve("m1/data/items/x.json"), "{\"schemaVersion\":1,\"id\":\"m1:x\",\"weight\":-3}");
        DataValidator.Options o = options();
        o.modDirs.add(input);
        o.reportDir = work.resolve("report");
        ValidationReport r = DataValidator.run(o);
        r.write(o.reportDir);
        Map<String, Object> json = Json.parseObject(SafeFiles.readString(o.reportDir.resolve("report.json"), 1 << 20));
        assertEquals("FAILED", json.get("result"));
        assertEquals((double) r.errors(), ((Number) new Json.Obj(json.get("summary")).raw("errors")).doubleValue(), 0);
        List<Object> diag = new Json.Obj(json).list("diagnostics");
        assertFalse(diag.isEmpty());
        Json.Obj first = new Json.Obj(diag.get(0));
        for (String k : new String[]{"level", "category", "source", "field", "reason"}) assertTrue(first.m.containsKey(k), k);
        String txt = SafeFiles.readString(o.reportDir.resolve("report.txt"), 1 << 20);
        assertTrue(txt.contains("[ERROR] [ITEM_VALIDATION]\nSource: mods/m1/data/items/x.json\nField: weight\nReason: "), txt);
    }

    @Test void baseIndexCoverageFindsUnlistedFiles() throws IOException {
        Path dir = input.resolve("items");
        TestSupport.write(dir.resolve("index.json"), "{\"schemaVersion\":1,\"items\":[\"a\"]}");
        TestSupport.write(dir.resolve("a.json"), "{}");
        TestSupport.write(dir.resolve("forgotten.json"), "{}");
        ValidationReport r = new ValidationReport("test");
        DataValidator.checkBaseIndexCoverage(dir, r);
        assertEquals(1, r.warnings(), r.toText());
        assertTrue(r.diagnostics().get(0).source.endsWith("forgotten.json"));
    }

    @Test void symlinksInValidatedModsAreNotFollowed() throws IOException {
        Path outside = Files.createTempDirectory("summit-outside");
        try {
            TestSupport.write(outside.resolve("secret.json"), "{\"schemaVersion\":1,\"id\":\"sneaky:secret\"}");
            Path m = input.resolve("sneaky");
            TestSupport.write(m.resolve("mod.json"), "{\"schemaVersion\":1,\"id\":\"sneaky\",\"modFormat\":1}");
            Files.createDirectories(m.resolve("data"));
            try { Files.createSymbolicLink(m.resolve("data/items"), outside); } catch (UnsupportedOperationException | IOException e) { return; }
            DataValidator.Options o = options();
            o.modDirs.add(m);
            DataValidator.run(o);
            assertNull(ItemRegistry.get("sneaky:secret"));
        } finally {
            TestSupport.cleanup(outside);
        }
    }

    @Test void argumentsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> DataValidator.parseArgs(new String[]{"--examples", "x"}));
        assertThrows(IllegalArgumentException.class, () -> DataValidator.parseArgs(new String[]{"--work-dir"}));
        assertThrows(IllegalArgumentException.class, () -> DataValidator.parseArgs(new String[]{"--work-dir", "w", "--bogus", "x"}));
        DataValidator.Options o = DataValidator.parseArgs(new String[]{"--work-dir", "w", "--examples", "ex", "--mods", "m"});
        assertEquals(2, o.modDirs.size());
        assertEquals(1, o.packDirs.size());
        assertTrue(o.modDirs.get(0).endsWith(Paths.get("ex", "mods")));
    }
}
