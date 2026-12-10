package game.items;

import java.util.LinkedHashMap;
import java.util.Map;

/** Zestaw plikow JSON z definicjami przedmiotow z jednego zrodla (zasoby bazowe, mod, katalog uzytkownika). */
public final class ItemSource {
    /** "summit" (baza), id moda albo "user" (katalog data/items uzytkownika) - to tez wymagana przestrzen nazw. */
    public final String owner;
    public final String label;
    /** nazwa pliku -> zawartosc */
    public final Map<String, String> files = new LinkedHashMap<>();

    public ItemSource(String owner, String label) {
        this.owner = owner;
        this.label = label;
    }
}
