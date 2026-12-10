package game.resources;

import game.FontAtlas;
import game.SoundManager;
import game.TestSupport;
import game.modding.Bootstrap;
import game.modding.ResourcePacks;
import game.util.Diagnostic;
import game.util.GameDirs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 0.3.4: czcionki i dzwieki przez ResourceManager (paczki zasobow), atlas z cyrylica, walidacja. */
public class FontAndSoundResourcesTest {
    private Path root;

    @BeforeEach void setUp() { root = TestSupport.tempRoot(); }

    @AfterEach void tearDown() {
        try { game.util.SafeFiles.deleteRecursive(root.resolve("resourcepacks")); game.util.SafeFiles.deleteRecursive(root.resolve("config")); }
        catch (IOException ignored) { }
        GameDirs.ensure();
        Bootstrap.init(false);
        TestSupport.cleanup(root);
    }

    private Path pack(String name) {
        Path d = GameDirs.resourcePacks().resolve(name);
        TestSupport.write(d.resolve("pack.json"), "{\"schemaVersion\":1,\"name\":\"" + name + "\",\"packFormat\":1}");
        return d;
    }

    private void enable(String... names) {
        ResourcePacks.scan();
        for (String n : names) ResourcePacks.setEnabled(n, true);
        Bootstrap.apply();
    }

    private static void put(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, data);
    }

    static byte[] wav(float seconds) throws IOException {
        AudioFormat f = new AudioFormat(22050f, 16, 1, true, false);
        int frames = Math.round(22050f * seconds);
        byte[] pcm = new byte[frames * 2];
        for (int i = 0; i < frames; i++) {
            short v = (short) (Math.sin(i * 0.05) * 8000);
            pcm[i * 2] = (byte) v;
            pcm[i * 2 + 1] = (byte) (v >> 8);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(pcm), f, frames), AudioFileFormat.Type.WAVE, out);
        return out.toByteArray();
    }

    @Test void baseFontsCoverPolishAndCyrillic() {
        UiFonts.Loaded l = UiFonts.load(40f);
        assertEquals("base", l.primarySource);
        assertEquals("base", l.fallbackSource);
        assertTrue(l.problems.isEmpty(), l.problems.toString());
        assertEquals(-1, UiFonts.firstMissing(l.primary, UiFonts.REQUIRED));
        assertEquals(-1, UiFonts.firstMissing(l.fallback, UiFonts.CYRILLIC));
        assertTrue(l.primary.getFamily().contains("Barlow"), l.primary.getFamily());
    }

    @Test void atlasHasEveryCharacterIncludingCyrillicFromFallback() {
        UiFonts.Loaded l = UiFonts.load(49f);
        FontAtlas a = FontAtlas.build(l.primary, l.fallback, FontAtlas.DEFAULT_CHARS);
        assertEquals(0, a.missingGlyphs);
        for (char c : FontAtlas.DEFAULT_CHARS.toCharArray()) assertNotNull(a.glyphs.get(c), "brak glifu " + c);
        assertFalse(a.glyphs.get('ą').fallback, "polskie znaki z czcionki glownej");
        assertTrue(a.glyphs.get('Ж').fallback, "cyrylica z czcionki zapasowej");
        assertTrue(a.fallbackGlyphs >= UiFonts.CYRILLIC.length());
        assertTrue(a.height <= 2048 && a.height >= 256);
        // zwezona czcionka zapasowa: litery cyrylicy nie moga byc duzo szersze niz lacinskie odpowiedniki
        assertTrue(a.glyphs.get('А').advance <= a.glyphs.get('A').advance * 1.35f);
        // glify nie wychodza poza atlas
        for (FontAtlas.Glyph g : a.glyphs.values()) assertTrue(g.v1 <= 1f && g.u1 <= 1f);
    }

    @Test void packCanReplaceUiFont() throws IOException {
        Path p = pack("FontPack");
        put(p.resolve("assets/summit/fonts/ui.ttf"), ResourceManager.loadBase(UiFonts.FALLBACK));   // Fira Sans ma polskie znaki
        enable("FontPack");
        UiFonts.Loaded l = UiFonts.load(40f);
        assertEquals("pack:FontPack", l.primarySource);
        assertTrue(l.primary.getFamily().contains("Fira"), l.primary.getFamily());
    }

    @Test void packFontWithoutRequiredGlyphsIsRejected() throws IOException {
        Path p = pack("BadFonts");
        put(p.resolve("assets/summit/fonts/ui_fallback.ttf"), ResourceManager.loadBase(UiFonts.PRIMARY));   // Barlow: brak cyrylicy
        put(p.resolve("assets/summit/fonts/ui.ttf"), "to nie jest czcionka".getBytes());
        enable("BadFonts");
        UiFonts.Loaded l = UiFonts.load(40f);
        assertEquals("base", l.primarySource);
        assertEquals("base", l.fallbackSource);
        assertEquals(2, l.problems.size(), l.problems.toString());
        assertTrue(ResourceManager.problems().stream().anyMatch(s -> s.contains("ui_fallback.ttf") && s.contains("U+04")), ResourceManager.problems().toString());

        List<Diagnostic> d = AssetValidator.inspect(p.resolve("assets"), null, "BadFonts/assets", true);
        assertEquals(2, Diagnostic.count(d, Diagnostic.Level.ERROR), d.toString());
    }

    @Test void baseSoundsAreResolvedThroughResourceManager() {
        assertEquals("base", ResourceManager.sourceOf(SoundManager.soundId("ambient/mountain_wind.mp3")));
        assertEquals("base", ResourceManager.sourceOf(SoundManager.soundId("player/footstep14.mp3")));
        assertNull(ResourceManager.sourceOf(SoundManager.soundId("ambient/avalanche.mp3")));
    }

    @Test void packWavReplacesMp3AndBrokenSoundFallsBack() throws Exception {
        Path p = pack("Sounds");
        put(p.resolve("assets/summit/sounds/ambient/snow_fall.wav"), wav(0.5f));
        put(p.resolve("assets/summit/sounds/ambient/avalanche.wav"), wav(0.25f));      // nowy (opcjonalny) dzwiek
        put(p.resolve("assets/summit/sounds/player/footstep1.mp3"), "zepsuty".getBytes());
        enable("Sounds");

        String[] src = new String[1];
        SoundManager.Pcm pcm = SoundManager.resolve("ambient/snow_fall.mp3", src);
        assertNotNull(pcm);
        assertEquals("pack:Sounds", src[0]);
        assertEquals(0.5f, pcm.seconds(), 0.02f);
        assertNotNull(SoundManager.resolve("ambient/avalanche.mp3", src));
        assertEquals("pack:Sounds", src[0]);

        List<Diagnostic> d = AssetValidator.inspect(p.resolve("assets"), null, "Sounds/assets", true);
        assertEquals(1, Diagnostic.count(d, Diagnostic.Level.ERROR), d.toString());          // zepsuty footstep1.mp3
        assertEquals(0, Diagnostic.count(d, Diagnostic.Level.INFO), d.toString());           // .wav i avalanche podmieniaja zasoby gry
    }

    @Test void decodedLengthIsLimited() throws Exception {
        byte[] w = wav(2f);
        assertEquals(2f, SoundManager.decode(w, 0).seconds(), 0.02f);
        Exception e = assertThrows(IllegalArgumentException.class, () -> SoundManager.decode(w, 10_000));
        assertTrue(e.getMessage().contains("PCM"));
        assertThrows(Exception.class, () -> SoundManager.decode(new byte[]{1, 2, 3, 4}, 0));
    }
}
