package game.modding;

import game.util.Diagnostic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Mod znaleziony w katalogu mods/ wraz ze stanem po rozwiazaniu zaleznosci. */
public final class ModInfo {
    public enum State { LOADED, DISABLED, ERROR, SAFE_MODE }

    public static final class Dependency {
        public final String id;
        public final String minVersion;     // moze byc pusty
        Dependency(String id, String minVersion) { this.id = id; this.minVersion = minVersion; }
    }

    public String id, name, version = "0", author = "", description = "";
    public int modFormat = 1;
    public final List<String> gameVersions = new ArrayList<>();
    public final List<Dependency> dependencies = new ArrayList<>();
    public final List<String> conflicts = new ArrayList<>();
    public Path dir;
    public State state = State.DISABLED;
    public String reason = "";
    /** Pole manifestu, ktorego dotyczy {@link #reason} (np. "dependencies"); puste, gdy dotyczy calego moda. */
    public String reasonField = "";
    /** Komunikaty walidacji manifestu i plikow moda (0.3.3). Stan ERROR jest dodatkowo opisany w {@link #reason}. */
    public final List<Diagnostic> issues = new ArrayList<>();
    /** Komunikaty z ostatniego wczytania plikow moda (przedmioty, lokalizacja); odswiezane przy kazdym ladowaniu. */
    public final List<Diagnostic> loadIssues = new ArrayList<>();
    public int itemCount, rejectedItems;
    public final List<String> messages = new ArrayList<>();

    public boolean active() { return state == State.LOADED; }

    /** Sciezka do komunikatow: mods/&lt;katalog&gt;/mod.json. */
    public String manifestSource() { return "mods/" + (dir == null ? id : dir.getFileName().toString()) + "/mod.json"; }

    /** Wszystkie komunikaty moda: walidacja manifestu, rozwiazanie zaleznosci, wczytanie plikow. */
    public List<Diagnostic> allIssues() {
        List<Diagnostic> l = new ArrayList<>(issues);
        l.addAll(loadIssues);
        return l;
    }

    /** Przechodzi w stan bledu z przyczyna (moze nadpisac wczesniejszy stan). */
    void fail(String field, String why) {
        state = State.ERROR;
        reason = why;
        reasonField = field == null ? "" : field;
    }

    @Override public String toString() { return id + " " + version + " [" + state + (reason.isEmpty() ? "" : ": " + reason) + "]"; }
}
