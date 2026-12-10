package game.validation;

import game.util.Diagnostic;
import game.util.Json;
import game.util.SafeFiles;

import java.io.IOException;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Wynik walidacji danych (0.3.3): komunikaty + podsumowanie zrodel. Zapisywany jako
 * {@code report.txt} (czytelny) i {@code report.json} (dla narzedzi / CI). Powtorzone komunikaty sa scalane.
 */
public final class ValidationReport {
    public static final int REPORT_SCHEMA = 1;

    private final String gameVersion;
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    /** Zrodlo przedmiotow ("summit", id moda, "user") -> liczba zaladowanych definicji. */
    public final Map<String, Integer> itemsPerSource = new LinkedHashMap<>();
    public final List<Map<String, Object>> mods = new ArrayList<>();
    public final List<Map<String, Object>> packs = new ArrayList<>();

    public ValidationReport(String gameVersion) { this.gameVersion = gameVersion; }

    public void add(Diagnostic d) {
        if (seen.add(d.toString())) diagnostics.add(d);
    }

    public void addAll(Collection<Diagnostic> l) { for (Diagnostic d : l) add(d); }

    public List<Diagnostic> diagnostics() { return new ArrayList<>(diagnostics); }
    public int errors() { return Diagnostic.count(diagnostics, Diagnostic.Level.ERROR); }
    public int warnings() { return Diagnostic.count(diagnostics, Diagnostic.Level.WARNING); }
    public int infos() { return Diagnostic.count(diagnostics, Diagnostic.Level.INFO); }
    public boolean passed() { return errors() == 0; }

    /** Komunikaty danego poziomu (np. do asercji w testach). */
    public List<Diagnostic> of(Diagnostic.Level level) {
        List<Diagnostic> l = new ArrayList<>();
        for (Diagnostic d : diagnostics) if (d.level == level) l.add(d);
        return l;
    }

    public String toText() {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("SUMMIT: Beyond Limits ").append(gameVersion).append(" - walidacja danych gry\n");
        sb.append("Wynik: ").append(passed() ? "PASSED" : "FAILED").append('\n');
        sb.append("Bledy: ").append(errors()).append(", ostrzezenia: ").append(warnings()).append(", informacje: ").append(infos()).append("\n\n");
        sb.append("Przedmioty wg zrodla:\n");
        if (itemsPerSource.isEmpty()) sb.append("  (brak)\n");
        for (Map.Entry<String, Integer> e : itemsPerSource.entrySet()) sb.append("  ").append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        sb.append("Mody:\n");
        if (mods.isEmpty()) sb.append("  (brak)\n");
        for (Map<String, Object> m : mods) {
            sb.append("  ").append(m.get("id")).append(' ').append(m.get("version")).append(" [").append(m.get("state")).append("] przedmiotow: ").append(m.get("items"));
            String reason = String.valueOf(m.get("reason"));
            if (!reason.isEmpty() && !"LOADED".equals(m.get("state"))) sb.append(" - ").append(reason);
            sb.append('\n');
        }
        sb.append("Paczki zasobow:\n");
        if (packs.isEmpty()) sb.append("  (brak)\n");
        for (Map<String, Object> p : packs) {
            sb.append("  ").append(p.get("dir")).append(" \"").append(p.get("name")).append("\" [")
                    .append(Boolean.TRUE.equals(p.get("valid")) ? "OK" : "BLAD").append(Boolean.TRUE.equals(p.get("enabled")) ? ", wlaczona" : "").append(']');
            String problem = String.valueOf(p.get("problem"));
            if (!problem.isEmpty()) sb.append(" - ").append(problem);
            sb.append('\n');
        }
        for (Diagnostic.Level lv : new Diagnostic.Level[]{Diagnostic.Level.ERROR, Diagnostic.Level.WARNING, Diagnostic.Level.INFO}) {
            List<Diagnostic> l = of(lv);
            if (l.isEmpty()) continue;
            sb.append('\n').append("=== ").append(lv).append(" (").append(l.size()).append(") ===\n");
            for (Diagnostic d : l) sb.append('\n').append(d.toBlock());
        }
        return sb.toString();
    }

    public Map<String, Object> toJson() {
        List<Object> diag = new ArrayList<>();
        for (Diagnostic d : diagnostics) diag.add(d.toJson());
        return Json.obj(
                "schemaVersion", REPORT_SCHEMA,
                "gameVersion", gameVersion,
                "generated", OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                "result", passed() ? "PASSED" : "FAILED",
                "summary", Json.obj("errors", errors(), "warnings", warnings(), "infos", infos()),
                "items", new LinkedHashMap<String, Object>(itemsPerSource),
                "mods", new ArrayList<Object>(mods),
                "resourcePacks", new ArrayList<Object>(packs),
                "diagnostics", diag);
    }

    /** Zapisuje report.txt i report.json (atomowo) do katalogu. */
    public void write(Path dir) throws IOException {
        SafeFiles.atomicWriteString(dir.resolve("report.txt"), toText());
        SafeFiles.atomicWriteString(dir.resolve("report.json"), Json.write(toJson()));
    }
}
