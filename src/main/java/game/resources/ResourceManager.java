package game.resources;

import game.Log;
import game.Texture;
import game.util.ResourceId;
import game.util.SafeFiles;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Jednolity dostep do zasobow po identyfikatorze {@code przestrzen:sciezka} (np. {@code summit:textures/items/ice_axe.png}).
 * Kolejnosc wyszukiwania (pierwszy trafiony wygrywa):
 * <ol>
 * <li>aktywne paczki zasobow ({@code resourcepacks/NAZWA/assets/PRZESTRZEN/SCIEZKA}), od najwyzszego priorytetu,</li>
 * <li>katalog uzytkownika {@code assets/SCIEZKA} (tylko przestrzenie "summit" i "user"),</li>
 * <li>zasoby moda {@code mods/ID/assets/SCIEZKA} (tylko dla przestrzeni = id moda),</li>
 * <li>zasoby bazowe w classpath ({@code /assets/PRZESTRZEN/SCIEZKA}) - zawsze dostepne jako wersja zapasowa.</li>
 * </ol>
 * Zewnetrzne pliki sa niezaufane: limity rozmiaru, ochrona przed ".." i dowiazaniami symbolicznymi, limit wymiarow obrazu.
 * Tekstury GPU tworzy wylacznie watek renderujacy; {@link #reload()} zwalnia je bezpiecznie (na tym watku, przy nastepnym uzyciu).
 */
public final class ResourceManager {
    private ResourceManager() {}

    public static final long MAX_TEXTURE_BYTES = 4L * 1024 * 1024;
    public static final long MAX_FONT_BYTES = 8L * 1024 * 1024;
    public static final long MAX_OTHER_BYTES = 16L * 1024 * 1024;
    /** Dzwiek (MP3/WAV): limit pliku; po zdekodowaniu do PCM obowiazuje {@code SoundManager.MAX_PCM_BYTES}. */
    public static final long MAX_SOUND_BYTES = 32L * 1024 * 1024;
    public static final int MAX_TEXTURE_SIZE = 2048;
    private static final int MAX_CACHED_TEXTURES = 512;

    public static final class Source {
        public final String kind;      // "pack" | "user" | "mod" | "base"
        public final String name;
        Source(String kind, String name) { this.kind = kind; this.name = name; }
        @Override public String toString() { return kind + ":" + name; }
    }

    /** Obraz po dekodowaniu (bez OpenGL). */
    public static final class Image {
        public final int w, h;
        public final int[] argb;
        Image(int w, int h, int[] argb) { this.w = w; this.h = h; this.argb = argb; }
    }

    private static final class Root {
        final String name;
        final Path assets;
        Root(String name, Path assets) { this.name = name; this.assets = assets; }
    }

    private static List<Root> packs = new ArrayList<>();
    private static Path userAssets;
    private static final Map<String, Root> MODS = new LinkedHashMap<>();
    private static final Map<String, Texture> TEX = new HashMap<>();
    private static final Set<String> FAILED = new HashSet<>();
    private static final List<Texture> PENDING_DISPOSE = new ArrayList<>();
    private static final List<String> PROBLEMS = new ArrayList<>();
    private static Texture placeholder;
    private static int generation;

    // ------------------------------------------------------------ konfiguracja zrodel

    /** Ustawia aktywne paczki (od najwyzszego priorytetu) - pary nazwa -> katalog "assets". */
    public static synchronized void configure(Path userAssetsDir, List<String> packNames, List<Path> packAssetDirs, Map<String, Path> modAssetDirs) {
        userAssets = userAssetsDir;
        packs = new ArrayList<>();
        for (int i = 0; i < packNames.size(); i++) packs.add(new Root(packNames.get(i), packAssetDirs.get(i)));
        MODS.clear();
        for (Map.Entry<String, Path> e : modAssetDirs.entrySet()) MODS.put(e.getKey(), new Root(e.getKey(), e.getValue()));
        reload();
    }

    /** Odrzuca pamiec podreczna; tekstury GPU zostana zwolnione na watku renderujacym przy najblizszym uzyciu. */
    public static synchronized void reload() {
        PENDING_DISPOSE.addAll(TEX.values());
        TEX.clear();
        FAILED.clear();
        PROBLEMS.clear();
        generation++;
    }

    public static synchronized int generation() { return generation; }

    public static synchronized List<String> problems() { return new ArrayList<>(PROBLEMS); }

    // ------------------------------------------------------------ bajty

    /** Limit rozmiaru pliku zasobu wg rozszerzenia (PNG 4 MB, czcionka 8 MB, dzwiek 32 MB, inne 16 MB). */
    public static long limitFor(String path) {
        String p = path.toLowerCase();
        if (p.endsWith(".png")) return MAX_TEXTURE_BYTES;
        if (p.endsWith(".ttf") || p.endsWith(".otf")) return MAX_FONT_BYTES;
        if (p.endsWith(".mp3") || p.endsWith(".wav")) return MAX_SOUND_BYTES;
        return MAX_OTHER_BYTES;
    }

    /** Znajduje plik zasobu (poza classpath). Zwraca null, gdy brak albo plik jest niebezpieczny. */
    private static synchronized Path find(ResourceId id, String[] srcOut) {
        for (Root r : packs) {
            Path p = SafeFiles.resolveSafe(r.assets, id.namespace + "/" + id.path);
            if (p != null && Files.isRegularFile(p)) { srcOut[0] = "pack:" + r.name; return p; }
        }
        if (userAssets != null && (id.namespace.equals("summit") || id.namespace.equals("user"))) {
            Path p = SafeFiles.resolveSafe(userAssets, id.path);
            if (p != null && Files.isRegularFile(p)) { srcOut[0] = "user:assets"; return p; }
        }
        Root m = MODS.get(id.namespace);
        if (m != null) {
            Path p = SafeFiles.resolveSafe(m.assets, id.path);
            if (p != null && Files.isRegularFile(p)) { srcOut[0] = "mod:" + m.name; return p; }
        }
        return null;
    }

    /** Bajty zasobu wg kolejnosci priorytetow albo null. Blad pliku zewnetrznego = ostrzezenie i przejscie do nastepnego zrodla. */
    public static byte[] load(ResourceId id) {
        return load(id, new String[1]);
    }

    public static byte[] load(ResourceId id, String[] sourceOut) {
        if (id == null) return null;
        long limit = limitFor(id.path);
        Path p;
        synchronized (ResourceManager.class) {
            p = find(id, sourceOut);
        }
        if (p != null) {
            try {
                return SafeFiles.readLimited(p, limit);
            } catch (IOException e) {
                problem("Zasob " + id + " (" + sourceOut[0] + ") odrzucony: " + e.getMessage() + " - uzyto zasobu bazowego");
            }
        }
        try (InputStream in = ResourceManager.class.getResourceAsStream("/assets/" + id.namespace + "/" + id.path)) {
            if (in == null) return null;
            sourceOut[0] = "base";
            return in.readNBytes((int) limit);
        } catch (IOException e) {
            problem("Zasob bazowy " + id + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Bajty zasobu bazowego gry (classpath {@code /assets/PRZESTRZEN/SCIEZKA}) z pominieciem paczek, modow i katalogu
     * uzytkownika - wersja zapasowa, gdy plik z paczki jest uszkodzony albo nie spelnia wymagan (np. czcionka bez
     * polskich znakow). Null, gdy brak.
     */
    public static byte[] loadBase(ResourceId id) {
        if (id == null) return null;
        try (InputStream in = ResourceManager.class.getResourceAsStream("/assets/" + id.namespace + "/" + id.path)) {
            if (in == null) return null;
            return in.readNBytes((int) limitFor(id.path));
        } catch (IOException e) {
            problem("Zasob bazowy " + id + ": " + e.getMessage());
            return null;
        }
    }

    /** Zglasza problem z zasobem (diagnostyka w menu "Dane gry" + log), np. odrzucona czcionka lub dzwiek z paczki. */
    public static void report(String msg) { problem(msg); }

    /** Skad pochodzi zasob ("pack:nazwa", "mod:id", "user:assets", "base") albo null, gdy brak. */
    public static String sourceOf(ResourceId id) {
        String[] src = new String[1];
        synchronized (ResourceManager.class) {
            if (find(id, src) != null) return src[0];
        }
        return ResourceManager.class.getResource("/assets/" + id.namespace + "/" + id.path) != null ? "base" : null;
    }

    public static boolean exists(ResourceId id) { return sourceOf(id) != null; }

    private static synchronized void problem(String msg) {
        if (PROBLEMS.size() < 200 && !PROBLEMS.contains(msg)) {
            PROBLEMS.add(msg);
            Log.warn(msg);
        }
    }

    // ------------------------------------------------------------ obrazy i tekstury

    /** Dekoduje PNG z limitami (wymiary sprawdzane PRZED dekodowaniem - ochrona przed "bomba dekompresyjna"). */
    public static Image decodeImage(byte[] data) throws IOException {
        if (data == null || data.length == 0) throw new IOException("pusty plik");
        if (data.length > MAX_TEXTURE_BYTES) throw new IOException("plik obrazu za duzy");
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) throw new IOException("nieznany format obrazu");
            ImageReader rd = it.next();
            try {
                rd.setInput(in, true, true);
                int w = rd.getWidth(0), h = rd.getHeight(0);
                if (w < 1 || h < 1 || w > MAX_TEXTURE_SIZE || h > MAX_TEXTURE_SIZE)
                    throw new IOException("wymiary " + w + "x" + h + " poza limitem " + MAX_TEXTURE_SIZE);
                BufferedImage img = rd.read(0);
                return new Image(w, h, img.getRGB(0, 0, w, h, null, 0, w));
            } finally {
                rd.dispose();
            }
        }
    }

    /** Tekstura po identyfikatorze (tylko watek renderujacy). Przy bledzie zwraca teksture zastepcza i raportuje problem. */
    public static synchronized Texture texture(ResourceId id) {
        Texture t = textureOrNull(id);
        return t != null ? t : placeholder();
    }

    /** Jak {@link #texture}, ale null, gdy zasobu brak lub jest uszkodzony (np. gdy jest rysunek zapasowy). */
    public static synchronized Texture textureOrNull(ResourceId id) {
        flushPending();
        if (id == null) return null;
        String key = id.toString();
        Texture t = TEX.get(key);
        if (t != null) return t;
        if (FAILED.contains(key)) return null;
        try {
            byte[] data = load(id);
            if (data == null) throw new IOException("brak zasobu");
            Image img = decodeImage(data);
            t = Texture.fromArgb(key, img.w, img.h, img.argb).upload();
            if (TEX.size() >= MAX_CACHED_TEXTURES) {
                for (Texture old : TEX.values()) old.dispose();
                TEX.clear();
                problem("Cache tekstur przekroczyl " + MAX_CACHED_TEXTURES + " pozycji - wyczyszczono");
            }
            TEX.put(key, t);
            return t;
        } catch (IOException | RuntimeException | Error e) {
            FAILED.add(key);
            problem("Tekstura " + key + ": " + e.getMessage());
            return null;
        }
    }

    private static void flushPending() {
        if (PENDING_DISPOSE.isEmpty()) return;
        for (Texture t : PENDING_DISPOSE) t.dispose();
        PENDING_DISPOSE.clear();
    }

    private static Texture placeholder() {
        if (placeholder == null) {
            int[] px = new int[16 * 16];
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) px[y * 16 + x] = ((x / 4 + y / 4) & 1) == 0 ? 0xFFFF00FF : 0xFF000000;
            placeholder = Texture.fromArgb("placeholder", 16, 16, px).upload();
        }
        return placeholder;
    }

    /** Zwalnia wszystkie tekstury (zamykanie gry; watek renderujacy). */
    public static synchronized void dispose() {
        flushPending();
        for (Texture t : TEX.values()) t.dispose();
        TEX.clear();
        if (placeholder != null) { placeholder.dispose(); placeholder = null; }
    }

    public static synchronized int cachedTextures() { return TEX.size(); }
}
