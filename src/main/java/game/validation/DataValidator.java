package game.validation;

import game.Version;
import game.items.ItemRegistry;
import game.items.ItemType;
import game.modding.Bootstrap;
import game.modding.ModInfo;
import game.modding.ModManager;
import game.modding.ResourcePacks;
import game.resources.AssetValidator;
import game.resources.ResourceManager;
import game.util.Diagnostic;
import game.util.GameDirs;
import game.util.Json;
import game.util.SafeFiles;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Walidator danych gry (0.3.3) - bez okna i bez OpenGL. Uruchamia TEN SAM potok ladowania co gra
 * ({@link Bootstrap#init}: mody, paczki, rejestr przedmiotow, ResourceManager) na izolowanym katalogu roboczym,
 * a nastepnie dodaje sprawdzenia zbyt kosztowne na start gry: odwolania przedmiotow (ikony, lokalizacja),
 * zawartosc paczek i zasobow modow (rozmiary, uszkodzone PNG, nazwy), pliki bazowe spoza index.json.
 * <p>
 * Uzycie: {@code ./gradlew validateGameData} albo
 * {@code java game.validation.DataValidator --work-dir D [--examples DIR] [--mods DIR]... [--packs DIR]... [--base-items DIR] [--report-dir DIR]}.
 * {@code --mods}/{@code --packs} przyjmuja katalog z wieloma modami/paczkami albo pojedynczy mod/paczke.
 * Kod wyjscia: 0 - brak bledow, 1 - wykryto bledy (ERROR), 2 - zle argumenty lub awaria walidatora.
 */
public final class DataValidator {

    public static final class Options {
        public Path workDir;
        public final List<Path> modDirs = new ArrayList<>();
        public final List<Path> packDirs = new ArrayList<>();
        /** Katalog zrodlowy przedmiotow bazowych (src/main/resources/data/summit/items) - do wykrycia plikow spoza index.json. */
        public Path baseItemsDir;
        public Path reportDir;
    }

    private DataValidator() {}

    public static void main(String[] args) {
        int code;
        try {
            Options o = parseArgs(args);
            ValidationReport r = run(o);
            String text = r.toText();
            System.out.println();
            System.out.print(text);
            if (o.reportDir != null) {
                r.write(o.reportDir);
                System.out.println("Raport: " + o.reportDir.resolve("report.txt") + ", " + o.reportDir.resolve("report.json"));
            }
            code = r.errors() > 0 ? 1 : 0;
        } catch (IllegalArgumentException e) {
            System.err.println("validateGameData: " + e.getMessage());
            code = 2;
        } catch (IOException | RuntimeException e) {
            System.err.println("validateGameData: awaria walidatora: " + e);
            e.printStackTrace();
            code = 2;
        }
        System.exit(code);
    }

    static Options parseArgs(String[] args) {
        Options o = new Options();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (i + 1 >= args.length) throw new IllegalArgumentException("brak wartosci dla " + a);
            Path v = Paths.get(args[++i]).toAbsolutePath().normalize();
            switch (a) {
                case "--work-dir": o.workDir = v; break;
                case "--examples": o.modDirs.add(v.resolve("mods")); o.packDirs.add(v.resolve("resourcepacks")); break;
                case "--mods": o.modDirs.add(v); break;
                case "--packs": o.packDirs.add(v); break;
                case "--base-items": o.baseItemsDir = v; break;
                case "--report-dir": o.reportDir = v; break;
                default: throw new IllegalArgumentException("nieznany argument " + a);
            }
        }
        if (o.workDir == null) throw new IllegalArgumentException("wymagany --work-dir (katalog tymczasowy walidatora)");
        return o;
    }

    /** Przeprowadza walidacje. Uzywa globalnego stanu gry (GameDirs, rejestry) - wywolywac w osobnym procesie lub w testach. */
    public static ValidationReport run(Options o) throws IOException {
        prepareWorkDir(o);
        ValidationReport report = new ValidationReport(Version.GAME);

        Bootstrap.init(false);
        List<ModInfo> mods = ModManager.mods();
        List<ResourcePacks.Pack> packs = ResourcePacks.packs();
        report.addAll(Bootstrap.issues());

        // zawartosc paczek (tylko poprawne - niepoprawne maja juz blad manifestu)
        for (ResourcePacks.Pack p : packs) report.addAll(ResourcePacks.inspect(p));
        // zasoby aktywnych modow
        for (ModInfo m : mods) {
            if (!m.active()) continue;
            Path a = SafeFiles.resolveSafe(m.dir, "assets");
            if (a != null && Files.isDirectory(a, LinkOption.NOFOLLOW_LINKS))
                report.addAll(AssetValidator.inspect(a, m.id, "mods/" + m.dir.getFileName() + "/assets", false));
        }
        checkItemReferences(mods, report);
        if (o.baseItemsDir != null) checkBaseIndexCoverage(o.baseItemsDir, report);

        // podsumowanie
        Map<String, Integer> perSource = new LinkedHashMap<>();
        for (ItemType t : ItemRegistry.all()) perSource.merge(t.source, 1, Integer::sum);
        report.itemsPerSource.putAll(perSource);
        for (ModInfo m : mods)
            report.mods.add(Json.obj("id", m.id, "dir", m.dir.getFileName().toString(), "version", m.version, "state", m.state.name(),
                    "reason", m.reason, "items", perSource.getOrDefault(m.id, 0)));
        for (ResourcePacks.Pack p : packs)
            report.packs.add(Json.obj("dir", p.dirName, "name", p.name, "valid", p.valid(), "enabled", p.enabled, "problem", p.problem));
        return report;
    }

    // ------------------------------------------------------------ katalog roboczy

    private static void prepareWorkDir(Options o) throws IOException {
        Files.createDirectories(o.workDir);
        GameDirs.setRoot(o.workDir);
        // czyszczone sa wylacznie podkatalogi danych gry - nigdy caly katalog roboczy
        for (String d : new String[]{"mods", "resourcepacks", "config", "data", "assets", "localization"})
            SafeFiles.deleteRecursive(o.workDir.resolve(d));
        GameDirs.ensure();
        for (Path src : o.modDirs) copyEntries(src, GameDirs.mods(), "mod.json");
        for (Path src : o.packDirs) copyEntries(src, GameDirs.resourcePacks(), "pack.json");
        // wszystkie dostarczone paczki sa wlaczone (kolejnosc alfabetyczna), zeby sprawdzic ich wplyw na wyszukiwanie zasobow
        List<Object> enabled = new ArrayList<>();
        for (Path p : SafeFiles.subdirs(GameDirs.resourcePacks())) enabled.add(p.getFileName().toString());
        SafeFiles.atomicWriteString(GameDirs.config().resolve("resourcepacks.json"), Json.write(Json.obj("schemaVersion", 1, "enabled", enabled)));
    }

    /** Kopiuje mody/paczki z {@code src}: jesli {@code src} zawiera {@code marker}, to jest pojedynczym modem/paczka. */
    private static void copyEntries(Path src, Path dstRoot, String marker) throws IOException {
        if (!Files.isDirectory(src, LinkOption.NOFOLLOW_LINKS)) return;
        if (Files.exists(src.resolve(marker), LinkOption.NOFOLLOW_LINKS)) {
            copyTree(src, dstRoot.resolve(src.getFileName().toString()));
            return;
        }
        for (Path d : SafeFiles.subdirs(src)) copyTree(d, dstRoot.resolve(d.getFileName().toString()));
    }

    /** Kopia drzewa BEZ podazania za dowiazaniami (dowiazanie jest kopiowane jako dowiazanie, wiec walidacja je wykryje). */
    private static void copyTree(Path src, Path dst) throws IOException {
        List<Path> all = new ArrayList<>();
        try (Stream<Path> s = Files.walk(src, 32)) { s.forEach(all::add); }
        for (Path p : all) {
            Path t = dst.resolve(src.relativize(p).toString());
            if (Files.isSymbolicLink(p)) {
                Files.createDirectories(t.getParent());
                Files.copy(p, t, LinkOption.NOFOLLOW_LINKS, StandardCopyOption.REPLACE_EXISTING);
            } else if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(t);
            else {
                Files.createDirectories(t.getParent());
                Files.copy(p, t, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    // ------------------------------------------------------------ odwolania przedmiotow

    /** Ikony (istnienie i poprawnosc obrazu) oraz klucze lokalizacji nazw i opisow zdefiniowanych przedmiotow. */
    static void checkItemReferences(List<ModInfo> mods, ValidationReport report) {
        Map<String, Properties> base = new LinkedHashMap<>();
        for (String code : game.Lang.CODES) base.put(code, classpathLang(code));
        Map<String, Map<String, Properties>> modLang = new LinkedHashMap<>();
        for (ModInfo m : mods) {
            if (!m.active()) continue;
            Map<String, Properties> l = new LinkedHashMap<>();
            for (String code : game.Lang.CODES) l.put(code, modLangFile(m.dir, code));
            modLang.put(m.id, l);
        }
        for (ItemType t : ItemRegistry.all()) {
            String src = ItemRegistry.sourceFile(t);
            if (t.icon != null) checkIcon(t, src, report);
            for (String[] key : new String[][]{{"name", t.nameKey}, {"description", t.descKey}}) {
                List<String> missing = new ArrayList<>();
                for (String code : game.Lang.CODES) {
                    boolean has = base.get(code).containsKey(key[1]);
                    Map<String, Properties> ml = modLang.get(t.source);
                    if (!has && ml != null) has = ml.get(code).containsKey(key[1]);
                    if (!has) missing.add(code);
                }
                if (missing.size() == game.Lang.CODES.length)
                    report.add(Diagnostic.warning(Diagnostic.Category.ITEM_REFERENCE, src, key[0],
                            "brak tekstu \"" + key[1] + "\" w lokalizacji - gra pokaze nazwe wyliczona z id"));
                else if (!missing.isEmpty())
                    report.add(Diagnostic.info(Diagnostic.Category.ITEM_REFERENCE, src, key[0],
                            "brak tlumaczenia \"" + key[1] + "\" dla: " + String.join(", ", missing)));
            }
        }
    }

    private static void checkIcon(ItemType t, String src, ValidationReport report) {
        String[] from = new String[1];
        byte[] data = ResourceManager.load(t.icon, from);
        if (data == null) {
            report.add(Diagnostic.warning(Diagnostic.Category.ITEM_REFERENCE, src, "icon",
                    "zasob " + t.icon + " nie istnieje - gra narysuje ikone zastepcza"));
            return;
        }
        if (from[0] != null && from[0].startsWith("pack:")) return;     // plik paczki sprawdza AssetValidator
        try {
            ResourceManager.decodeImage(data);
        } catch (IOException | RuntimeException e) {
            report.add(Diagnostic.error(Diagnostic.Category.ITEM_REFERENCE, src, "icon",
                    "ikona " + t.icon + " (" + from[0] + ") jest uszkodzona: " + e.getMessage()));
        }
    }

    private static Properties classpathLang(String code) {
        Properties p = new Properties();
        try (InputStream in = DataValidator.class.getResourceAsStream("/lang/" + code + ".properties")) {
            if (in != null) p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException ignored) { }
        return p;
    }

    private static Properties modLangFile(Path modDir, String code) {
        Properties p = new Properties();
        Path f = SafeFiles.resolveSafe(modDir, "localization/" + code + ".properties");
        if (f == null || !Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) return p;
        try {
            p.load(new InputStreamReader(new java.io.ByteArrayInputStream(SafeFiles.readLimited(f, 256 * 1024)), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException ignored) { /* blad zgloszony juz przy wczytaniu moda */ }
        return p;
    }

    // ------------------------------------------------------------ index.json

    /** Pliki *.json w katalogu przedmiotow bazowych, ktorych nie ma w index.json, nie zostana wczytane przez gre. */
    static void checkBaseIndexCoverage(Path dir, ValidationReport report) {
        Path index = dir.resolve("index.json");
        if (!Files.isRegularFile(index)) {
            report.add(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, dir.toString(), "", "brak index.json"));
            return;
        }
        Set<String> listed = new HashSet<>();
        try {
            listed.addAll(ItemRegistry.readIndex(SafeFiles.readString(index, 64 * 1024), "index.json", new ArrayList<>()));
        } catch (IOException | Json.JsonException e) {
            return;     // blad zgloszony juz przez rejestr (ta sama zawartosc w classpath)
        }
        for (Path f : SafeFiles.files(dir, ".json", 5000)) {
            String name = dir.relativize(f).toString().replace('\\', '/');
            if (name.equals("index.json")) continue;
            String stem = name.substring(0, name.length() - ".json".length());
            if (!listed.contains(stem))
                report.add(Diagnostic.warning(Diagnostic.Category.ITEM_REGISTRY, "src/main/resources/data/summit/items/" + name, "",
                        "plik nie jest wymieniony w index.json - gra go nie wczyta"));
        }
    }
}
