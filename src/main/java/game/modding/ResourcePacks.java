package game.modding;

import game.Log;
import game.resources.AssetValidator;
import game.util.Diagnostic;
import game.util.GameDirs;
import game.util.Json;
import game.util.SafeFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Paczki zasobow (0.3.2): {@code resourcepacks/<nazwa>/pack.json} + {@code assets/summit/...}.
 * Paczka moze podmieniac wylacznie ZASOBY (ikony, tekstury UI, czcionki, dzwieki) - strukturalnie nie ma
 * dostepu do parametrow rozgrywki, bo ResourceManager czyta z niej tylko {@code assets/}.
 * Kolejnosc w config/resourcepacks.json: pierwsza = najwyzszy priorytet.
 * <p>
 * 0.3.3: walidacja manifestu ({@link Pack#issues}); {@code pack.json} ani {@code assets/} nie moga byc dowiazaniem
 * symbolicznym; {@link #inspect} sprawdza pliki paczki (dla walidatora danych).
 */
public final class ResourcePacks {
    private ResourcePacks() {}

    public static final int PACK_FORMAT = 1;
    /** Obslugiwana wersja schematu pack.json. */
    public static final int MANIFEST_SCHEMA = 1;
    private static final long MAX_MANIFEST = 64 * 1024;
    /** Pola pack.json opisane w docs/RESOURCE_PACKS.md. */
    public static final Set<String> MANIFEST_FIELDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "schemaVersion", "name", "description", "version", "author", "packFormat")));

    public static final class Pack {
        public String dirName, name, description = "", version = "", author = "";
        public Path dir;
        public boolean enabled;
        /** Pierwszy blad manifestu; pusty = paczka poprawna. */
        public String problem = "";
        /** Komunikaty walidacji manifestu (0.3.3). */
        public final List<Diagnostic> issues = new ArrayList<>();
        public boolean valid() { return problem.isEmpty(); }
        public Path assets() { return dir.resolve("assets"); }
        public String source() { return "resourcepacks/" + dirName; }
    }

    private static final List<Pack> PACKS = new ArrayList<>();
    /** Komunikaty dotyczace konfiguracji (config/resourcepacks.json). */
    private static final List<Diagnostic> CONFIG_ISSUES = new ArrayList<>();

    public static synchronized List<Pack> packs() { return new ArrayList<>(PACKS); }

    /** Wszystkie komunikaty: konfiguracja + manifesty paczek. */
    public static synchronized List<Diagnostic> issues() {
        List<Diagnostic> l = new ArrayList<>(CONFIG_ISSUES);
        for (Pack p : PACKS) l.addAll(p.issues);
        return l;
    }

    private static Path configFile() { return GameDirs.config().resolve("resourcepacks.json"); }

    public static synchronized void scan() { scan(GameDirs.resourcePacks()); }

    public static synchronized void scan(Path root) {
        PACKS.clear();
        CONFIG_ISSUES.clear();
        List<String> enabledOrder = new ArrayList<>();
        try {
            if (Files.isRegularFile(configFile())) {
                for (Object o : new Json.Obj(Json.parseObject(SafeFiles.readString(configFile(), MAX_MANIFEST))).list("enabled"))
                    if (o instanceof String) enabledOrder.add((String) o);
            }
        } catch (IOException | Json.JsonException e) {
            configIssue(Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, "config/resourcepacks.json", "", e.getMessage() + " - zadna paczka nie jest wlaczona"));
        }
        List<Pack> found = new ArrayList<>();
        for (Path d : SafeFiles.subdirs(root)) {
            Pack p = new Pack();
            p.dir = d;
            p.dirName = d.getFileName().toString();
            p.name = p.dirName;
            readManifest(p);
            if (p.valid()) {
                Path assets = SafeFiles.resolveSafe(d, "assets");
                if (assets == null) fail(p, "", "katalog assets/ jest dowiazaniem symbolicznym (niedozwolone)");
                else if (!Files.isDirectory(assets, LinkOption.NOFOLLOW_LINKS)) fail(p, "", "brak katalogu assets/");
            }
            found.add(p);
        }
        Set<String> placed = new HashSet<>();
        for (String n : enabledOrder) {
            boolean any = false;
            for (Pack p : found) {
                if (!p.dirName.equals(n)) continue;
                any = true;
                if (p.valid() && placed.add(n)) { p.enabled = true; PACKS.add(p); }
                else if (!p.valid()) configIssue(Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, "config/resourcepacks.json", "enabled",
                        "paczka \"" + n + "\" jest wlaczona, ale niepoprawna - pominieto"));
            }
            if (!any) configIssue(Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, "config/resourcepacks.json", "enabled",
                    "wlaczona paczka \"" + n + "\" nie istnieje - pominieto"));
        }
        for (Pack p : found) if (!placed.contains(p.dirName)) PACKS.add(p);
    }

    private static void readManifest(Pack p) {
        String src = p.source() + "/pack.json";
        Path f = SafeFiles.resolveSafe(p.dir, "pack.json");
        if (f == null) { fail(p, "", "pack.json: niebezpieczna sciezka (dowiazanie symboliczne)"); return; }
        if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) { fail(p, "", "pack.json: brak pliku"); return; }
        Map<String, Object> root;
        try {
            root = Json.parseObject(SafeFiles.readString(f, MAX_MANIFEST));
        } catch (IOException | Json.JsonException e) {
            fail(p, "", "pack.json: " + e.getMessage());
            return;
        }
        for (String k : root.keySet())
            if (!MANIFEST_FIELDS.contains(k)) issue(p, Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, src, k, "nieznane pole (ignorowane; zob. docs/RESOURCE_PACKS.md)"));

        Object sv = root.get("schemaVersion");
        if (sv == null) issue(p, Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, src, "schemaVersion", "brak pola (przyjeto " + MANIFEST_SCHEMA + ")"));
        else if (!Json.isInt(sv) || ((Number) sv).intValue() != MANIFEST_SCHEMA) fail(p, "schemaVersion", "nieobslugiwana wersja schematu " + Json.text(sv) + " (obslugiwana " + MANIFEST_SCHEMA + ")");

        Object fmt = root.get("packFormat");
        if (!p.valid()) { /* juz odrzucona */ }
        else if (fmt == null) fail(p, "packFormat", "nieobslugiwany packFormat -1 (brak pola; obslugiwany " + PACK_FORMAT + ")");
        else if (!Json.isInt(fmt) || ((Number) fmt).intValue() != PACK_FORMAT) fail(p, "packFormat", "nieobslugiwany packFormat " + Json.text(fmt) + " (obslugiwany " + PACK_FORMAT + ")");

        p.name = text(p, root, "name", p.dirName, src);
        p.description = text(p, root, "description", "", src);
        p.version = text(p, root, "version", "", src);
        p.author = text(p, root, "author", "", src);
    }

    private static String text(Pack p, Map<String, Object> root, String k, String def, String src) {
        Object v = root.get(k);
        if (v == null) return def;
        if (v instanceof String) return (String) v;
        issue(p, Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, src, k, "oczekiwano tekstu, jest " + Json.typeName(v) + " (uzyto \"" + def + "\")"));
        return def;
    }

    /** Paczka niepoprawna: pierwszy blad staje sie {@link Pack#problem} (opis w menu). */
    private static void fail(Pack p, String field, String why) {
        if (p.problem.isEmpty()) p.problem = why;
        Diagnostic d = Diagnostic.error(Diagnostic.Category.PACK_VALIDATION, p.source() + "/pack.json", field, why);
        p.issues.add(d);
        Log.warn("Paczka zasobow " + p.dirName + ": " + why);
    }

    private static void issue(Pack p, Diagnostic d) {
        p.issues.add(d);
        Log.diag(d);
    }

    private static void configIssue(Diagnostic d) {
        CONFIG_ISSUES.add(d);
        Log.diag(d);
    }

    /**
     * Szczegolowe sprawdzenie plikow paczki (obrazy, limity, nazwy). Kosztowne (dekoduje PNG) - nie jest wolane
     * przy starcie gry, tylko przez walidator danych. Paczka niepoprawna: zwraca jej bledy manifestu.
     */
    public static List<Diagnostic> inspect(Pack p) {
        List<Diagnostic> out = new ArrayList<>();
        if (!p.valid()) return out;
        out.addAll(AssetValidator.inspect(p.assets(), null, p.source() + "/assets", true));
        Path data = SafeFiles.resolveSafe(p.dir, "data");
        if (data != null && Files.isDirectory(data, LinkOption.NOFOLLOW_LINKS))
            out.add(Diagnostic.warning(Diagnostic.Category.PACK_VALIDATION, p.source() + "/data", "", "katalog data/ w paczce zasobow jest ignorowany (paczka nie zmienia rozgrywki)"));
        Path icon = SafeFiles.resolveSafe(p.dir, "pack.png");
        if (icon != null && Files.isRegularFile(icon, LinkOption.NOFOLLOW_LINKS)) {
            try {
                game.resources.ResourceManager.decodeImage(SafeFiles.readLimited(icon, game.resources.ResourceManager.MAX_TEXTURE_BYTES));
            } catch (IOException | RuntimeException e) {
                out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, p.source() + "/pack.png", "", "niepoprawna ikona paczki: " + e.getMessage()));
            }
        }
        return out;
    }

    public static synchronized void setEnabled(String dirName, boolean on) {
        for (Pack p : PACKS) if (p.dirName.equals(dirName) && p.valid()) p.enabled = on;
        save();
    }

    /** Przesuwa paczke w liscie (delta -1 = wyzszy priorytet). */
    public static synchronized void move(String dirName, int delta) {
        for (int i = 0; i < PACKS.size(); i++) {
            if (PACKS.get(i).dirName.equals(dirName)) {
                int j = i + delta;
                j = Math.max(0, Math.min(PACKS.size() - 1, j));
                if (j == i) return;
                Pack t = PACKS.remove(i);
                PACKS.add(j, t);
                save();
                return;
            }
        }
    }

    private static void save() {
        List<Object> en = new ArrayList<>();
        for (Pack p : PACKS) if (p.enabled) en.add(p.dirName);
        try {
            SafeFiles.atomicWriteString(configFile(), Json.write(Json.obj("schemaVersion", 1, "enabled", en)));
        } catch (IOException e) {
            Log.warn("Nie mozna zapisac config/resourcepacks.json: " + e.getMessage());
        }
    }

    public static synchronized List<String> activeNames() {
        List<String> n = new ArrayList<>();
        for (Pack p : PACKS) if (p.enabled && p.valid()) n.add(p.dirName);
        return n;
    }

    public static synchronized List<Path> activeAssetDirs() {
        List<Path> n = new ArrayList<>();
        for (Pack p : PACKS) if (p.enabled && p.valid()) n.add(p.assets());
        return n;
    }
}
