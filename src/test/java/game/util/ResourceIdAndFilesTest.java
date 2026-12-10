package game.util;

import game.TestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class ResourceIdAndFilesTest {
    private Path root;

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); }
    @AfterEach void tearDown() { TestSupport.cleanup(root); }

    @Test void parsesValidIds() {
        ResourceId r = ResourceId.parse("summit:textures/items/ice_axe.png");
        assertEquals("summit", r.namespace);
        assertEquals("textures/items/ice_axe.png", r.path);
        assertEquals("summit", ResourceId.parse("ice_axe").namespace);
        assertEquals("mymod:x", ResourceId.parse("mymod:x").toString());
    }

    @Test void rejectsDangerousIds() {
        String[] bad = {"", "a:../b", "../x", "summit:/abs", "summit:a//b", "Summit:x", "summit:A", "summit:a b", "summit:a\\b", "summit:.hidden", "x:y:z", "sum mit:x", "summit:", ":x"};
        for (String b : bad) assertNull(ResourceId.parse(b), b);
    }

    @Test void resolveSafeBlocksTraversal() {
        assertNull(SafeFiles.resolveSafe(root, "../x"));
        assertNull(SafeFiles.resolveSafe(root, "/etc/passwd"));
        assertNull(SafeFiles.resolveSafe(root, "a/../../x"));
        assertNull(SafeFiles.resolveSafe(root, "C:\\Windows"));
        assertNotNull(SafeFiles.resolveSafe(root, "a/b.txt"));
    }

    @Test void resolveSafeBlocksSymlinks() throws IOException {
        Path outside = Files.createTempDirectory("summit-outside");
        try {
            Files.write(outside.resolve("secret.txt"), new byte[]{1});
            Path link = root.resolve("evil");
            try { Files.createSymbolicLink(link, outside); } catch (UnsupportedOperationException | IOException e) { return; /* system bez symlinkow */ }
            assertNull(SafeFiles.resolveSafe(root, "evil/secret.txt"));
        } finally {
            TestSupport.cleanup(outside);
        }
    }

    @Test void atomicWriteReplacesAndLeavesNoTempFile() throws IOException {
        Path f = root.resolve("x/y.json");
        SafeFiles.atomicWriteString(f, "a");
        SafeFiles.atomicWriteString(f, "bb");
        assertEquals("bb", SafeFiles.readString(f, 100));
        assertFalse(Files.exists(root.resolve("x/y.json.tmp")));
    }

    @Test void readLimitedRefusesOversizedFile() throws IOException {
        Path f = root.resolve("big.bin");
        Files.write(f, new byte[2000]);
        assertThrows(IOException.class, () -> SafeFiles.readLimited(f, 1000));
        assertEquals(2000, SafeFiles.readLimited(f, 5000).length);
    }

    // ---------------------------------------------------------------- 0.3.3: niebezpieczne sciezki

    @Test void resolveSafeRejectsAllUnsafeForms() {
        String[] bad = {null, "", "..", "a/..", "./../x", "a\\..\\..\\x", "\\\\server\\share", "x\u0000y", "C:x", "/", "a/../../b"};
        for (String b : bad) assertNull(SafeFiles.resolveSafe(root, b), String.valueOf(b));
        assertEquals(root.toAbsolutePath().normalize().resolve("a/b/c.png"), SafeFiles.resolveSafe(root, "a/./b/c.png"));
    }

    @Test void resolveSafeRejectsSymlinkedIntermediateDirectory() throws IOException {
        Path outside = Files.createTempDirectory("summit-outside");
        try {
            Files.createDirectories(root.resolve("mods/m"));
            try { Files.createSymbolicLink(root.resolve("mods/m/assets"), outside); } catch (UnsupportedOperationException | IOException e) { return; }
            Files.write(outside.resolve("x.png"), new byte[]{1});
            assertNull(SafeFiles.resolveSafe(root.resolve("mods/m"), "assets/x.png"));
            assertNull(SafeFiles.resolveSafe(root.resolve("mods/m"), "assets"));
            assertFalse(SafeFiles.isInside(root, root.resolve("mods/m/assets/x.png")));
        } finally {
            TestSupport.cleanup(outside);
        }
    }

    @Test void resourceIdsCannotEscapeTheirNamespace() {
        String[] bad = {"mod:textures/../../x.png", "mod:textures//x.png", "mod:/x.png", "mod:x.png/", "mod:a\u0000b", "../mod:x", "MOD:x", "mod:" + "a".repeat(129)};
        for (String b : bad) assertNull(ResourceId.parse(b), b);
        assertNotNull(ResourceId.parse("mod:" + "a".repeat(128)));
    }
}
