package game;

import game.items.ItemRegistry;
import game.modding.Bootstrap;
import game.modding.ModInfo;
import game.modding.ModManager;
import game.modding.ResourcePacks;
import game.save.SaveStore;
import game.util.GameDirs;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Menu glowne, pauza i opcje (0.2.4: nowy wyglad wg makiet). Duze napisy po lewej, logo, informacje o wersji,
 * plynne podswietlanie, przewijana lista opcji. Obsluga myszy (klik, suwaki, kolko) i klawiatury.
 * Wszystkie teksty pochodza z {@link Lang}; uklad liczony z rozmiaru ekranu w jednostkach wirtualnych.
 */
public class Menu {

    public enum Screen { MAIN, OPTIONS, PAUSE, SAVES, SAVE_MANAGE, SAVE_ITEM, MODS, PACKS, DATA }

    public enum Action { NONE, CONTINUE, NEW_GAME, LOAD_GAME, SAVE_QUIT, RESUME, QUIT_TO_MAIN, LOAD_SLOT, IMPORT_LEGACY, SAVE_NOW }

    private static final int KIND_BUTTON = 0, KIND_SLIDER = 1, KIND_TOGGLE = 2, KIND_CHOICE = 3;

    private static class Item {
        int kind;
        String key;                  // klucz tekstu w Lang
        Supplier<String> valueFn;    // KIND_CHOICE: aktualna wartosc
        Supplier<String> labelFn;    // gdy ustawione - zamiast tekstu z Lang (listy zapisow, modow)
        Supplier<String> rightFn;    // tekst po prawej stronie wiersza przycisku
        Runnable onClick;
        Supplier<Boolean> enabled = () -> true;
        String disabledKey;          // podpowiedz, gdy pozycja jest nieaktywna
        float min, max, step;
        Supplier<Float> get;
        Consumer<Float> set;
        Function<Float, String> fmt;
        Supplier<Boolean> toggleGet;
        Runnable toggleFlip;
        float hover;                 // 0..1, animowane
        SaveStore.Info save;         // wiersz listy zapisow - do podgladu miniatury (0.3.4)
    }

    private static final int ACCENT = Ui.argb(255, 120, 190, 255);
    private static final int ORANGE = Ui.argb(255, 255, 150, 50);
    private static final int TEXT = Ui.argb(255, 240, 246, 252);
    private static final int ITEM = Ui.argb(255, 214, 226, 240);
    private static final int DIM = Ui.argb(255, 128, 144, 166);
    private static final int OUTLINE = Ui.argb(200, 6, 14, 28);
    private static final int NAVY = Ui.argb(235, 6, 12, 22);

    private static final float MAIN_ITEM_H = 60f, MAIN_SIZE = 44f;
    private static final float OPT_ROW_H = 34f, OPT_GAP = 4f;

    private final Settings settings;
    private final Assets assets;
    private Screen screen = Screen.MAIN;
    private Screen optionsReturn = Screen.MAIN;
    private final List<Item> items = new ArrayList<>();
    private int selected = 0;
    private int dragging = -1;
    private float time, appear;
    private float scroll, scrollMax;

    private Action pending = Action.NONE;
    private String pendingArg;

    // --- zapisy, mody, paczki zasobow (0.3.2)
    private List<SaveStore.Info> saves = new ArrayList<>();
    private String manageId;                    // zapis wybrany w SAVE_ITEM
    private boolean confirmDelete;
    private StringBuilder renaming;             // != null: trwa wpisywanie nowej nazwy
    private String lastModId, lastPackId;       // ostatnio zaznaczony mod / paczka (dla przyciskow "przenies")
    private Screen panelBack = Screen.MAIN;     // dokad wraca "Wstecz" z paneli danych
    private boolean settingsChanged;

    private boolean hasSession;
    private boolean canLoad;
    private String saveInfo;
    private String message = "";
    private float messageLife;
    private String infoLine = "";

    private float vw = 1280f, vh = 720f;               // rozmiar ekranu w jednostkach wirtualnych
    private float lastMx = -1f, lastMy = -1f;
    private final float[] rect = new float[4];         // bufor wyniku rectOf (bez alokacji w kazdej klatce)

    public Menu(Settings settings, Assets assets) {
        this.settings = settings;
        this.assets = assets;
        rebuild();
    }

    // ------------------------------------------------------------ API

    public Screen getScreen() { return screen; }

    public Screen screen() { return screen; }

    public void show(Screen s, boolean hasSession) {
        this.hasSession = hasSession;
        this.canLoad = SaveGame.exists() || !LegacySave.find().isEmpty();
        this.saveInfo = SaveGame.describe();
        refreshSaves();
        screen = s;
        selected = 0;
        dragging = -1;
        scroll = 0f;
        appear = 0f;
        rebuild();
    }

    /** Dodatkowa linia pod tytulem pauzy (np. ziarno swiata). */
    public void setInfoLine(String s) { infoLine = s == null ? "" : s; }

    public void setMessage(String m) { setMessage(m, 4f); }

    public void setMessage(String m, float seconds) {
        message = m;
        messageLife = seconds;
    }

    /** Rozmiar ekranu w jednostkach wirtualnych (po skali UI) - uklad zalezy od proporcji okna. */
    public void setViewport(float vw, float vh) {
        this.vw = vw;
        this.vh = vh;
    }

    public Action consumeAction() {
        Action a = pending;
        pending = Action.NONE;
        return a;
    }

    /** Argument ostatniej akcji (id zapisu albo sciezka importu). */
    public String consumeArg() {
        String a = pendingArg;
        pendingArg = null;
        return a;
    }

    private boolean isPanel() {
        return screen != Screen.MAIN && screen != Screen.PAUSE;
    }

    private String panelTitleKey() {
        switch (screen) {
            case SAVES: return "saves.title";
            case SAVE_MANAGE: return "saves.manage";
            case SAVE_ITEM: return "saves.manage";
            case MODS: return "mods.title";
            case PACKS: return "packs.title";
            case DATA: return "data.title";
            default: return "options.title";
        }
    }

    private Item row(Supplier<String> label, Supplier<String> right, Runnable r) {
        Item i = button("", r);
        i.labelFn = label;
        i.rightFn = right;
        return i;
    }

    private void goTo(Screen s) {
        screen = s;
        selected = 0;
        scroll = 0f;
        appear = 0f;
        confirmDelete = false;
        renaming = null;
        rebuild();
    }

    private SaveStore.Info managed() {
        for (SaveStore.Info i : saves) if (i.id.equals(manageId)) return i;
        return null;
    }

    private void refreshSaves() {
        saves = SaveStore.list();
        disposeThumbs();
    }

    // ------------------------------------------------------------ miniatury zapisow (0.3.4)

    private final java.util.Map<String, Texture> thumbs = new java.util.HashMap<>();
    private final java.util.Set<String> thumbFailed = new java.util.HashSet<>();

    /** Tekstura miniatury zapisu (watek renderujacy) albo null. Wczytywana leniwie, z limitami rozmiaru. */
    private Texture thumbOf(SaveStore.Info inf) {
        if (inf == null || !inf.hasThumbnail || inf.dir == null) return null;
        String key = inf.id + "@" + inf.generation;
        Texture t = thumbs.get(key);
        if (t != null || thumbFailed.contains(key)) return t;
        game.save.Thumbnail.Image img = game.save.Thumbnail.read(inf.dir);
        if (img == null) { thumbFailed.add(key); return null; }
        try {
            t = Texture.fromArgb("thumb:" + inf.id, img.w, img.h, img.argb).upload();
            thumbs.put(key, t);
        } catch (RuntimeException e) {
            thumbFailed.add(key);
            Log.warn("Miniatura zapisu " + inf.id + ": " + e.getMessage());
        }
        return t;
    }

    private void disposeThumbs() {
        for (Texture t : thumbs.values()) t.dispose();
        thumbs.clear();
        thumbFailed.clear();
    }

    /** Zwalnia tekstury miniatur (zamykanie gry). */
    public void dispose() { disposeThumbs(); }

    /** Zapis, ktorego miniature pokazac obok panelu (zaznaczony wiersz albo zarzadzany zapis). */
    private SaveStore.Info previewSave() {
        if (screen == Screen.SAVE_ITEM) return managed();
        if ((screen == Screen.SAVES || screen == Screen.SAVE_MANAGE) && selected >= 0 && selected < items.size()) return items.get(selected).save;
        return null;
    }

    private void drawSavePreview(Ui ui, float alpha) {
        SaveStore.Info inf = previewSave();
        if (inf == null) return;
        float px = optPanelX(), pw = optPanelW();
        float room = vw - (px + pw) - 32f;
        if (room < 220f) return;                                // waski ekran: bez podgladu
        float w = Math.min(340f, room), h = w * 9f / 16f;
        float x = px + pw + 16f, y = optListTop();
        ui.rect(x - 6f, y - 6f, w + 12f, h + 100f, Ui.argb(Math.round(225 * alpha), 8, 15, 27));
        ui.rectOutline(x - 6f, y - 6f, w + 12f, h + 100f, 1f, Ui.argb(Math.round(110 * alpha), 150, 195, 240));
        Texture t = thumbOf(inf);
        if (t != null) {
            ui.image(t, x, y, w, h, Ui.withAlpha(0xFFFFFFFF, alpha));
        } else {
            ui.rect(x, y, w, h, Ui.argb(Math.round(200 * alpha), 20, 30, 46));
            ui.textCentered(Lang.t("saves.nothumb"), x + w / 2f, y + h / 2f - 9f, 16f, Ui.withAlpha(DIM, alpha));
        }
        ui.rect(x, y + h, w, 2f, Ui.withAlpha(ORANGE, alpha));
        ui.text(clip(ui, inf.name, 20f, w), x, y + h + 10f, 20f, Ui.withAlpha(TEXT, alpha));
        String d = SaveGame.describe(inf);
        if (d != null) {
            String[] parts = d.split("  \\|  ");
            float ly = y + h + 38f;
            for (int i = 0; i < parts.length && i < 3; i++, ly += 16f) ui.text(clip(ui, parts[i], 13.5f, w), x, ly, 13.5f, Ui.withAlpha(DIM, alpha));
        }
    }

    private static String clip(Ui ui, String t, float size, float maxW) {
        if (ui.textWidth(t, size) <= maxW) return t;
        while (t.length() > 1 && ui.textWidth(t + "…", size) > maxW) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    public boolean consumeSettingsChanged() {
        boolean c = settingsChanged;
        settingsChanged = false;
        return c;
    }

    // ------------------------------------------------------------ budowa pozycji

    private Item button(String key, Runnable r) {
        Item i = new Item();
        i.kind = KIND_BUTTON;
        i.key = key;
        i.onClick = r;
        return i;
    }

    private Item slider(String key, float min, float max, float step, Supplier<Float> get,
                        Consumer<Float> set, Function<Float, String> fmt) {
        Item i = new Item();
        i.kind = KIND_SLIDER;
        i.key = key;
        i.min = min;
        i.max = max;
        i.step = step;
        i.get = get;
        i.set = set;
        i.fmt = fmt;
        return i;
    }

    private Item toggle(String key, Supplier<Boolean> get, Runnable flip) {
        Item i = new Item();
        i.kind = KIND_TOGGLE;
        i.key = key;
        i.toggleGet = get;
        i.toggleFlip = flip;
        return i;
    }

    private Item choice(String key, Supplier<String> value, Runnable next) {
        Item i = new Item();
        i.kind = KIND_CHOICE;
        i.key = key;
        i.valueFn = value;
        i.onClick = next;
        return i;
    }

    private void rebuild() {
        items.clear();
        switch (screen) {
            case MAIN: {
                if (hasSession) items.add(button("menu.continue", () -> pending = Action.CONTINUE));
                items.add(button("menu.new", () -> pending = Action.NEW_GAME));
                Item load = button("menu.load", () -> { refreshSaves(); goTo(Screen.SAVES); });
                load.enabled = () -> canLoad;
                load.disabledKey = "menu.no_save";
                items.add(load);
                items.add(button("menu.options", () -> openOptions(Screen.MAIN)));
                items.add(button("menu.mods", () -> { panelBack = Screen.MAIN; goTo(Screen.MODS); }));
                items.add(button("menu.save_quit", () -> pending = Action.SAVE_QUIT));
                break;
            }
            case PAUSE:
                items.add(button("pause.resume", () -> pending = Action.RESUME));
                items.add(button("pause.save", () -> pending = Action.SAVE_NOW));
                items.add(button("menu.options", () -> openOptions(Screen.PAUSE)));
                items.add(button("pause.quit", () -> pending = Action.QUIT_TO_MAIN));
                break;
            case SAVES: {
                for (SaveStore.Info i : saves) {
                    final SaveStore.Info inf = i;
                    Item it = row(() -> inf.name, () -> SaveGame.describe(inf), () -> { pendingArg = inf.id; pending = Action.LOAD_SLOT; });
                    it.enabled = () -> inf.status != SaveStore.Status.CORRUPT;
                    it.save = inf;
                    items.add(it);
                }
                for (Path lp : LegacySave.find()) {
                    final Path file = lp;
                    final String desc = LegacySave.describe(file);
                    Item it = row(() -> Lang.t("saves.import"), () -> desc, () -> { pendingArg = file.toString(); pending = Action.IMPORT_LEGACY; });
                    it.enabled = () -> !desc.contains("nie do wczytania") && !desc.startsWith("Uszkodzony");
                    items.add(it);
                }
                if (items.isEmpty()) { Item e = row(() -> Lang.t("saves.empty"), null, () -> { }); e.enabled = () -> false; items.add(e); }
                items.add(button("saves.manage", () -> { refreshSaves(); goTo(Screen.SAVE_MANAGE); }));
                items.add(button("opt.back", () -> goTo(Screen.MAIN)));
                break;
            }
            case SAVE_MANAGE: {
                for (SaveStore.Info i : saves) {
                    final SaveStore.Info inf = i;
                    Item it = row(() -> inf.name, () -> inf.id, () -> { manageId = inf.id; goTo(Screen.SAVE_ITEM); });
                    it.save = inf;
                    items.add(it);
                }
                if (saves.isEmpty()) { Item e = row(() -> Lang.t("saves.empty"), null, () -> { }); e.enabled = () -> false; items.add(e); }
                items.add(button("opt.back", () -> goTo(Screen.SAVES)));
                break;
            }
            case SAVE_ITEM: {
                final SaveStore.Info inf = managed();
                Item info = row(() -> inf == null ? "?" : inf.name, () -> inf == null ? "" : SaveGame.describe(inf), () -> { });
                info.enabled = () -> false;
                items.add(info);
                Item load = row(() -> Lang.t("saves.load"), null, () -> { if (inf != null) { pendingArg = inf.id; pending = Action.LOAD_SLOT; } });
                load.enabled = () -> inf != null && inf.status != SaveStore.Status.CORRUPT;
                items.add(load);
                items.add(row(() -> renaming != null ? Lang.t("saves.name") + ": " + renaming + "_" : Lang.t("saves.rename"), null, () -> {
                    if (renaming == null && inf != null) renaming = new StringBuilder(inf.name);
                }));
                items.add(row(() -> confirmDelete ? Lang.t("saves.delete.confirm") : Lang.t("saves.delete"), null, () -> {
                    if (inf == null) return;
                    if (!confirmDelete) { confirmDelete = true; return; }
                    boolean ok = SaveStore.delete(inf.id);
                    setMessage(Lang.t(ok ? "saves.deleted" : "saves.delete.fail"));
                    refreshSaves();
                    goTo(Screen.SAVE_MANAGE);
                }));
                items.add(button("opt.back", () -> { refreshSaves(); goTo(Screen.SAVE_MANAGE); }));
                break;
            }
            case MODS: {
                for (ModInfo m : ModManager.mods()) {
                    final ModInfo mod = m;
                    items.add(row(() -> mod.name + "  " + mod.version, () -> stateLabel(mod), () -> {
                        lastModId = mod.id;
                        if (mod.state == ModInfo.State.LOADED) ModManager.setEnabled(mod.id, false);
                        else ModManager.setEnabled(mod.id, true);
                    }));
                }
                if (ModManager.mods().isEmpty()) { Item e = row(() -> Lang.t("mods.empty"), null, () -> { }); e.enabled = () -> false; items.add(e); }
                items.add(row(() -> Lang.t("mods.up"), null, () -> { if (lastModId != null) { ModManager.move(lastModId, -1); rebuild(); } }));
                items.add(row(() -> Lang.t("mods.down"), null, () -> { if (lastModId != null) { ModManager.move(lastModId, 1); rebuild(); } }));
                items.add(row(() -> Lang.t("mods.apply"), null, () -> {
                    Bootstrap.apply();
                    setMessage(Lang.f("mods.applied", ItemRegistry.all().size()));
                    rebuild();
                }));
                items.add(row(() -> Lang.t("packs.title"), null, () -> goTo(Screen.PACKS)));
                items.add(row(() -> Lang.t("data.title"), null, () -> { panelBack = Screen.MODS; goTo(Screen.DATA); }));
                items.add(button("opt.back", () -> goTo(panelBack == Screen.OPTIONS ? Screen.OPTIONS : Screen.MAIN)));
                break;
            }
            case PACKS: {
                for (ResourcePacks.Pack p : ResourcePacks.packs()) {
                    final ResourcePacks.Pack pack = p;
                    items.add(row(() -> pack.name + (pack.version.isEmpty() ? "" : "  " + pack.version),
                            () -> pack.valid() ? Lang.t(pack.enabled ? "mods.on" : "mods.off") : pack.problem,
                            () -> { lastPackId = pack.dirName; if (pack.valid()) ResourcePacks.setEnabled(pack.dirName, !pack.enabled); }));
                }
                if (ResourcePacks.packs().isEmpty()) { Item e = row(() -> Lang.t("packs.empty"), null, () -> { }); e.enabled = () -> false; items.add(e); }
                items.add(row(() -> Lang.t("mods.up"), null, () -> { if (lastPackId != null) { ResourcePacks.move(lastPackId, -1); rebuild(); } }));
                items.add(row(() -> Lang.t("mods.down"), null, () -> { if (lastPackId != null) { ResourcePacks.move(lastPackId, 1); rebuild(); } }));
                items.add(row(() -> Lang.t("mods.apply"), null, () -> { Bootstrap.apply(); setMessage(Lang.t("packs.applied")); rebuild(); }));
                items.add(button("opt.back", () -> goTo(Screen.MODS)));
                break;
            }
            case DATA: {
                items.add(row(() -> Lang.t("data.open.root"), () -> GameDirs.root().toString(), () -> GameDirs.open(GameDirs.root())));
                items.add(row(() -> Lang.t("data.open.saves"), null, () -> GameDirs.open(GameDirs.saves())));
                items.add(row(() -> Lang.t("data.open.mods"), null, () -> GameDirs.open(GameDirs.mods())));
                items.add(row(() -> Lang.t("data.open.packs"), null, () -> GameDirs.open(GameDirs.resourcePacks())));
                items.add(row(() -> Lang.t("data.open.logs"), null, () -> GameDirs.open(GameDirs.logs())));
                int n = 0;
                for (String d : Bootstrap.diagnostics()) {
                    if (n++ >= 14) break;
                    final String line = d;
                    Item it = row(() -> line, null, () -> { });
                    it.enabled = () -> false;
                    items.add(it);
                }
                if (n == 0) { Item e = row(() -> Lang.t("data.nodiag"), null, () -> { }); e.enabled = () -> false; items.add(e); }
                items.add(button("opt.back", () -> goTo(panelBack == Screen.MODS ? Screen.MODS : Screen.OPTIONS)));
                break;
            }
            default:
                items.add(choice("opt.language", () -> Lang.nativeName(settings.language), () -> {
                    settings.language = Lang.next(settings.language);
                    Lang.load(settings.language);
                    settingsChanged = true;
                }));
                items.add(slider("opt.mouse", 0.02f, 0.40f, 0.01f, () -> settings.mouseSensitivity,
                        v -> settings.mouseSensitivity = v, v -> String.format("%.2f", v)));
                items.add(slider("opt.fov", 55f, 110f, 1f, () -> settings.fov,
                        v -> settings.fov = v, v -> Math.round(v) + "°"));
                items.add(slider("opt.view", 6f, 20f, 1f, () -> (float) settings.viewDistance,
                        v -> settings.viewDistance = Math.round(v), v -> Lang.f("fmt.chunks", Math.round(v))));
                items.add(slider("opt.camfx", 0f, 1.5f, 0.05f, () -> settings.cameraEffects,
                        v -> settings.cameraEffects = v, v -> Math.round(v * 100f) + "%"));
                items.add(slider("opt.screenfx", 0f, 1.5f, 0.05f, () -> settings.screenEffects,
                        v -> settings.screenEffects = v, v -> Math.round(v * 100f) + "%"));
                items.add(slider("opt.uiscale", 0.7f, 1.6f, 0.05f, () -> settings.uiScale,
                        v -> settings.uiScale = v, v -> Math.round(v * 100f) + "%"));
                items.add(choice("opt.preset", () -> presetLabel(), () -> { settings.cyclePreset(); settingsChanged = true; }));
                items.add(slider("opt.particles", 0f, 1.5f, 0.05f, () -> settings.particleDensity,
                        v -> settings.particleDensity = v, v -> v < 0.01f ? Lang.t("fmt.off") : Math.round(v * 100f) + "%"));
                items.add(slider("opt.ice", 0f, 1.5f, 0.1f, () -> settings.iceDetail,
                        v -> settings.iceDetail = v, v -> v < 0.05f ? Lang.t("fmt.off") : Math.round(v * 100f) + "%"));
                items.add(toggle("opt.wind", () -> settings.windAnimation, () -> settings.windAnimation = !settings.windAnimation));
                items.add(toggle("opt.vsync", () -> settings.vsync, () -> settings.vsync = !settings.vsync));
                items.add(toggle("opt.fullscreen", () -> settings.fullscreen, () -> settings.fullscreen = !settings.fullscreen));
                items.add(slider("opt.autosave", 0f, 15f, 1f, () -> (float) settings.autosaveMinutes,
                        v -> settings.autosaveMinutes = Math.round(v), v -> v < 0.5f ? Lang.t("fmt.off") : Lang.f("fmt.minutes", Math.round(v))));
                items.add(button("opt.data", () -> { panelBack = Screen.OPTIONS; goTo(Screen.DATA); }));
                items.add(toggle("opt.intro", () -> settings.showIntro, () -> settings.showIntro = !settings.showIntro));
                items.add(toggle("opt.debug", () -> settings.showDebug, () -> settings.showDebug = !settings.showDebug));
                items.add(button("opt.back", this::closeOptions));
        }
        selected = Math.max(0, Math.min(selected, items.size() - 1));
        if (!items.get(selected).enabled.get()) selected = firstEnabled();
    }

    private static String stateLabel(ModInfo m) {
        switch (m.state) {
            case LOADED: return Lang.t("mods.on");
            case DISABLED: return Lang.t("mods.off");
            case SAFE_MODE: return Lang.t("mods.safe");
            default: return Lang.t("mods.error") + ": " + m.reason;
        }
    }

    private String presetLabel() {
        int i = settings.presetIndex();
        if (i < 0) return Lang.t("preset.custom");
        return Lang.t("preset." + i);
    }

    private int firstEnabled() {
        for (int i = 0; i < items.size(); i++) if (items.get(i).enabled.get()) return i;
        return 0;
    }

    private void openOptions(Screen from) {
        optionsReturn = from;
        screen = Screen.OPTIONS;
        selected = 0;
        scroll = 0f;
        appear = 0f;
        rebuild();
    }

    private void closeOptions() {
        screen = optionsReturn;
        selected = 0;
        appear = 0f;
        settingsChanged = true;
        rebuild();
    }

    // ------------------------------------------------------------ uklad

    private static float ease(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }

    private float mainX() { return Math.max(48f, vw * 0.045f); }

    private float mainFirstY() {
        if (screen == Screen.PAUSE) return vh * 0.30f;
        float logoW = Math.min(vw * 0.27f, 360f);
        float logoH = logoW / (assets.logo != null ? assets.logo.aspect() : 1.98f);
        return 28f + logoH + 36f;
    }

    private float optPanelW() { return Math.min(vw - 40f, 660f); }
    private float optPanelH() { return vh - 40f; }
    private float optPanelX() { return (vw - optPanelW()) / 2f; }
    private float optPanelY() { return 20f; }
    private float optListTop() { return optPanelY() + 84f; }
    private float optListBottom() { return optPanelY() + optPanelH() - 64f; }

    /** Prostokat pozycji i w biezacym ukladzie (x, y, w, h) w buforze {@link #rect}. */
    private float[] rectOf(int i) {
        if (isPanel()) {
            float px = optPanelX() + 20f, pw = optPanelW() - 40f;
            if (i == items.size() - 1) {                       // "Wstecz" - stale na dole panelu
                rect[0] = px; rect[1] = optPanelY() + optPanelH() - 54f; rect[2] = pw; rect[3] = 40f;
            } else {
                rect[0] = px; rect[1] = optListTop() + i * (OPT_ROW_H + OPT_GAP) - scroll; rect[2] = pw; rect[3] = OPT_ROW_H;
            }
        } else {
            rect[0] = mainX(); rect[1] = mainFirstY() + i * MAIN_ITEM_H; rect[2] = Math.max(360f, vw * 0.34f); rect[3] = MAIN_ITEM_H - 6f;
        }
        return rect;
    }

    private boolean visible(int i, float my) {
        if (!isPanel() || i == items.size() - 1) return true;
        return my >= optListTop() && my <= optListBottom();
    }

    private void updateScrollBounds() {
        if (!isPanel()) { scroll = 0f; scrollMax = 0f; return; }
        float content = (items.size() - 1) * (OPT_ROW_H + OPT_GAP);
        float view = optListBottom() - optListTop();
        scrollMax = Math.max(0f, content - view);
        scroll = Math.max(0f, Math.min(scrollMax, scroll));
    }

    private void ensureVisible(int i) {
        if (!isPanel() || i >= items.size() - 1) return;
        float top = i * (OPT_ROW_H + OPT_GAP), bottom = top + OPT_ROW_H;
        float view = optListBottom() - optListTop();
        if (top < scroll) scroll = top;
        else if (bottom > scroll + view) scroll = bottom - view;
        scroll = Math.max(0f, Math.min(scrollMax, scroll));
    }

    // ------------------------------------------------------------ logika

    /** mx, my = pozycja kursora w jednostkach wirtualnych UI. */
    public void update(float dt, Input input, float mx, float my) {
        time += dt;
        appear = Math.min(1.6f, appear + dt);
        if (messageLife > 0f) messageLife -= dt;
        updateScrollBounds();

        if (input.wasPressed(GLFW_KEY_ESCAPE)) {
            if (renaming != null) { renaming = null; return; }
            if (confirmDelete) { confirmDelete = false; return; }
            if (screen == Screen.OPTIONS) { closeOptions(); return; }
            if (isPanel()) { items.get(items.size() - 1).onClick.run(); return; }
            if (screen == Screen.PAUSE) { pending = Action.RESUME; return; }
        }

        if (renaming != null) {
            renaming.append(input.consumeTyped());
            if (renaming.length() > 40) renaming.setLength(40);
            if (input.wasPressed(GLFW_KEY_BACKSPACE) && renaming.length() > 0) renaming.setLength(renaming.length() - 1);
            if (input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_KP_ENTER)) {
                boolean ok = manageId != null && SaveStore.rename(manageId, renaming.toString());
                setMessage(Lang.t(ok ? "saves.renamed" : "saves.rename.fail"));
                renaming = null;
                refreshSaves();
                rebuild();
            }
            return;                                  // podczas edycji nie obslugujemy reszty klawiszy
        }
        input.consumeTyped();
        float wheel = input.consumeScroll();
        if (wheel != 0f && isPanel()) {
            scroll = Math.max(0f, Math.min(scrollMax, scroll - wheel * 52f));
        }

        // mysz: podswietlenie tylko gdy kursor sie poruszyl (nie nadpisuje wyboru z klawiatury)
        boolean moved = Math.abs(mx - lastMx) > 0.5f || Math.abs(my - lastMy) > 0.5f;
        lastMx = mx;
        lastMy = my;
        if (moved && dragging < 0) {
            for (int i = 0; i < items.size(); i++) {
                float[] r = rectOf(i);
                if (visible(i, my) && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3] && items.get(i).enabled.get()) {
                    selected = i;
                }
            }
        }

        // klawiatura
        int before = selected;
        if (input.wasPressed(GLFW_KEY_DOWN) || input.wasPressed(GLFW_KEY_S)) moveSelection(1);
        if (input.wasPressed(GLFW_KEY_UP) || input.wasPressed(GLFW_KEY_W)) moveSelection(-1);
        if (selected != before) ensureVisible(selected);

        Item cur = items.get(selected);
        if (input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_SPACE) || input.wasPressed(GLFW_KEY_KP_ENTER)) {
            activate(cur);
        }
        if (input.wasPressed(GLFW_KEY_LEFT) || input.wasPressed(GLFW_KEY_A)) nudge(cur, -1);
        if (input.wasPressed(GLFW_KEY_RIGHT) || input.wasPressed(GLFW_KEY_D)) nudge(cur, 1);

        // klik / przeciaganie
        if (input.mouseClicked(GLFW_MOUSE_BUTTON_LEFT)) {
            for (int i = 0; i < items.size(); i++) {
                float[] r = rectOf(i);
                if (visible(i, my) && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3] && items.get(i).enabled.get()) {
                    selected = i;
                    Item it = items.get(i);
                    if (it.kind == KIND_SLIDER) {
                        dragging = i;
                    } else {
                        activate(it);
                    }
                    break;
                }
            }
        }
        if (dragging >= 0) {
            if (input.mouseDown(GLFW_MOUSE_BUTTON_LEFT) && dragging < items.size()) {
                Item it = items.get(dragging);
                float[] r = rectOf(dragging);
                float tx0 = r[0] + r[2] * 0.48f, tx1 = r[0] + r[2] - 84f;
                float t = Math.max(0f, Math.min(1f, (mx - tx0) / (tx1 - tx0)));
                setSlider(it, it.min + t * (it.max - it.min));
            } else {
                dragging = -1;
            }
        }

        // animacja podswietlenia (zalezy od dt, wiec ta sama predkosc przy kazdym FPS)
        float k = Math.min(1f, dt * 14f);
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            float target = (i == selected && it.enabled.get()) ? 1f : 0f;
            it.hover += (target - it.hover) * k;
        }
    }

    private void moveSelection(int dir) {
        int n = items.size();
        for (int k = 0; k < n; k++) {
            selected = (selected + dir + n) % n;
            if (items.get(selected).enabled.get()) break;
        }
    }

    private void activate(Item it) {
        if (!it.enabled.get()) return;
        if (it.kind == KIND_BUTTON || it.kind == KIND_CHOICE) it.onClick.run();
        else if (it.kind == KIND_TOGGLE) {
            it.toggleFlip.run();
            settingsChanged = true;
        }
    }

    private void nudge(Item it, int dir) {
        if (it.kind == KIND_SLIDER) setSlider(it, it.get.get() + dir * it.step);
        else if (it.kind == KIND_TOGGLE || it.kind == KIND_CHOICE) {
            if (it.kind == KIND_TOGGLE) { it.toggleFlip.run(); settingsChanged = true; }
            else it.onClick.run();
        }
    }

    private void setSlider(Item it, float v) {
        v = Math.max(it.min, Math.min(it.max, v));
        v = Math.round(v / it.step) * it.step;
        v = Math.max(it.min, Math.min(it.max, v));
        if (Math.abs(v - it.get.get()) > 1e-5f) {
            it.set.accept(v);
            settingsChanged = true;
        }
    }

    // ------------------------------------------------------------ rysowanie

    public void draw(Ui ui) {
        vw = ui.vw();
        vh = ui.vh();
        updateScrollBounds();
        if (isPanel()) drawOptions(ui);
        else drawMain(ui);

        if (messageLife > 0f && !message.isEmpty()) {
            ui.textCentered(message, vw / 2f, vh - 62f, 18f, Ui.withAlpha(Ui.argb(255, 255, 210, 120), Math.min(1f, messageLife)));
        }
        String hint = Lang.t("menu.hint") + (screen == Screen.PAUSE ? "     " + Lang.t("menu.hint.seed") : "");
        ui.textCentered(hint, vw / 2f, vh - 26f, 12f, DIM);
    }

    private void drawMain(Ui ui) {
        boolean main = screen == Screen.MAIN;
        float x0 = mainX();

        // czytelnosc na zywym tle: pas po lewej i delikatne przyciemnienie calosci
        if (!main) ui.rect(0, 0, vw, vh, Ui.argb(120, 4, 8, 14));
        ui.rectGradientH(0, 0, vw * 0.62f, vh, Ui.argb(main ? 190 : 205, 4, 9, 18), Ui.argb(0, 4, 9, 18));
        ui.rectGradient(0, vh * 0.70f, vw, vh * 0.30f, Ui.argb(0, 2, 6, 12), Ui.argb(120, 2, 6, 12));

        float a = ease(appear / 0.5f);
        if (main) {
            float logoW = Math.min(vw * 0.27f, 360f);
            assets.drawLogo(ui, x0 - 6f, 28f + (1f - a) * -14f, logoW, a);
            drawBuildInfo(ui);
        } else {
            ui.textOutlined(Lang.t("pause.title"), x0, vh * 0.12f, 60f, Ui.withAlpha(TEXT, a), Ui.withAlpha(OUTLINE, a), 2f);
            ui.rect(x0 + 2f, vh * 0.12f + 70f, 120f * a, 3f, ORANGE);
            if (!infoLine.isEmpty()) ui.text(infoLine, x0 + 2f, vh * 0.12f + 82f, 14f, Ui.withAlpha(DIM, a));
        }

        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            float[] r = rectOf(i);
            float st = ease((appear - 0.12f - i * 0.07f) / 0.38f);     // wejscie kolejnych pozycji
            float slide = (1f - st) * -46f + it.hover * 16f;
            boolean en = it.enabled.get();
            float y = r[1] + (r[3] - MAIN_SIZE * 1.05f) / 2f - 2f;

            // znacznik zaznaczenia: pionowa kreska + sciety klin
            if (it.hover > 0.01f && en) {
                float h = r[3] * 0.72f, my = r[1] + (r[3] - h) / 2f;
                ui.rect(x0 - 22f + slide * 0.2f, my, 5f * it.hover, h, Ui.withAlpha(ORANGE, it.hover * st));
                ui.rectGradientH(x0 - 14f + slide, r[1] + 2f, r[2] + 30f, r[3] - 4f, Ui.argb(Math.round(70 * it.hover * st), 120, 190, 255), Ui.argb(0, 120, 190, 255));
            }
            int base = !en ? Ui.argb(255, 110, 124, 146) : Ui.lerp(ITEM, TEXT, it.hover);
            ui.textOutlined(Lang.t(it.key), x0 + slide, y, MAIN_SIZE, Ui.withAlpha(base, st), Ui.withAlpha(OUTLINE, st), 1.7f);
        }

        // podpowiedz pod lista
        float endY = mainFirstY() + items.size() * MAIN_ITEM_H + 4f;
        if (main) {
            Item sel = items.get(selected);
            if (!sel.enabled.get() && sel.disabledKey != null) {
                ui.text(Lang.t(sel.disabledKey), x0, endY, 13f, DIM);
            } else if (saveInfo != null && canLoad) {
                ui.text(Lang.t("menu.save_prefix") + " " + saveInfo, x0, endY, 13f, DIM);
            }
        }
    }

    /** Informacje o wersji w prawym gornym rogu (jak na makiecie). */
    private void drawBuildInfo(Ui ui) {
        float rx = vw - 14f, y = 10f, s = 11.5f, lh = 14f;
        int c1 = Ui.argb(235, 226, 236, 248), c2 = Ui.argb(190, 160, 178, 202);
        ui.textRight("SUMMIT: BEYOND LIMITS", rx, y, s, c1);
        ui.textRight(Lang.f("build.version", Version.GAME, Version.build()), rx, y + lh, s, c2);
        ui.textRight(Lang.t("build.developer"), rx, y + lh * 3f, s, c2);
        ui.textRight("Powered by LWJGL 3 | Java " + System.getProperty("java.specification.version", "17") + " | OpenGL", rx, y + lh * 4f, s, c2);
    }

    private void drawOptions(Ui ui) {
        ui.rect(0, 0, vw, vh, Ui.argb(150, 4, 8, 14));
        float px = optPanelX(), py = optPanelY(), pw = optPanelW(), ph = optPanelH();
        float a = ease(appear / 0.35f);
        ui.rect(px, py, pw, ph, Ui.argb(Math.round(225 * a), 8, 15, 27));
        ui.rectOutline(px, py, pw, ph, 1f, Ui.argb(Math.round(110 * a), 150, 195, 240));
        ui.rect(px, py, pw, 3f, Ui.withAlpha(ORANGE, a));

        ui.textOutlined(Lang.t(panelTitleKey()), px + 24f, py + 18f, 38f, Ui.withAlpha(TEXT, a), Ui.withAlpha(OUTLINE, a), 1.4f);
        ui.rect(px + 24f, py + 66f, pw - 48f, 1f, Ui.argb(70, 150, 195, 240));

        // lista przewijana
        float top = optListTop(), bottom = optListBottom();
        ui.clipBegin(px, top, pw, bottom - top);
        for (int i = 0; i < items.size() - 1; i++) {
            float[] r = rectOf(i);
            if (r[1] + r[3] < top || r[1] > bottom) continue;
            drawOptionRow(ui, items.get(i), i == selected, r[0], r[1], r[2], r[3]);
        }
        ui.clipEnd();

        drawSavePreview(ui, a);

        // pasek przewijania
        if (scrollMax > 0f) {
            float view = bottom - top, content = view + scrollMax;
            float th = Math.max(24f, view * view / content);
            float ty = top + (view - th) * (scroll / scrollMax);
            ui.rect(px + pw - 9f, top, 3f, view, Ui.argb(50, 255, 255, 255));
            ui.rect(px + pw - 9f, ty, 3f, th, Ui.argb(190, 150, 195, 240));
        }

        ui.rect(px + 24f, bottom + 6f, pw - 48f, 1f, Ui.argb(70, 150, 195, 240));
        int last = items.size() - 1;
        float[] br = rectOf(last);
        Item back = items.get(last);
        boolean sel = selected == last;
        ui.rect(br[0], br[1], br[2], br[3], sel ? Ui.argb(200, 30, 58, 92) : Ui.argb(120, 14, 24, 40));
        if (sel) ui.rect(br[0], br[1], 4f, br[3], ORANGE);
        ui.rectOutline(br[0], br[1], br[2], br[3], 1f, Ui.argb(sel ? 150 : 70, 190, 215, 240));
        ui.textCentered(Lang.t(back.key), br[0] + br[2] / 2f, br[1] + (br[3] - 22f) / 2f - 1f, 22f, sel ? TEXT : ITEM);
    }

    private void drawOptionRow(Ui ui, Item it, boolean sel, float x, float y, float w, float h) {
        boolean en = it.enabled.get();
        float hv = it.hover;
        ui.rect(x, y, w, h, Ui.lerp(Ui.argb(110, 12, 20, 34), Ui.argb(205, 28, 54, 86), hv));
        if (hv > 0.02f) ui.rect(x, y, 4f, h, Ui.withAlpha(ORANGE, hv));
        ui.rectOutline(x, y, w, h, 1f, Ui.argb(Math.round(40 + 100 * hv), 190, 215, 240));
        int col = !en ? DIM : Ui.lerp(Ui.argb(255, 196, 208, 224), TEXT, hv);
        float ty = y + (h - 17f) / 2f - 1f;
        String label = it.labelFn != null ? it.labelFn.get() : Lang.t(it.key);
        String right = it.rightFn != null ? it.rightFn.get() : null;
        float maxLabel = right != null && !right.isEmpty() ? w * 0.5f : w - 40f;
        ui.text(clip(ui, label, 17f, maxLabel), x + 16f, ty, 17f, col);
        if (right != null && !right.isEmpty() && it.kind == KIND_BUTTON) {
            ui.textRight(clip(ui, right, 12.5f, w - maxLabel - 36f), x + w - 14f, ty + 3f, 12.5f, en ? DIM : Ui.argb(255, 100, 112, 130));
        }

        float rx = x + w - 14f;
        if (it.kind == KIND_TOGGLE) {
            boolean on = it.toggleGet.get();
            float bx = x + w - 62f, by = y + (h - 18f) / 2f;
            ui.rect(bx, by, 44f, 18f, on ? Ui.argb(255, 48, 128, 96) : Ui.argb(255, 58, 66, 80));
            ui.rect(on ? bx + 25f : bx + 2f, by + 2f, 17f, 14f, TEXT);
            ui.textRight(Lang.t(on ? "fmt.on" : "fmt.off"), bx - 8f, ty + 2f, 13f, on ? Ui.argb(255, 120, 215, 160) : DIM);
        } else if (it.kind == KIND_CHOICE) {
            String v = it.valueFn.get();
            ui.textRight("< " + v + " >", rx, ty, 17f, Ui.lerp(ACCENT, TEXT, hv));
        } else if (it.kind == KIND_SLIDER) {
            float tx0 = x + w * 0.48f, tx1 = x + w - 84f;
            float v = it.get.get();
            float t = (v - it.min) / (it.max - it.min);
            float cy = y + h / 2f;
            ui.rect(tx0, cy - 2f, tx1 - tx0, 4f, Ui.argb(90, 255, 255, 255));
            ui.rect(tx0, cy - 2f, (tx1 - tx0) * t, 4f, ACCENT);
            ui.disc(tx0 + (tx1 - tx0) * t, cy, 6.5f, Ui.lerp(Ui.argb(255, 190, 200, 215), TEXT, hv));
            ui.textRight(it.fmt.apply(v), rx, ty + 2f, 14f, col);
        }
    }
}
