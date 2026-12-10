package game.modding;

import game.Lang;
import game.Log;
import game.items.ItemRegistry;
import game.items.ItemSource;
import game.resources.ResourceManager;
import game.util.Diagnostic;
import game.util.GameDirs;
import game.util.SafeFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Inicjalizacja danych uzytkownika i zasobow: katalogi, mody, paczki zasobow, rejestr przedmiotow, lokalizacja.
 * {@link #apply} mozna wywolac ponownie (np. po zmianie modow w menu) - bezpieczne poza aktywna rozgrywka.
 * <p>
 * 0.3.3: {@link #issues()} zbiera komunikaty strukturalne ze wszystkich zrodel (rejestr przedmiotow, mody,
 * paczki, pliki uzytkownika); {@link #diagnostics()} pozostaje lista tekstowa dla menu.
 */
public final class Bootstrap {
    private Bootstrap() {}

    public static final int MAX_USER_ITEMS = 500;
    private static final long MAX_USER_ITEM_FILE = 64 * 1024;

    /** Komunikaty z ostatniego {@link #apply()}. */
    private static final List<Diagnostic> ISSUES = new ArrayList<>();

    /** Opisy problemow danych i zasobow (do ekranu "Dane gry" w menu): najpierw bledy, potem ostrzezenia. */
    public static synchronized List<String> diagnostics() {
        List<String> l = new ArrayList<>();
        for (Diagnostic.Level lv : new Diagnostic.Level[]{Diagnostic.Level.ERROR, Diagnostic.Level.WARNING})
            for (Diagnostic d : ISSUES) if (d.level == lv) l.add(d.toString());
        l.addAll(ResourceManager.problems());
        return l;
    }

    /** Komunikaty strukturalne z ostatniego {@link #apply()} (bez problemow wykrytych pozniej przez ResourceManager). */
    public static synchronized List<Diagnostic> issues() { return new ArrayList<>(ISSUES); }

    public static synchronized void init(boolean safeMode) {
        GameDirs.ensure();
        ModManager.scan(safeMode);
        ResourcePacks.scan();
        apply();
    }

    /** Ponownie ustawia rejestry wg biezacego stanu modow i paczek. */
    public static synchronized void apply() {
        ISSUES.clear();
        Lang.clearExtras();                         // przed loadSources(), ktore dodaje teksty modow
        List<ItemSource> sources = ModManager.loadSources();
        // przedmioty uzytkownika (data/items), przestrzen nazw "user"
        ItemSource user = new ItemSource("user", "data/items");
        Path items = GameDirs.data().resolve("items");
        List<Path> userFiles = SafeFiles.files(items, ".json", MAX_USER_ITEMS + 1);
        if (userFiles.size() > MAX_USER_ITEMS) {
            ISSUES.add(Diagnostic.warning(Diagnostic.Category.ITEM_REGISTRY, "data/items", "", "przekroczono limit " + MAX_USER_ITEMS + " plikow - nadmiarowe pominieto"));
            userFiles = userFiles.subList(0, MAX_USER_ITEMS);
        }
        for (Path f : userFiles) {
            String rel = items.relativize(f).toString().replace('\\', '/');
            try { user.files.put(rel, SafeFiles.readString(f, MAX_USER_ITEM_FILE)); }
            catch (IOException e) { ISSUES.add(Diagnostic.error(Diagnostic.Category.ITEM_VALIDATION, "data/items/" + rel, "", "nie mozna wczytac pliku: " + e.getMessage())); }
        }
        if (!user.files.isEmpty()) sources.add(user);

        ModManager.loadLocalization(GameDirs.root(), "", ISSUES);
        for (ModInfo m : ModManager.mods()) ISSUES.addAll(m.allIssues());
        ISSUES.addAll(ResourcePacks.issues());

        ItemRegistry.reload(sources);
        ModManager.hookSaves();
        ModManager.countItems();
        ISSUES.addAll(ItemRegistry.issues());

        List<String> packNames = ResourcePacks.activeNames();
        List<Path> packDirs = ResourcePacks.activeAssetDirs();
        ResourceManager.configure(GameDirs.assets(), packNames, packDirs, ModManager.assetDirs());
        Log.info("Zasoby: paczki " + packNames + ", mody " + ModManager.requiredMods().size() + ", przedmiotow " + ItemRegistry.all().size()
                + ", bledow danych " + Diagnostic.count(ISSUES, Diagnostic.Level.ERROR) + ", ostrzezen " + Diagnostic.count(ISSUES, Diagnostic.Level.WARNING));
    }

    /** Czy katalog istnieje - skrot dla menu "Otworz folder". */
    public static boolean dirExists(Path p) { return Files.isDirectory(p); }
}
