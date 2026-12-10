package game.items;

import game.Log;
import game.util.Diagnostic;
import game.util.Json;
import game.util.ResourceId;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rejestr przedmiotow (0.3.2): id -> {@link ItemType}. Zasoby bazowe leza w classpath
 * ({@code /data/summit/items/*.json}, lista w index.json); dodatkowe zrodla (mody, katalog uzytkownika)
 * dolacza {@link #reload}. Konflikty id: wygrywa zrodlo wczesniejsze (baza, potem mody wg kolejnosci ladowania).
 * <p>
 * 0.3.3: komunikaty sa przechowywane jako {@link Diagnostic} ({@link #issues()}); {@link #diagnostics()} zwraca
 * ich postac tekstowa (menu "Dane gry").
 */
public final class ItemRegistry {
    private ItemRegistry() {}

    public static final String BASE_DIR = "/data/summit/items/";
    public static final String BASE_INDEX = BASE_DIR + "index.json";
    private static final String BASE_INDEX_SOURCE = "classpath:data/summit/items/index.json";

    private static final Map<String, ItemType> HANDLES = new LinkedHashMap<>();     // wszystkie uchwyty (takze brakujace)
    private static final Map<String, ItemType> LEGACY = new HashMap<>();
    /** Komunikaty z wczytania listy bazowej (stale do ponownego uruchomienia gry). */
    private static final List<Diagnostic> BASE_DIAG = new ArrayList<>();
    /** Komunikaty z ostatniego {@link #applySources}. */
    private static final List<Diagnostic> DIAG = new ArrayList<>();
    /** id -> plik, z ktorego pochodzi przyjeta definicja (do komunikatow o odwolaniach). */
    private static final Map<String, String> FROM = new HashMap<>();
    private static ItemSource base;
    private static boolean baseLoaded;
    private static final int MAX_ITEM_BYTES = 64 * 1024;

    /** Uchwyt przedmiotu bazowego summit:&lt;path&gt; (wywolywane przez stale w ItemType). */
    static synchronized ItemType core(String path) {
        return handle(ResourceId.of("summit", path));
    }

    private static ItemType handle(ResourceId id) {
        ItemType t = HANDLES.get(id.toString());
        if (t == null) {
            t = new ItemType(id);           // uwaga: pierwsze uzycie ItemType uruchamia jego static init, ktory wola core()
            ItemType again = HANDLES.get(id.toString());
            if (again != null) return again;
            HANDLES.put(id.toString(), t);
        }
        return t;
    }

    // ------------------------------------------------------------ ladowanie

    /** Wczytuje zasoby bazowe z classpath (jednorazowo). */
    static synchronized void loadBase() {
        if (baseLoaded) return;
        baseLoaded = true;
        try {
            Class.forName(ItemType.class.getName(), true, ItemRegistry.class.getClassLoader());   // stale bazowe musza istniec przed wczytaniem
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
        base = new ItemSource("summit", "classpath:data/summit/items");
        try (InputStream in = ItemRegistry.class.getResourceAsStream(BASE_INDEX)) {
            if (in == null) throw new IOException("brak pliku");
            List<String> names = readIndex(new String(in.readNBytes(MAX_ITEM_BYTES), StandardCharsets.UTF_8), BASE_INDEX_SOURCE, BASE_DIAG);
            for (String n : names) {
                String file = n + ".json";
                try (InputStream f = ItemRegistry.class.getResourceAsStream(BASE_DIR + file)) {
                    if (f == null) {
                        baseIssue(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, BASE_INDEX_SOURCE, "items", "brak zasobu bazowego " + file));
                        continue;
                    }
                    base.files.put(file, new String(f.readNBytes(MAX_ITEM_BYTES), StandardCharsets.UTF_8));
                }
            }
        } catch (IOException | Json.JsonException e) {
            baseIssue(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, BASE_INDEX_SOURCE, "", "nie mozna wczytac listy przedmiotow bazowych: " + e.getMessage()));
        }
        applySources(Collections.emptyList());
    }

    private static void baseIssue(Diagnostic d) {
        BASE_DIAG.add(d);
        Log.diag(d);
    }

    /**
     * Parsuje i waliduje index.json listy przedmiotow ({@code {"schemaVersion":1,"items":["nazwa", ...]}}).
     * Zwraca poprawne nazwy plikow (bez .json) w kolejnosci, bez duplikatow; problemy dopisuje do {@code out}.
     */
    public static List<String> readIndex(String json, String source, List<Diagnostic> out) {
        Map<String, Object> idx = Json.parseObject(json);
        Json.Obj o = new Json.Obj(idx);
        Object sv = idx.get("schemaVersion");
        if (sv == null) out.add(Diagnostic.warning(Diagnostic.Category.ITEM_REGISTRY, source, "schemaVersion", "brak pola (przyjeto 1)"));
        else if (!Json.isInt(sv) || ((Number) sv).intValue() != 1)
            out.add(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, source, "schemaVersion", "nieobslugiwana wersja " + Json.text(sv) + " (obslugiwana 1)"));
        Object items = idx.get("items");
        List<String> names = new ArrayList<>();
        if (!(items instanceof List)) {
            out.add(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, source, "items", "oczekiwano tablicy nazw plikow, jest " + Json.typeName(items)));
            return names;
        }
        Set<String> seen = new HashSet<>();
        for (Object n : o.list("items")) {
            if (!(n instanceof String) || !((String) n).matches("[a-z0-9_]{1,64}"))
                out.add(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, source, "items", "niepoprawna nazwa pliku " + Json.text(n) + " (a-z, 0-9, _; bez .json)"));
            else if (!seen.add((String) n))
                out.add(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, source, "items", "powtorzona nazwa \"" + n + "\""));
            else names.add((String) n);
        }
        return names;
    }

    /** Przeladowuje rejestr: baza + podane zrodla (w kolejnosci priorytetu). Bezpieczne do wielokrotnego wywolania. */
    public static synchronized void reload(List<ItemSource> extra) {
        loadBase();
        applySources(extra);
    }

    private static void applySources(List<ItemSource> extra) {
        DIAG.clear();
        List<ItemSource> all = new ArrayList<>();
        if (base != null) all.add(base);
        all.addAll(extra);
        Map<String, ItemDefinition> accepted = new LinkedHashMap<>();
        Map<String, String> from = new HashMap<>();
        for (ItemSource src : all) {
            for (Map.Entry<String, String> f : src.files.entrySet()) {
                String where = src.label + "/" + f.getKey();
                ItemLoader.Result r = ItemLoader.parse(f.getValue(), where, src.owner);
                for (Diagnostic d : r.issues) report(d);
                if (!r.ok()) {
                    report(Diagnostic.info(Diagnostic.Category.ITEM_VALIDATION, where, "", "przedmiot odrzucony (liczba bledow: " + r.errors.size() + ")"));
                    continue;
                }
                String id = r.def.id.toString();
                if (accepted.containsKey(id)) {
                    report(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, where, "id",
                            "konflikt id " + id + ": definicja ignorowana (juz zdefiniowany w " + from.get(id) + ")"));
                    continue;
                }
                accepted.put(id, r.def);
                from.put(id, where);
            }
        }
        FROM.clear();
        FROM.putAll(from);
        LEGACY.clear();
        // uchwyty, ktorych juz nie ma w definicjach (np. wylaczony mod) -> "nieznane" (dane w ekwipunku zostaja)
        for (Map.Entry<String, ItemType> h : HANDLES.entrySet()) {
            if (!accepted.containsKey(h.getKey())) h.getValue().markMissing();
        }
        for (ItemDefinition d : accepted.values()) {
            ItemType t = handle(d.id);
            t.apply(d);
            if (!d.id.namespace.equals("summit")) continue;
            for (String l : d.legacyNames) {
                ItemType prev = LEGACY.get(l);
                if (prev != null && prev != t) {
                    report(Diagnostic.error(Diagnostic.Category.ITEM_REGISTRY, from.get(d.id.toString()), "legacyNames",
                            "nazwa legacy " + l + " jest juz przypisana do " + prev.id + " (pierwsza definicja wygrywa)"));
                    continue;
                }
                LEGACY.put(l, t);
            }
        }
        Log.info("Rejestr przedmiotow: " + accepted.size() + " definicji, " + errorCount() + " bledow, "
                + Diagnostic.count(issues(), Diagnostic.Level.WARNING) + " ostrzezen");
    }

    private static void report(Diagnostic d) {
        DIAG.add(d);
        if (d.level != Diagnostic.Level.INFO) Log.diag(d);
    }

    // ------------------------------------------------------------ dostep

    /** Zdefiniowany przedmiot o danym id albo null. */
    public static synchronized ItemType get(String id) {
        loadBase();
        ResourceId r = ResourceId.parse(id);
        if (r == null) return null;
        ItemType t = HANDLES.get(r.toString());
        return t != null && t.isDefined() ? t : null;
    }

    /** Jak {@link #get}, ale dla nieznanego (poprawnego) id zwraca przedmiot "nieznany" z zachowanym id. Null tylko dla zlego id. */
    public static synchronized ItemType getOrMissing(String id) {
        loadBase();
        ResourceId r = ResourceId.parse(id);
        if (r == null) return null;
        ItemType t = HANDLES.get(r.toString());
        if (t == null) {
            t = new ItemType(r);
            t.markMissing();
            HANDLES.put(r.toString(), t);
        }
        return t;
    }

    /** Stare nazwy z 0.3.1 (np. ICE_AXE) albo id. */
    public static synchronized ItemType byName(String name) {
        loadBase();
        if (name == null) return null;
        ItemType t = LEGACY.get(name);
        return t != null ? t : get(name);
    }

    /** Zdefiniowane przedmioty (bez "nieznanych"), w kolejnosci rejestracji. */
    public static synchronized Collection<ItemType> all() {
        loadBase();
        List<ItemType> l = new ArrayList<>();
        for (ItemType t : HANDLES.values()) if (t.isDefined()) l.add(t);
        return l;
    }

    /** Plik, z ktorego wczytano definicje przedmiotu (np. "mods/x/data/items/a.json"), albo id, gdy nieznany. */
    public static synchronized String sourceFile(ItemType t) {
        String f = FROM.get(t.id.toString());
        return f != null ? f : t.id.toString();
    }

    /** Komunikaty walidacji (lista bazowa + ostatnie przeladowanie). */
    public static synchronized List<Diagnostic> issues() {
        List<Diagnostic> l = new ArrayList<>(BASE_DIAG);
        l.addAll(DIAG);
        return l;
    }

    /** Tekstowa postac {@link #issues()} (menu "Dane gry", zgodnosc z 0.3.2). */
    public static synchronized List<String> diagnostics() {
        List<String> l = new ArrayList<>();
        for (Diagnostic d : issues()) l.add(d.toString());
        return l;
    }

    public static synchronized int errorCount() {
        return Diagnostic.count(BASE_DIAG, Diagnostic.Level.ERROR) + Diagnostic.count(DIAG, Diagnostic.Level.ERROR);
    }
}
