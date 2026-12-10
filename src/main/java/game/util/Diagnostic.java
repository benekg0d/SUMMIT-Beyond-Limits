package game.util;

import java.util.Map;

/**
 * Pojedynczy komunikat walidacji danych (0.3.3): poziom, kategoria, zrodlo (plik/mod/paczka), pole i przyczyna.
 * Wspolny format dla rejestru przedmiotow, modow, paczek zasobow, menu "Dane gry" i zadania Gradle validateGameData.
 * Obiekt niemutowalny; tworzony tylko przy ladowaniu danych (nigdy w petli update/render).
 */
public final class Diagnostic {

    public enum Level { INFO, WARNING, ERROR }

    public enum Category {
        /** Pojedynczy plik przedmiotu (skladnia, pola, typy, zakresy). */
        ITEM_VALIDATION,
        /** Rejestr przedmiotow: konflikty id, nazwy legacy, lista bazowa index.json. */
        ITEM_REGISTRY,
        /** Odwolania przedmiotu do innych zasobow: ikony, modele, klucze lokalizacji. */
        ITEM_REFERENCE,
        /** Manifest moda (mod.json) i jego pliki. */
        MOD_VALIDATION,
        /** Zaleznosci, konflikty, cykle i kolejnosc ladowania modow. */
        MOD_DEPENDENCY,
        /** Manifest paczki zasobow (pack.json) i konfiguracja paczek. */
        PACK_VALIDATION,
        /** Pliki zasobow (PNG, czcionki...) w paczkach, modach i grze. */
        RESOURCE_VALIDATION
    }

    public final Level level;
    public final Category category;
    /** Plik albo element, ktorego dotyczy komunikat, np. {@code mods/alpine_extras/data/items/x.json}. */
    public final String source;
    /** Nazwa pola (moze byc pusta, gdy dotyczy calego pliku). */
    public final String field;
    public final String reason;

    public Diagnostic(Level level, Category category, String source, String field, String reason) {
        this.level = level;
        this.category = category;
        this.source = source == null ? "" : source;
        this.field = field == null ? "" : field;
        this.reason = reason == null ? "" : reason;
    }

    public static Diagnostic error(Category c, String source, String field, String reason) { return new Diagnostic(Level.ERROR, c, source, field, reason); }
    public static Diagnostic warning(Category c, String source, String field, String reason) { return new Diagnostic(Level.WARNING, c, source, field, reason); }
    public static Diagnostic info(Category c, String source, String field, String reason) { return new Diagnostic(Level.INFO, c, source, field, reason); }

    public boolean isError() { return level == Level.ERROR; }

    /** Tekst bez poziomu i kategorii: "zrodlo: pole: przyczyna" (zgodny z komunikatami 0.3.2). */
    public String message() {
        StringBuilder sb = new StringBuilder(source.length() + field.length() + reason.length() + 4);
        if (!source.isEmpty()) sb.append(source).append(": ");
        if (!field.isEmpty()) sb.append(field).append(": ");
        sb.append(reason);
        return sb.toString();
    }

    /** Jedna linia: {@code [ERROR] [ITEM_VALIDATION] zrodlo: pole: przyczyna} (menu, log). */
    @Override public String toString() {
        return "[" + level + "] [" + category + "] " + message();
    }

    /** Blok wielolinijkowy do raportu tekstowego. */
    public String toBlock() {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(level).append("] [").append(category).append("]\n");
        sb.append("Source: ").append(source.isEmpty() ? "-" : source).append('\n');
        sb.append("Field: ").append(field.isEmpty() ? "-" : field).append('\n');
        sb.append("Reason: ").append(reason).append('\n');
        return sb.toString();
    }

    /** Obiekt do raportu JSON. */
    public Map<String, Object> toJson() {
        return Json.obj("level", level.name(), "category", category.name(), "source", source, "field", field, "reason", reason);
    }

    /** Liczba komunikatow o danym poziomie. */
    public static int count(Iterable<Diagnostic> list, Level level) {
        int n = 0;
        for (Diagnostic d : list) if (d.level == level) n++;
        return n;
    }
}
