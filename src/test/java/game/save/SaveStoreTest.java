package game.save;

import game.TestSupport;
import game.util.Json;
import game.util.SafeFiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class SaveStoreTest {
    private Path root, dir;

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); dir = SaveStore.dir("expedition_001"); }
    @AfterEach void tearDown() { TestSupport.cleanup(root); }

    private static Map<String, Map<String, Object>> docs(int marker) {
        Map<String, Map<String, Object>> d = new LinkedHashMap<>();
        for (String n : SaveStore.DOCS) d.put(n, Json.obj("marker", marker, "name", n));
        return d;
    }

    private static Map<String, Object> meta(String name) { return Json.obj("name", name, "savedAt", "2026-12-10 10:00:00", "worldGen", 3, "altitudeM", 2840, "playTimeSec", 61); }

    @Test void writeThenReadReturnsConsistentSet() throws IOException {
        long g = SaveStore.write(dir, docs(1), meta("A"));
        assertEquals(1, g);
        SaveStore.Loaded l = SaveStore.read(dir);
        assertEquals(SaveStore.Status.OK, l.status);
        assertEquals(SaveStore.DOCS.length, l.docs.size());
        for (Json.Obj d : l.docs.values()) assertEquals(1, d.integer("generation", -1));
        assertEquals(1, l.docs.get("player.json").integer("marker", -1));
    }

    @Test void secondSaveCreatesBackupOfFirst() throws IOException {
        SaveStore.write(dir, docs(1), meta("A"));
        assertEquals(2, SaveStore.write(dir, docs(2), meta("A")));
        assertTrue(Files.isDirectory(dir.resolve("backups/gen-1")));
        assertEquals(2, SaveStore.read(dir).docs.get("world.json").integer("marker", -1));
    }

    @Test void backupsAreLimited() throws IOException {
        for (int i = 1; i <= 12; i++) SaveStore.write(dir, docs(i), meta("A"));
        int n = SafeFiles.subdirs(dir.resolve("backups")).size();
        assertEquals(SaveStore.KEEP_BACKUPS, n);
    }

    @Test void corruptedFileFallsBackToBackup() throws IOException {
        SaveStore.write(dir, docs(1), meta("A"));
        SaveStore.write(dir, docs(2), meta("A"));
        TestSupport.write(dir.resolve("inventory.json"), "{ uszkodzony");
        SaveStore.Loaded l = SaveStore.read(dir);
        assertEquals(SaveStore.Status.RECOVERED, l.status);
        assertEquals("gen-1", l.recoveredFrom);
        assertEquals(1, l.docs.get("inventory.json").integer("marker", -1));
    }

    @Test void halfWrittenSetIsDetectedByGeneration() throws IOException {
        SaveStore.write(dir, docs(1), meta("A"));
        SaveStore.write(dir, docs(2), meta("A"));
        // symulacja przerwanego zapisu: world.json z nowej generacji, reszta ze starej
        Path backupWorld = dir.resolve("backups/gen-1/world.json");
        Files.copy(backupWorld, dir.resolve("world.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        SaveStore.Loaded l = SaveStore.read(dir);
        assertNotEquals(SaveStore.Status.OK, l.status);
        assertTrue(l.status == SaveStore.Status.RECOVERED);
    }

    @Test void tamperedContentFailsChecksum() throws IOException {
        SaveStore.write(dir, docs(1), meta("A"));
        String t = SafeFiles.readString(dir.resolve("player.json"), 1 << 20).replace("\"marker\": 1", "\"marker\": 7");
        TestSupport.write(dir.resolve("player.json"), t);
        assertEquals(SaveStore.Status.CORRUPT, SaveStore.read(dir).status);       // brak kopii -> uszkodzony
    }

    @Test void completelyBrokenSaveWithoutBackupIsReportedCorrupt() throws IOException {
        Files.createDirectories(dir);
        TestSupport.write(dir.resolve("metadata.json"), "nie json");
        assertEquals(SaveStore.Status.CORRUPT, SaveStore.read(dir).status);
        assertEquals(SaveStore.Status.CORRUPT, SaveStore.list().get(0).status);
    }

    @Test void listRenameDeleteAndFreshIds() throws IOException {
        SaveStore.write(dir, docs(1), meta("Pierwsza"));
        SaveStore.write(SaveStore.dir(SaveStore.freshId()), docs(1), meta("Druga"));
        assertEquals(2, SaveStore.list().size());
        assertEquals("expedition_003", SaveStore.freshId());
        assertTrue(SaveStore.rename("expedition_001", "Nowa nazwa"));
        assertEquals("Nowa nazwa", SaveStore.info("expedition_001", dir).name);
        assertEquals(SaveStore.Status.OK, SaveStore.read(dir).status);             // zmiana nazwy nie psuje sum kontrolnych
        assertFalse(SaveStore.rename("expedition_001", "   "));
        assertFalse(SaveStore.rename("../x", "a"));
        assertTrue(SaveStore.delete("expedition_001"));
        assertEquals(1, SaveStore.list().size());
        assertFalse(SaveStore.delete("../../etc"));
    }

    @Test void saveIdsCannotEscapeSavesDirectory() {
        assertFalse(SaveStore.delete(".."));
        assertFalse(SaveStore.delete("a/b"));
        assertFalse(SaveStore.rename("a/../b", "x"));
    }
}
