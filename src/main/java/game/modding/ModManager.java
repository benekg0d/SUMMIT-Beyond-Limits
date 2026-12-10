package game.modding;

import game.Lang;
import game.Log;
import game.SaveGame;
import game.Version;
import game.items.ItemRegistry;
import game.items.ItemSource;
import game.util.Diagnostic;
import game.util.GameDirs;
import game.util.Json;
import game.util.SafeFiles;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mody danych (0.3.2): katalog {@code mods/<id>/} z {@code mod.json}, {@code data/items/*.json},
 * {@code assets/...} i {@code localization/*.properties}. Mod NIGDY nie uruchamia kodu - to wylacznie
 * dane i zasoby; kazdy plik jest walidowany, a uszkodzony mod nie moze przewrocic gry.
 * Kolejnosc ladowania: lista w {@code config/mods.json}; zaleznosci zawsze przed zaleznym modem.
 * <p>
 * 0.3.3: pelna walidacja manifestu ({@link ModInfo#issues}); mod z bledem pociaga za soba wszystkie mody,
 * ktore od niego zaleza (takze po konflikcie i cyklu), a przyczyna wskazuje wlasciwy mod.
 */
public final class ModManager {
    private ModManager() {}

    public static final int MOD_FORMAT = 1;
    /** Obslugiwana wersja schematu mod.json. */
    public static final int MANIFEST_SCHEMA = 1;
    public static final int MAX_ITEMS_PER_MOD = 1000;
    private static final long MAX_MANIFEST = 64 * 1024, MAX_ITEM_FILE = 64 * 1024, MAX_LANG_FILE = 256 * 1024;
    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList("summit", "user", "minecraft", "java", "base"));
    /** Pola mod.json opisane w docs/MODDING.md. Inne sa ignorowane z ostrzezeniem. */
    public static final Set<String> MANIFEST_FIELDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "schemaVersion", "id", "name", "version", "author", "description", "modFormat", "supportedGameVersions", "dependencies", "conflicts")));
    private static final Pattern MOD_ID = Pattern.compile("[a-z0-9_]{2,32}");
    /** Wersja moda / minVersion: 1, 1.2, 1.2.3, 1.2.3-beta, 1.0+build. */
    private static final Pattern VERSION = Pattern.compile("[0-9]+(\\.[0-9]+){0,3}([-+][0-9A-Za-z.\\-]{1,32})?");
    /** Wzorzec wersji gry: "*", "0.3.2", "0.3.*". */
    private static final Pattern GAME_VERSION = Pattern.compile("\\*|[0-9]+(\\.[0-9]+){0,3}(\\.\\*)?");

    private static final List<ModInfo> MODS = new ArrayList<>();
    private static boolean safeMode;

    public static List<ModInfo> mods() { return new ArrayList<>(MODS); }
    public static boolean safeMode() { return safeMode; }

    public static synchronized List<Map<String, Object>> requiredMods() {
        List<Map<String, Object>> l = new ArrayList<>();
        for (ModInfo m : MODS) if (m.active()) l.add(Json.obj("id", m.id, "version", m.version, "name", m.name));
        return l;
    }

    public static synchronized boolean isLoaded(String id) {
        for (ModInfo m : MODS) if (m.active() && m.id.equals(id)) return true;
        return false;
    }

    /** Wszystkie komunikaty wszystkich modow (do menu i walidatora). */
    public static synchronized List<Diagnostic> issues() {
        List<Diagnostic> l = new ArrayList<>();
        for (ModInfo m : MODS) l.addAll(m.allIssues());
        return l;
    }

    // ------------------------------------------------------------ konfiguracja (config/mods.json)

    private static Path configFile() { return GameDirs.config().resolve("mods.json"); }

    /** Lista id w kolejnosci ladowania; wylaczone w {@code disabled}. */
    private static List<String> readOrder(Set<String> disabledOut) {
        List<String> order = new ArrayList<>();
        try {
            if (Files.isRegularFile(configFile())) {
                Json.Obj o = new Json.Obj(Json.parseObject(SafeFiles.readString(configFile(), MAX_MANIFEST)));
                for (Object x : o.list("order")) if (x instanceof String) order.add((String) x);
                for (Object x : o.list("disabled")) if (x instanceof String) disabledOut.add((String) x);
            }
        } catch (IOException | Json.JsonException e) {
            Log.warn("config/mods.json: " + e.getMessage() + " - uzyto ustawien domyslnych");
        }
        return order;
    }

    private static void writeConfig() {
        List<Object> order = new ArrayList<>(), disabled = new ArrayList<>();
        for (ModInfo m : MODS) {
            order.add(m.id);
            if (m.state == ModInfo.State.DISABLED) disabled.add(m.id);
        }
        try {
            SafeFiles.atomicWriteString(configFile(), Json.write(Json.obj("schemaVersion", 1, "order", order, "disabled", disabled)));
        } catch (IOException e) {
            Log.warn("Nie mozna zapisac config/mods.json: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------ skan i rozwiazanie

    /** Skanuje katalog mods/ i ustala, ktore mody sa aktywne. Nie ladowuje jeszcze danych. */
    public static synchronized void scan(boolean forceSafeMode) {
        scan(GameDirs.mods(), forceSafeMode);
    }

    public static synchronized void scan(Path modsDir, boolean forceSafeMode) {
        MODS.clear();
        safeMode = forceSafeMode;
        Set<String> disabled = new HashSet<>();
        List<String> order = readOrder(disabled);
        Map<String, ModInfo> byId = new LinkedHashMap<>();
        for (Path d : SafeFiles.subdirs(modsDir)) {
            ModInfo m = new ModInfo();
            m.dir = d;
            m.id = d.getFileName().toString();
            m.name = m.id;
            try {
                readManifest(d, m);
            } catch (IOException | Json.JsonException e) {
                fail(m, Diagnostic.Category.MOD_VALIDATION, "", "mod.json: " + e.getMessage());
            }
            if (m.state == ModInfo.State.ERROR) {
                MODS.add(m);
                continue;
            }
            if (byId.containsKey(m.id)) {
                fail(m, Diagnostic.Category.MOD_VALIDATION, "id", "konflikt: mod o id \"" + m.id + "\" juz istnieje (" + byId.get(m.id).dir.getFileName() + ")");
                MODS.add(m);
                continue;
            }
            byId.put(m.id, m);
            MODS.add(m);
        }
        // kolejnosc: najpierw z config, potem reszta alfabetycznie
        List<ModInfo> sorted = new ArrayList<>();
        for (String id : order) { ModInfo m = byId.get(id); if (m != null && !sorted.contains(m)) sorted.add(m); }
        for (ModInfo m : MODS) if (!sorted.contains(m)) sorted.add(m);
        MODS.clear();
        MODS.addAll(sorted);

        for (ModInfo m : MODS) {
            if (m.state == ModInfo.State.ERROR) continue;
            if (safeMode) { m.state = ModInfo.State.SAFE_MODE; m.reason = "tryb awaryjny (bez modow)"; continue; }
            if (disabled.contains(m.id)) { m.state = ModInfo.State.DISABLED; m.reason = "wylaczony przez gracza"; continue; }
            if (!compatible(m)) {
                fail(m, Diagnostic.Category.MOD_VALIDATION, "supportedGameVersions", "niezgodna wersja gry (mod: " + m.gameVersions + ", gra: " + Version.GAME + ")");
                continue;
            }
            m.state = ModInfo.State.LOADED;
        }
        resolveDependencies(byId);
        resolveConflicts();
        resolveDependencies(byId);         // mody zalezne od moda wylaczonego przez konflikt
        orderByDependencies();
        Log.info("Mody: znaleziono " + MODS.size() + ", aktywnych " + requiredMods().size() + (safeMode ? " (tryb awaryjny)" : ""));
    }

    private static void fail(ModInfo m, Diagnostic.Category cat, String field, String why) {
        m.fail(field, why);
        Diagnostic d = Diagnostic.error(cat, m.manifestSource(), field, why);
        m.issues.add(d);
        Log.diag(d);
    }

    private static void issue(ModInfo m, Diagnostic d) {
        m.issues.add(d);
        if (d.level != Diagnostic.Level.INFO) Log.diag(d);
    }

    static boolean compatible(ModInfo m) {
        if (m.gameVersions.isEmpty()) return true;
        for (String p : m.gameVersions) {
            if (p.equals("*") || p.equals(Version.GAME)) return true;
            if (p.endsWith("*") && Version.GAME.startsWith(p.substring(0, p.length() - 1))) return true;
        }
        return false;
    }

    /**
     * Wylacza (ERROR) aktywne mody z brakujaca, wylaczona, bledna lub zbyt stara zaleznoscia - do punktu stalego,
     * wiec bledy przenosza sie na cale lancuchy zaleznosci.
     */
    private static void resolveDependencies(Map<String, ModInfo> byId) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ModInfo m : MODS) {
                if (!m.active()) continue;
                for (ModInfo.Dependency d : m.dependencies) {
                    ModInfo dep = byId.get(d.id);
                    String why = null;
                    if (dep == null) why = "brak wymaganego moda \"" + d.id + "\" (nie istnieje)";
                    else if (dep.state == ModInfo.State.DISABLED) why = "wymagany mod \"" + d.id + "\" jest wylaczony";
                    else if (dep.state == ModInfo.State.ERROR) why = "wymagany mod \"" + d.id + "\" ma blad: " + dep.reason;
                    else if (!dep.active()) why = "brak wymaganego moda \"" + d.id + "\" (nie jest zaladowany)";
                    else if (!d.minVersion.isEmpty() && compareVersions(dep.version, d.minVersion) < 0)
                        why = "wymaga moda \"" + d.id + "\" w wersji >= " + d.minVersion + " (jest " + dep.version + ")";
                    if (why != null) {
                        fail(m, Diagnostic.Category.MOD_DEPENDENCY, "dependencies", why);
                        changed = true;
                        break;
                    }
                }
            }
        }
    }

    /**
     * Mod deklarujacy konflikt z aktywnym modem sam przechodzi w stan ERROR. Decyzja zapada na podstawie
     * migawki aktywnych modow, wiec nie zalezy od kolejnosci (dwa mody deklarujace konflikt nawzajem - oba wylaczone).
     */
    private static void resolveConflicts() {
        Set<String> activeIds = new HashSet<>();
        for (ModInfo m : MODS) if (m.active()) activeIds.add(m.id);
        for (ModInfo m : MODS) {
            if (!m.active()) continue;
            for (String c : m.conflicts) {
                if (!c.equals(m.id) && activeIds.contains(c)) {
                    fail(m, Diagnostic.Category.MOD_DEPENDENCY, "conflicts", "konflikt z modem \"" + c + "\"");
                    break;
                }
            }
        }
    }

    /**
     * Sortuje topologicznie: zaleznosci przed modami, ktore ich wymagaja (zachowujac kolejnosc z config tam, gdzie to mozliwe).
     * Mody, ktorych nie da sie umiescic, leza w cyklu albo zaleza od moda w cyklu - oba przypadki daja ERROR z opisem.
     */
    private static void orderByDependencies() {
        List<ModInfo> result = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        List<ModInfo> pending = new ArrayList<>(MODS);
        boolean progress = true;
        while (!pending.isEmpty() && progress) {
            progress = false;
            for (ModInfo m : new ArrayList<>(pending)) {
                boolean ready = true;
                if (m.active()) for (ModInfo.Dependency d : m.dependencies) if (!placed.contains(d.id)) { ready = false; break; }
                if (ready) { result.add(m); placed.add(m.id); pending.remove(m); progress = true; }
            }
        }
        if (!pending.isEmpty()) {
            Map<String, ModInfo> stuck = new LinkedHashMap<>();
            for (ModInfo m : pending) stuck.put(m.id, m);
            Map<ModInfo, String> why = new LinkedHashMap<>();
            for (ModInfo m : pending) {
                List<String> cycle = findCycle(m, stuck);
                if (cycle != null) why.put(m, "cykliczna zaleznosc: " + String.join(" -> ", cycle));
            }
            for (ModInfo m : pending) {
                if (why.containsKey(m)) continue;
                String dep = "";
                for (ModInfo.Dependency d : m.dependencies) if (stuck.containsKey(d.id)) { dep = d.id; break; }
                why.put(m, "wymagany mod \"" + dep + "\" jest w cyklu zaleznosci");
            }
            for (Map.Entry<ModInfo, String> e : why.entrySet()) {
                fail(e.getKey(), Diagnostic.Category.MOD_DEPENDENCY, "dependencies", e.getValue());
                result.add(e.getKey());
            }
        }
        MODS.clear();
        MODS.addAll(result);
    }

    /** Sciezka cyklu zaczynajaca i konczaca sie na {@code start} (np. [a, b, a]) albo null. Tylko w obrebie {@code graph}. */
    private static List<String> findCycle(ModInfo start, Map<String, ModInfo> graph) {
        Deque<String> path = new ArrayDeque<>();
        return dfs(start, start.id, graph, path, new HashSet<>());
    }

    private static List<String> dfs(ModInfo cur, String target, Map<String, ModInfo> graph, Deque<String> path, Set<String> visited) {
        path.addLast(cur.id);
        for (ModInfo.Dependency d : cur.dependencies) {
            if (d.id.equals(target)) {
                List<String> l = new ArrayList<>(path);
                l.add(target);
                return l;
            }
            ModInfo next = graph.get(d.id);
            if (next != null && visited.add(d.id)) {
                List<String> r = dfs(next, target, graph, path, visited);
                if (r != null) return r;
            }
        }
        path.removeLast();
        return null;
    }

    static int compareVersions(String a, String b) {
        String[] x = a.split("[.\\-+]"), y = b.split("[.\\-+]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return Long.compare(p, q);
        }
        return 0;
    }

    private static long num(String s) {
        try { return Long.parseLong(s.replaceAll("\\D", "")); } catch (NumberFormatException e) { return 0; }
    }

    /**
     * Czyta i waliduje mod.json. Bledy (mod nie zostanie zaladowany) i ostrzezenia trafiaja do {@link ModInfo#issues};
     * pierwszy blad staje sie przyczyna stanu ERROR. Brak pliku / zly JSON - wyjatek.
     */
    static void readManifest(Path dir, ModInfo m) throws IOException {
        Path f = SafeFiles.resolveSafe(dir, "mod.json");
        if (f == null) throw new IOException("niebezpieczna sciezka (dowiazanie symboliczne)");
        if (!Files.isRegularFile(f)) throw new IOException("brak mod.json");
        Map<String, Object> root = Json.parseObject(SafeFiles.readString(f, MAX_MANIFEST));
        Json.Obj o = new Json.Obj(root);
        String src = m.manifestSource();
        List<Diagnostic> found = new ArrayList<>();

        for (String k : root.keySet())
            if (!MANIFEST_FIELDS.contains(k)) found.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, k, "nieznane pole (ignorowane; zob. docs/MODDING.md)"));

        Object sv = root.get("schemaVersion");
        if (sv == null) found.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, "schemaVersion", "brak pola (przyjeto " + MANIFEST_SCHEMA + ")"));
        else if (!Json.isInt(sv) || ((Number) sv).intValue() != MANIFEST_SCHEMA)
            found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "schemaVersion", "nieobslugiwana wersja schematu " + Json.text(sv) + " (obslugiwana " + MANIFEST_SCHEMA + ")"));

        Object idRaw = root.get("id");
        if (!(idRaw instanceof String) || !MOD_ID.matcher((String) idRaw).matches())
            found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "id", "niepoprawne id moda \"" + (idRaw == null ? "" : idRaw) + "\" (a-z, 0-9, _; 2-32 znaki)"));
        else if (RESERVED.contains(idRaw))
            found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "id", "id \"" + idRaw + "\" jest zarezerwowane"));
        else {
            m.id = (String) idRaw;
            if (!m.id.equals(dir.getFileName().toString()))
                found.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, "id", "katalog moda nazywa sie \"" + dir.getFileName() + "\", a id to \"" + m.id + "\" (zalecane mods/<id>/)"));
        }

        m.name = text(root, "name", m.id, src, found);
        m.version = text(root, "version", "0", src, found);
        if (root.containsKey("version") && !VERSION.matcher(m.version).matches())
            found.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, "version", "wersja \"" + m.version + "\" nie ma postaci liczbowej (np. 1.0.0) - porownania zaleznosci moga byc niedokladne"));
        m.author = text(root, "author", "", src, found);
        m.description = text(root, "description", "", src, found);

        Object fmt = root.get("modFormat");
        if (fmt == null) found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "modFormat", "brak wymaganego pola (obslugiwany " + MOD_FORMAT + ")"));
        else if (!Json.isInt(fmt) || ((Number) fmt).intValue() != MOD_FORMAT)
            found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "modFormat", "nieobslugiwany modFormat " + Json.text(fmt) + " (obslugiwany " + MOD_FORMAT + ")"));
        else m.modFormat = MOD_FORMAT;

        Object gv = root.get("supportedGameVersions");
        if (gv != null) {
            if (!(gv instanceof List)) found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "supportedGameVersions", "oczekiwano tablicy tekstow, jest " + Json.typeName(gv)));
            else for (Object x : (List<?>) gv) {
                if (x instanceof String && GAME_VERSION.matcher((String) x).matches()) m.gameVersions.add((String) x);
                else found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "supportedGameVersions", "niepoprawny wzorzec wersji " + Json.text(x) + " (np. \"0.3.*\" lub \"0.3.2\")"));
            }
        }

        Object deps = root.get("dependencies");
        if (deps != null) {
            if (!(deps instanceof List)) found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "dependencies", "oczekiwano tablicy obiektow, jest " + Json.typeName(deps)));
            else {
                Set<String> seen = new HashSet<>();
                for (Object x : (List<?>) deps) {
                    if (!(x instanceof Map)) { found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "dependencies", "oczekiwano obiektu {\"id\":..., \"minVersion\":...}, jest " + Json.typeName(x))); continue; }
                    Json.Obj d = new Json.Obj(x);
                    Object did = d.raw("id");
                    if (!(did instanceof String) || !MOD_ID.matcher((String) did).matches()) { found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "dependencies", "zle id zaleznosci \"" + (did == null ? "" : did) + "\"")); continue; }
                    Object mv = d.raw("minVersion");
                    String minVersion = "";
                    if (mv != null) {
                        if (!(mv instanceof String) || !VERSION.matcher((String) mv).matches()) { found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "dependencies", "zla minVersion " + Json.text(mv) + " zaleznosci \"" + did + "\" (np. \"1.2\")")); continue; }
                        minVersion = (String) mv;
                    }
                    if (did.equals(m.id)) { found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "dependencies", "mod nie moze zalezec od samego siebie")); continue; }
                    if (!seen.add((String) did)) { found.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, "dependencies", "powtorzona zaleznosc \"" + did + "\"")); continue; }
                    m.dependencies.add(new ModInfo.Dependency((String) did, minVersion));
                }
            }
        }

        Object conf = root.get("conflicts");
        if (conf != null) {
            if (!(conf instanceof List)) found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "conflicts", "oczekiwano tablicy id modow, jest " + Json.typeName(conf)));
            else for (Object x : (List<?>) conf) {
                if (!(x instanceof String) || !MOD_ID.matcher((String) x).matches()) found.add(Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, src, "conflicts", "zle id moda " + Json.text(x)));
                else if (x.equals(m.id)) found.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, "conflicts", "konflikt z samym soba (ignorowany)"));
                else if (!m.conflicts.contains(x)) m.conflicts.add((String) x);
            }
        }

        Diagnostic firstError = null;
        for (Diagnostic d : found) {
            issue(m, d);
            if (firstError == null && d.isError()) firstError = d;
        }
        if (firstError != null) m.fail(firstError.field, firstError.reason);
    }

    private static String text(Map<String, Object> root, String k, String def, String src, List<Diagnostic> out) {
        Object v = root.get(k);
        if (v == null) return def;
        if (v instanceof String) return (String) v;
        out.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, src, k, "oczekiwano tekstu, jest " + Json.typeName(v) + " (uzyto \"" + def + "\")"));
        return def;
    }

    // ------------------------------------------------------------ zastosowanie

    /** Wlacza/wylacza mod (zapis w config/mods.json); wymaga ponownego {@link #apply}. */
    public static synchronized void setEnabled(String id, boolean on) {
        for (ModInfo m : MODS) {
            if (m.id.equals(id) && (m.state == ModInfo.State.DISABLED || m.state == ModInfo.State.LOADED || m.state == ModInfo.State.ERROR || m.state == ModInfo.State.SAFE_MODE)) {
                m.state = on ? ModInfo.State.LOADED : ModInfo.State.DISABLED;
                m.reason = on ? "" : "wylaczony przez gracza";
            }
        }
        writeConfig();
    }

    /** Przesuwa mod w kolejnosci ladowania (delta -1 = wczesniej). */
    public static synchronized void move(String id, int delta) {
        for (int i = 0; i < MODS.size(); i++) {
            if (MODS.get(i).id.equals(id)) {
                int j = i + delta;
                if (j < 0 || j >= MODS.size()) return;
                ModInfo t = MODS.remove(i);
                MODS.add(j, t);
                writeConfig();
                return;
            }
        }
    }

    /** Wczytuje dane aktywnych modow (przedmioty, teksty) do rejestrow. Zwraca zrodla przedmiotow. */
    public static synchronized List<ItemSource> loadSources() {
        List<ItemSource> out = new ArrayList<>();
        for (ModInfo m : MODS) {
            if (!m.active()) continue;
            m.itemCount = 0;
            m.rejectedItems = 0;
            m.messages.clear();
            m.loadIssues.clear();
            String base = "mods/" + m.dir.getFileName() + "/";
            ItemSource src = new ItemSource(m.id, "mods/" + m.dir.getFileName());
            Path items = SafeFiles.resolveSafe(m.dir, "data/items");
            if (items != null) {
                List<Path> files = SafeFiles.files(items, ".json", MAX_ITEMS_PER_MOD + 1);
                if (files.size() > MAX_ITEMS_PER_MOD) {
                    loadIssue(m, Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, base + "data/items", "",
                            "przekroczono limit " + MAX_ITEMS_PER_MOD + " plikow przedmiotow - nadmiarowe pominieto"));
                    files = files.subList(0, MAX_ITEMS_PER_MOD);
                }
                for (Path f : files) {
                    String rel = m.dir.relativize(f).toString().replace('\\', '/');
                    if (SafeFiles.resolveSafe(m.dir, rel) == null) {
                        loadIssue(m, Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, base + rel, "", "pominieto (niebezpieczna sciezka lub dowiazanie symboliczne)"));
                        continue;
                    }
                    try {
                        src.files.put(rel, SafeFiles.readString(f, MAX_ITEM_FILE));
                    } catch (IOException e) {
                        loadIssue(m, Diagnostic.error(Diagnostic.Category.MOD_VALIDATION, base + rel, "", "nie mozna wczytac pliku: " + e.getMessage()));
                        m.rejectedItems++;
                    }
                }
                m.itemCount = src.files.size();
            }
            out.add(src);
            loadLocalization(m.dir, base, m.loadIssues);
            for (Diagnostic d : m.loadIssues) m.messages.add(d.message());
        }
        return out;
    }

    private static void loadIssue(ModInfo m, Diagnostic d) {
        m.loadIssues.add(d);
        Log.diag(d);
    }

    /** Teksty z katalogu localization/ (moda albo uzytkownika): pliki "pl.properties", "en.properties" (UTF-8). */
    public static void loadLocalization(Path dir, List<String> messages) {
        List<Diagnostic> d = new ArrayList<>();
        loadLocalization(dir, "", d);
        for (Diagnostic x : d) messages.add(x.message());
    }

    /** Jak {@link #loadLocalization(Path, List)}, z komunikatami strukturalnymi; {@code label} poprzedza sciezke w komunikatach. */
    public static void loadLocalization(Path dir, String label, List<Diagnostic> out) {
        Path loc = SafeFiles.resolveSafe(dir, "localization");
        if (loc == null || !Files.isDirectory(loc)) return;
        for (String code : Lang.CODES) {
            Path f = SafeFiles.resolveSafe(loc, code + ".properties");
            if (f == null || !Files.isRegularFile(f)) continue;
            try (InputStream in = new java.io.ByteArrayInputStream(SafeFiles.readLimited(f, MAX_LANG_FILE))) {
                Properties p = new Properties();
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                Lang.addExtra(code, p);
            } catch (IOException | IllegalArgumentException e) {
                out.add(Diagnostic.warning(Diagnostic.Category.MOD_VALIDATION, label + "localization/" + code + ".properties", "", e.getMessage()));
            }
        }
    }

    /** Katalogi zasobow aktywnych modow (do ResourceManager). */
    public static synchronized Map<String, Path> assetDirs() {
        Map<String, Path> m = new LinkedHashMap<>();
        for (ModInfo mod : MODS) {
            if (!mod.active()) continue;
            Path a = SafeFiles.resolveSafe(mod.dir, "assets");
            if (a != null && Files.isDirectory(a)) m.put(mod.id, a);
        }
        return m;
    }

    /** Podpina funkcje zapisu (wymagane mody) do SaveGame. */
    static void hookSaves() {
        SaveGame.modsSupplier = ModManager::requiredMods;
        SaveGame.modLoaded = ModManager::isLoaded;
    }

    /** Liczba przedmiotow z modow po przeladowaniu rejestru (do statystyk mod -> itemCount). */
    static void countItems() {
        Map<String, Integer> counts = new HashMap<>();
        for (game.items.ItemType t : ItemRegistry.all()) counts.merge(t.source, 1, Integer::sum);
        for (ModInfo m : MODS) {
            if (!m.active()) continue;
            int n = counts.getOrDefault(m.id, 0);
            m.rejectedItems = Math.max(0, m.itemCount - n);
            m.itemCount = n;
        }
    }
}
