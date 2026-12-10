package game.save;

import game.Log;
import game.util.GameDirs;
import game.util.Json;
import game.util.SafeFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Niskopoziomowy magazyn zapisow: katalog {@code saves/<id>/} z kilkoma plikami JSON.
 * <ul>
 * <li>Spojnosc: kazdy dokument niesie numer {@code generation}; {@code metadata.json} zapisywany jest OSTATNI
 *     i zawiera generacje oraz sumy SHA-256 plikow. Wczytanie weryfikuje wszystko - polowiczny zapis
 *     (np. przerwany prad) jest wykrywany.</li>
 * <li>Zapis atomowy: pliki ida najpierw do {@code .staging}, potem sa przenoszone atomowo.</li>
 * <li>Kopie: przed nadpisaniem poprzedni komplet trafia do {@code backups/gen-N} (ostatnie {@value #KEEP_BACKUPS}).</li>
 * <li>Odzyskiwanie: gdy biezacy komplet jest niespojny/uszkodzony, wczytywana jest najnowsza dobra kopia.</li>
 * </ul>
 */
public final class SaveStore {
    private SaveStore() {}

    public static final int KEEP_BACKUPS = 5;
    public static final long MAX_DOC_BYTES = 32L * 1024 * 1024;
    public static final String META = "metadata.json";
    /** Dokumenty wchodzace w sklad zapisu (poza metadata.json). */
    public static final String[] DOCS = {"world.json", "player.json", "inventory.json", "equipment.json", "camps.json", "dropped_items.json", "mods.json"};

    public enum Status { OK, RECOVERED, CORRUPT }

    /** Wynik wczytania kompletu dokumentow. */
    public static final class Loaded {
        public Status status = Status.OK;
        public final Map<String, Json.Obj> docs = new LinkedHashMap<>();
        public Json.Obj meta;
        public String recoveredFrom;
        public final List<String> problems = new ArrayList<>();
    }

    /** Skrot informacji o zapisie do listy w menu. */
    public static final class Info {
        public String id;
        public String name = "?";
        public String savedAt = "";
        public float playTime;
        public int altitude;
        public String gameVersion = "?";
        public int worldGen;
        public long generation;
        public Status status = Status.OK;
        public String error;
        public Path dir;
        public List<String> requiredMods = new ArrayList<>();
        /** Czy zapis ma miniature {@code thumbnail.png} (0.3.4). */
        public boolean hasThumbnail;
    }

    public static Path dir(String id) { return GameDirs.saves().resolve(id); }

    static boolean validId(String id) { return id != null && id.matches("[A-Za-z0-9_-]{1,64}"); }

    // ------------------------------------------------------------ lista / tworzenie / zmiana nazwy / usuwanie

    public static List<Info> list() { return list(GameDirs.saves()); }

    public static List<Info> list(Path root) {
        List<Info> out = new ArrayList<>();
        for (Path d : SafeFiles.subdirs(root)) {
            String id = d.getFileName().toString();
            if (!validId(id) || id.startsWith(".")) continue;
            out.add(info(id, d));
        }
        out.sort(Comparator.comparing((Info i) -> i.savedAt).reversed());
        return out;
    }

    public static Info info(String id, Path d) {
        Info i = new Info();
        i.id = id;
        i.dir = d;
        i.name = id;
        i.hasThumbnail = Thumbnail.exists(d);
        try {
            Json.Obj m = new Json.Obj(Json.parseObject(SafeFiles.readString(d.resolve(META), 1 << 20)));
            i.name = m.str("name", id);
            i.savedAt = m.str("savedAt", "");
            i.playTime = m.flt("playTimeSec", 0f);
            i.altitude = m.integer("altitudeM", 0);
            i.gameVersion = m.str("gameVersion", "?");
            i.worldGen = m.integer("worldGen", 0);
            i.generation = m.lng("generation", 0);
            for (Object o : m.list("requiredMods")) {
                Json.Obj mo = new Json.Obj(o);
                i.requiredMods.add(mo.str("id", "?") + " " + mo.str("version", ""));
            }
        } catch (IOException | Json.JsonException e) {
            i.status = Status.CORRUPT;
            i.error = "metadata.json: " + e.getMessage();
            if (!backupGens(d).isEmpty()) { i.status = Status.RECOVERED; i.error += " (jest kopia zapasowa)"; }
        }
        return i;
    }

    /** Zwraca wolny identyfikator expedition_NNN (nie tworzy katalogu). */
    public static String freshId() { return freshId(GameDirs.saves()); }

    public static String freshId(Path root) {
        for (int n = 1; n < 100000; n++) {
            String id = String.format("expedition_%03d", n);
            if (!Files.exists(root.resolve(id))) return id;
        }
        throw new IllegalStateException("Brak wolnego identyfikatora zapisu");
    }

    public static boolean rename(String id, String newName) {
        if (!validId(id)) return false;
        Path m = dir(id).resolve(META);
        try {
            Map<String, Object> meta = Json.parseObject(SafeFiles.readString(m, 1 << 20));
            String n = newName == null ? "" : newName.trim();
            if (n.isEmpty() || n.length() > 60) return false;
            meta.put("name", n);
            SafeFiles.atomicWriteString(m, Json.write(meta));
            return true;
        } catch (IOException | Json.JsonException e) {
            Log.warn("Zmiana nazwy zapisu nieudana: " + e.getMessage());
            return false;
        }
    }

    public static boolean delete(String id) {
        if (!validId(id)) return false;
        Path d = dir(id);
        if (!SafeFiles.isInside(GameDirs.saves(), d)) return false;
        try {
            SafeFiles.deleteRecursive(d);
            return true;
        } catch (IOException e) {
            Log.warn("Usuwanie zapisu nieudane: " + e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------ zapis

    /**
     * Zapisuje komplet dokumentow zapisu. {@code docs}: nazwa pliku -> zawartosc (bez pola generation).
     * Zwraca numer nowej generacji.
     */
    public static synchronized long write(Path d, Map<String, Map<String, Object>> docs, Map<String, Object> meta) throws IOException {
        return write(d, docs, meta, null);
    }

    /**
     * Jak {@link #write(Path, Map, Map)}, plus miniatura PNG ({@code thumbnail.png}, 0.3.4). Miniatura jest zapisywana
     * atomowo przed zatwierdzeniem metadata.json, ale nie wchodzi do sum kontrolnych (jej uszkodzenie nie blokuje
     * wczytania). {@code thumbnailPng == null} - poprzednia miniatura zostaje.
     */
    public static synchronized long write(Path d, Map<String, Map<String, Object>> docs, Map<String, Object> meta, byte[] thumbnailPng) throws IOException {
        Files.createDirectories(d);
        long prevGen = 0;
        boolean hadPrev = false;
        Path metaFile = d.resolve(META);
        if (Files.exists(metaFile)) {
            try {
                prevGen = new Json.Obj(Json.parseObject(SafeFiles.readString(metaFile, 1 << 20))).lng("generation", 0);
                hadPrev = true;
            } catch (IOException | Json.JsonException ignored) { /* uszkodzony - nadpiszemy, kopie zostaja */ }
        }
        long gen = prevGen + 1;
        Path stage = d.resolve(".staging");
        SafeFiles.deleteRecursive(stage);
        Files.createDirectories(stage);
        Map<String, Object> files = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> e : docs.entrySet()) {
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("generation", gen);
            doc.putAll(e.getValue());
            doc.put("generation", gen);
            byte[] bytes = Json.write(doc).getBytes(StandardCharsets.UTF_8);
            Files.write(stage.resolve(e.getKey()), bytes);
            files.put(e.getKey(), Json.obj("sha256", SafeFiles.sha256(bytes), "size", bytes.length));
        }
        Map<String, Object> m = new LinkedHashMap<>(meta);
        m.put("generation", gen);
        m.put("files", files);
        if (thumbnailPng != null && thumbnailPng.length > Thumbnail.MAX_BYTES) thumbnailPng = null;   // nie powinno sie zdarzyc (320x180)
        if (thumbnailPng != null) {
            Files.write(stage.resolve(Thumbnail.FILE), thumbnailPng);
            m.put("thumbnail", Json.obj("file", Thumbnail.FILE, "generation", gen));
        } else if (Files.isRegularFile(d.resolve(Thumbnail.FILE))) {
            m.put("thumbnail", Json.obj("file", Thumbnail.FILE, "generation", thumbGeneration(metaFile, prevGen)));
        }
        // kopia poprzedniego kompletu (tylko gdy byl poprawny)
        if (hadPrev) backupCurrent(d, prevGen);
        for (String name : docs.keySet()) move(stage.resolve(name), d.resolve(name));
        if (thumbnailPng != null) move(stage.resolve(Thumbnail.FILE), d.resolve(Thumbnail.FILE));
        SafeFiles.atomicWriteString(metaFile, Json.write(m));      // metadata.json na koncu = punkt zatwierdzenia
        SafeFiles.deleteRecursive(stage);
        pruneBackups(d);
        return gen;
    }

    /** Generacja, z ktorej pochodzi obecna miniatura (z poprzedniego metadata.json), albo 0. */
    private static long thumbGeneration(Path metaFile, long fallback) {
        try {
            Json.Obj m = new Json.Obj(Json.parseObject(SafeFiles.readString(metaFile, 1 << 20)));
            return m.obj("thumbnail").lng("generation", fallback);
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void backupCurrent(Path d, long gen) {
        Path b = d.resolve("backups").resolve("gen-" + gen);
        try {
            if (Files.exists(b)) SafeFiles.deleteRecursive(b);
            Files.createDirectories(b);
            for (String n : new String[]{META, "world.json", "player.json", "inventory.json", "equipment.json", "camps.json", "dropped_items.json", "mods.json", Thumbnail.FILE}) {
                Path src = d.resolve(n);
                if (Files.isRegularFile(src)) Files.copy(src, b.resolve(n), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Log.warn("Kopia zapasowa zapisu nieudana: " + e.getMessage());
        }
    }

    private static List<Long> backupGens(Path d) {
        List<Long> gens = new ArrayList<>();
        for (Path p : SafeFiles.subdirs(d.resolve("backups"))) {
            String n = p.getFileName().toString();
            if (n.startsWith("gen-")) {
                try { gens.add(Long.parseLong(n.substring(4))); } catch (NumberFormatException ignored) { }
            }
        }
        gens.sort(Comparator.reverseOrder());
        return gens;
    }

    private static void pruneBackups(Path d) {
        List<Long> gens = backupGens(d);
        for (int i = KEEP_BACKUPS; i < gens.size(); i++) {
            try { SafeFiles.deleteRecursive(d.resolve("backups").resolve("gen-" + gens.get(i))); } catch (IOException ignored) { }
        }
    }

    // ------------------------------------------------------------ odczyt

    /** Wczytuje i weryfikuje komplet; przy bledzie probuje kopii zapasowych (od najnowszej). */
    public static Loaded read(Path d) {
        Loaded l = new Loaded();
        List<String> why = new ArrayList<>();
        if (readSet(d, d, l, why)) return l;
        l.problems.addAll(why);
        for (long g : backupGens(d)) {
            Path b = d.resolve("backups").resolve("gen-" + g);
            Loaded r = new Loaded();
            List<String> w2 = new ArrayList<>();
            if (readSet(d, b, r, w2)) {
                r.status = Status.RECOVERED;
                r.recoveredFrom = "gen-" + g;
                r.problems.addAll(l.problems);
                r.problems.add("Odzyskano z kopii zapasowej gen-" + g);
                Log.warn("Zapis " + d.getFileName() + ": odzyskano z kopii gen-" + g + " (" + String.join("; ", l.problems) + ")");
                return r;
            }
            l.problems.addAll(w2);
        }
        l.status = Status.CORRUPT;
        return l;
    }

    private static boolean readSet(Path saveDir, Path from, Loaded out, List<String> why) {
        out.docs.clear();
        try {
            Json.Obj meta = new Json.Obj(Json.parseObject(SafeFiles.readString(from.resolve(META), 1 << 20)));
            long gen = meta.lng("generation", -1);
            Json.Obj files = meta.obj("files");
            if (gen < 1) { why.add(from.getFileName() + ": brak generacji w metadata.json"); return false; }
            for (Map.Entry<String, Object> e : files.m.entrySet()) {
                String name = e.getKey();
                if (!name.matches("[a-z_]{1,30}\\.json")) { why.add("zla nazwa pliku w metadata: " + name); return false; }
                byte[] bytes = SafeFiles.readLimited(from.resolve(name), MAX_DOC_BYTES);
                Json.Obj fi = new Json.Obj(e.getValue());
                if (!SafeFiles.sha256(bytes).equals(fi.str("sha256", ""))) { why.add(from.getFileName() + "/" + name + ": suma kontrolna sie nie zgadza"); return false; }
                Json.Obj doc = new Json.Obj(Json.parseObject(new String(bytes, StandardCharsets.UTF_8)));
                if (doc.lng("generation", -2) != gen) { why.add(from.getFileName() + "/" + name + ": inna generacja niz metadata.json"); return false; }
                out.docs.put(name, doc);
            }
            out.meta = meta;
            return true;
        } catch (IOException | Json.JsonException ex) {
            why.add(from.getFileName() + ": " + ex.getMessage());
            return false;
        }
    }

    public static String timestamp() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}
