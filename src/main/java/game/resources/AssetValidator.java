package game.resources;

import game.util.Diagnostic;
import game.util.ResourceId;
import game.util.SafeFiles;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sprawdzenie zawartosci katalogu {@code assets/} paczki zasobow albo moda (0.3.3) - bez OpenGL, tylko odczyt plikow.
 * Wykrywa pliki, ktorych gra nie uzyje (zla nazwa, dowiazanie symboliczne, zla przestrzen nazw), pliki ponad limity
 * {@link ResourceManager}, uszkodzone obrazy, a od 0.3.4 takze czcionki (TTF/OTF, wymagane znaki) i dzwieki (MP3/WAV,
 * dekodowanie, limit dlugosci). Uzywane przez walidator danych; w grze te same pliki sa odrzucane
 * leniwie (przy pierwszym uzyciu), z powrotem do zasobu bazowego.
 * <p>
 * Uklad paczki: {@code assets/<przestrzen>/<sciezka>}. Uklad moda: {@code assets/<sciezka>} (przestrzen = id moda).
 */
public final class AssetValidator {
    private AssetValidator() {}

    /** Limit liczby plikow sprawdzanych w jednym katalogu (ochrona przed bardzo duzymi paczkami). */
    public static final int MAX_FILES = 20000;
    private static final int MAX_DEPTH = 16;

    /**
     * @param assetsDir  katalog assets/ (musi istniec)
     * @param namespace  null dla paczki zasobow (pierwszy poziom = przestrzen nazw) albo id moda
     * @param label      prefiks sciezek w komunikatach, np. {@code resourcepacks/Warm_Icons/assets}
     * @param overrides  true dla paczki: zglos INFO, gdy plik nie nadpisuje zadnego zasobu gry
     */
    public static List<Diagnostic> inspect(Path assetsDir, String namespace, String label, boolean overrides) {
        List<Diagnostic> out = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        Path base = assetsDir.toAbsolutePath().normalize();
        try {
            Files.walkFileTree(base, java.util.EnumSet.noneOf(java.nio.file.FileVisitOption.class), MAX_DEPTH, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    if (a.isSymbolicLink()) {
                        out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, label + "/" + rel(base, f), "", "dowiazanie symboliczne - ignorowane przez gre"));
                    } else if (a.isRegularFile()) {
                        if (files.size() >= MAX_FILES) return FileVisitResult.TERMINATE;
                        files.add(f);
                    }
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path f, IOException e) {
                    out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, label + "/" + rel(base, f), "", "nie mozna odczytac: " + e.getMessage()));
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            out.add(Diagnostic.error(Diagnostic.Category.RESOURCE_VALIDATION, label, "", "nie mozna przejrzec katalogu: " + e.getMessage()));
            return out;
        }
        if (files.size() >= MAX_FILES)
            out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, label, "", "sprawdzono tylko pierwsze " + MAX_FILES + " plikow"));
        files.sort(null);
        for (Path f : files) check(base, f, namespace, label, overrides, out);
        return out;
    }

    private static void check(Path base, Path f, String fixedNs, String label, boolean overrides, List<Diagnostic> out) {
        String rel = rel(base, f);
        String src = label + "/" + rel;
        ResourceId id;
        if (fixedNs == null) {
            int slash = rel.indexOf('/');
            if (slash < 0) { out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "plik poza katalogiem przestrzeni nazw (oczekiwano assets/<przestrzen>/...) - nieuzywany")); return; }
            id = ResourceId.parse(rel.substring(0, slash) + ":" + rel.substring(slash + 1));
        } else id = ResourceId.parse(fixedNs + ":" + rel);
        if (id == null) {
            out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, src, "",
                    "nazwa niezgodna z identyfikatorem zasobu (tylko a-z 0-9 _ - . /) - gra nie odwola sie do tego pliku"));
            return;
        }
        if (SafeFiles.resolveSafe(base, rel) == null) {
            out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "niebezpieczna sciezka (dowiazanie symboliczne w sciezce) - ignorowana"));
            return;
        }
        if (fixedNs == null && id.path.startsWith("data/"))
            out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "pliki danych w paczce zasobow sa ignorowane (paczka nie zmienia rozgrywki)"));

        long size;
        try { size = Files.size(f); } catch (IOException e) { out.add(Diagnostic.error(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "nie mozna odczytac: " + e.getMessage())); return; }
        long limit = ResourceManager.limitFor(id.path);
        if (size > limit) {
            out.add(Diagnostic.error(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "plik za duzy (" + size + " B, limit " + limit + " B) - gra uzyje zasobu bazowego"));
            return;
        }
        if (id.path.toLowerCase(Locale.ROOT).endsWith(".png")) {
            try {
                ResourceManager.decodeImage(SafeFiles.readLimited(f, limit));
            } catch (IOException | RuntimeException e) {
                out.add(Diagnostic.error(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "uszkodzony lub niepoprawny obraz: " + e.getMessage() + " - gra uzyje zasobu bazowego"));
                return;
            }
        }
        String lower = id.path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".ttf") || lower.endsWith(".otf")) {
            String required = id.equals(UiFonts.PRIMARY) ? UiFonts.REQUIRED : id.equals(UiFonts.FALLBACK) ? UiFonts.FALLBACK_REQUIRED : "";
            try {
                UiFonts.parse(SafeFiles.readLimited(f, limit), required, 20f);
            } catch (Exception e) {
                out.add(Diagnostic.error(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "czcionka odrzucona: " + e.getMessage() + " - gra uzyje czcionki bazowej"));
                return;
            }
        }
        if (lower.endsWith(".mp3") || lower.endsWith(".wav")) {
            if (!lower.startsWith("sounds/")) {
                out.add(Diagnostic.warning(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "dzwiek poza katalogiem sounds/ - gra go nie odtworzy"));
            } else {
                try {
                    game.SoundManager.decode(SafeFiles.readLimited(f, limit), game.SoundManager.MAX_PCM_BYTES);
                } catch (Exception e) {
                    out.add(Diagnostic.error(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "dzwiek odrzucony: " + e.getMessage() + " - gra uzyje dzwieku bazowego"));
                    return;
                }
            }
        }
        if (overrides && fixedNs == null && "summit".equals(id.namespace) && !id.path.startsWith("data/")
                && !overridesBase(id))
            out.add(Diagnostic.info(Diagnostic.Category.RESOURCE_VALIDATION, src, "", "nie nadpisuje zadnego zasobu gry (" + id + ")"));
    }

    /** Dzwieki, ktore gra odtwarza, jesli istnieja, choc nie ma ich w zasobach bazowych. */
    public static final java.util.Set<String> OPTIONAL_SOUNDS = java.util.Set.of("sounds/ambient/avalanche.mp3", "sounds/ambient/avalanche.wav");

    /** Czy zasob paczki podmienia zasob gry (dla .wav liczy sie tez dzwiek .mp3 o tej samej nazwie). */
    static boolean overridesBase(ResourceId id) {
        if (ResourceManager.class.getResource("/assets/" + id.namespace + "/" + id.path) != null) return true;
        if (OPTIONAL_SOUNDS.contains(id.path)) return true;
        if (id.path.endsWith(".wav")) {
            String mp3 = id.path.substring(0, id.path.length() - 4) + ".mp3";
            return ResourceManager.class.getResource("/assets/" + id.namespace + "/" + mp3) != null;
        }
        return false;
    }

    private static String rel(Path base, Path f) {
        return base.relativize(f.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }
}
