package game;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.*;

/** Menu glowne, menu pauzy i opcje - obsluga myszy (klik, przeciaganie suwakow) i klawiatury. */
public class Menu {

    public enum Screen { MAIN, OPTIONS, PAUSE }

    public enum Action { NONE, CONTINUE, NEW_GAME, LOAD_GAME, SAVE_QUIT, RESUME, QUIT_TO_MAIN }

    private static final int KIND_BUTTON = 0, KIND_SLIDER = 1, KIND_TOGGLE = 2;

    private static class Item {
        int kind;
        String label;
        Runnable onClick;
        Supplier<Boolean> enabled = () -> true;
        float min, max, step;
        Supplier<Float> get;
        Consumer<Float> set;
        Function<Float, String> fmt;
        Supplier<Boolean> toggleGet;
        Runnable toggleFlip;
    }

    private static final int ACCENT = Ui.argb(255, 120, 190, 255);
    private static final int TEXT = Ui.argb(255, 236, 242, 248);
    private static final int DIM = Ui.argb(255, 120, 132, 148);

    private final Settings settings;
    private Screen screen = Screen.MAIN;
    private Screen optionsReturn = Screen.MAIN;
    private final List<Item> items = new ArrayList<>();
    private int selected = 0;
    private int dragging = -1;
    private float time;

    private Action pending = Action.NONE;
    private boolean settingsChanged;

    private boolean hasSession;
    private boolean canLoad;
    private String saveInfo;
    private String message = "";
    private float messageLife;

    // geometria ostatniego rysowania (do trafiania myszka)
    private float itemX, itemW = 430f, itemH = 42f, itemGap = 8f, firstY;

    public Menu(Settings settings) {
        this.settings = settings;
        rebuild();
    }

    // ------------------------------------------------------------ API

    public Screen getScreen() { return screen; }

    public void show(Screen s, boolean hasSession) {
        this.hasSession = hasSession;
        this.canLoad = SaveGame.exists();
        this.saveInfo = SaveGame.describe();
        screen = s;
        selected = 0;
        dragging = -1;
        rebuild();
    }

    public void setMessage(String m) {
        message = m;
        messageLife = 4f;
    }

    public Action consumeAction() {
        Action a = pending;
        pending = Action.NONE;
        return a;
    }

    public boolean consumeSettingsChanged() {
        boolean c = settingsChanged;
        settingsChanged = false;
        return c;
    }

    // ------------------------------------------------------------ budowa pozycji

    private Item button(String label, Runnable r) {
        Item i = new Item();
        i.kind = KIND_BUTTON;
        i.label = label;
        i.onClick = r;
        return i;
    }

    private Item slider(String label, float min, float max, float step, Supplier<Float> get,
                        Consumer<Float> set, Function<Float, String> fmt) {
        Item i = new Item();
        i.kind = KIND_SLIDER;
        i.label = label;
        i.min = min;
        i.max = max;
        i.step = step;
        i.get = get;
        i.set = set;
        i.fmt = fmt;
        return i;
    }

    private Item toggle(String label, Supplier<Boolean> get, Runnable flip) {
        Item i = new Item();
        i.kind = KIND_TOGGLE;
        i.label = label;
        i.toggleGet = get;
        i.toggleFlip = flip;
        return i;
    }

    private void rebuild() {
        items.clear();
        switch (screen) {
            case MAIN:
                if (hasSession) items.add(button("Wznów grę", () -> pending = Action.CONTINUE));
                items.add(button("Nowa gra", () -> pending = Action.NEW_GAME));
                Item load = button("Wczytaj grę", () -> pending = Action.LOAD_GAME);
                load.enabled = () -> canLoad;
                items.add(load);
                items.add(button("Opcje", () -> openOptions(Screen.MAIN)));
                items.add(button("Zapisz i wyjdź", () -> pending = Action.SAVE_QUIT));
                break;
            case PAUSE:
                items.add(button("Wznów", () -> pending = Action.RESUME));
                items.add(button("Opcje", () -> openOptions(Screen.PAUSE)));
                items.add(button("Wyjdź", () -> pending = Action.QUIT_TO_MAIN));
                break;
            default:
                items.add(slider("Czułość myszy", 0.02f, 0.40f, 0.01f, () -> settings.mouseSensitivity,
                        v -> settings.mouseSensitivity = v, v -> String.format("%.2f", v)));
                items.add(slider("Pole widzenia (FOV)", 55f, 110f, 1f, () -> settings.fov,
                        v -> settings.fov = v, v -> Math.round(v) + "°"));
                items.add(slider("Zasięg widzenia", 6f, 20f, 1f, () -> (float) settings.viewDistance,
                        v -> settings.viewDistance = Math.round(v), v -> Math.round(v) + " chunków"));
                items.add(slider("Efekty kamery", 0f, 1.5f, 0.05f, () -> settings.cameraEffects,
                        v -> settings.cameraEffects = v, v -> Math.round(v * 100f) + "%"));
                items.add(slider("Efekty ekranowe", 0f, 1.5f, 0.05f, () -> settings.screenEffects,
                        v -> settings.screenEffects = v, v -> Math.round(v * 100f) + "%"));
                items.add(slider("Skala interfejsu", 0.7f, 1.6f, 0.05f, () -> settings.uiScale,
                        v -> settings.uiScale = v, v -> Math.round(v * 100f) + "%"));
                items.add(toggle("Synchronizacja pionowa (VSync)", () -> settings.vsync, () -> settings.vsync = !settings.vsync));
                items.add(toggle("Pełny ekran", () -> settings.fullscreen, () -> settings.fullscreen = !settings.fullscreen));
                items.add(toggle("Informacje debug (F3)", () -> settings.showDebug, () -> settings.showDebug = !settings.showDebug));
                items.add(button("Wstecz", this::closeOptions));
        }
        selected = Math.max(0, Math.min(selected, items.size() - 1));
        if (!items.get(selected).enabled.get()) selected = firstEnabled();
    }

    private int firstEnabled() {
        for (int i = 0; i < items.size(); i++) if (items.get(i).enabled.get()) return i;
        return 0;
    }

    private void openOptions(Screen from) {
        optionsReturn = from;
        screen = Screen.OPTIONS;
        selected = 0;
        rebuild();
    }

    private void closeOptions() {
        screen = optionsReturn;
        selected = 0;
        settingsChanged = true;
        rebuild();
    }

    // ------------------------------------------------------------ logika

    /** mx, my = pozycja kursora w jednostkach wirtualnych UI. */
    public void update(float dt, Input input, float mx, float my) {
        time += dt;
        if (messageLife > 0f) messageLife -= dt;

        if (input.wasPressed(GLFW_KEY_ESCAPE)) {
            if (screen == Screen.OPTIONS) { closeOptions(); return; }
            if (screen == Screen.PAUSE) { pending = Action.RESUME; return; }
        }

        // mysz: podswietlenie tylko gdy kursor sie poruszyl (nie nadpisuje wyboru z klawiatury)
        boolean moved = Math.abs(mx - lastMx) > 0.5f || Math.abs(my - lastMy) > 0.5f;
        lastMx = mx;
        lastMy = my;
        if (moved && dragging < 0) {
            for (int i = 0; i < items.size(); i++) {
                float y = firstY + i * (itemH + itemGap);
                if (mx >= itemX && mx <= itemX + itemW && my >= y && my <= y + itemH && items.get(i).enabled.get()) {
                    selected = i;
                }
            }
        }

        // klawiatura
        if (input.wasPressed(GLFW_KEY_DOWN) || input.wasPressed(GLFW_KEY_S)) moveSelection(1);
        if (input.wasPressed(GLFW_KEY_UP) || input.wasPressed(GLFW_KEY_W)) moveSelection(-1);

        Item cur = items.get(selected);
        if (input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_SPACE) || input.wasPressed(GLFW_KEY_KP_ENTER)) {
            activate(cur);
        }
        if (input.wasPressed(GLFW_KEY_LEFT) || input.wasPressed(GLFW_KEY_A)) nudge(cur, -1);
        if (input.wasPressed(GLFW_KEY_RIGHT) || input.wasPressed(GLFW_KEY_D)) nudge(cur, 1);

        // klik / przeciaganie
        if (input.mouseClicked(GLFW_MOUSE_BUTTON_LEFT)) {
            for (int i = 0; i < items.size(); i++) {
                float y = firstY + i * (itemH + itemGap);
                if (mx >= itemX && mx <= itemX + itemW && my >= y && my <= y + itemH && items.get(i).enabled.get()) {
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
            if (input.mouseDown(GLFW_MOUSE_BUTTON_LEFT)) {
                Item it = items.get(dragging);
                float tx0 = itemX + itemW * 0.52f, tx1 = itemX + itemW - 70f;
                float t = Math.max(0f, Math.min(1f, (mx - tx0) / (tx1 - tx0)));
                setSlider(it, it.min + t * (it.max - it.min));
            } else {
                dragging = -1;
            }
        }
    }

    private float lastMx = -1f, lastMy = -1f;

    private void moveSelection(int dir) {
        int n = items.size();
        for (int k = 0; k < n; k++) {
            selected = (selected + dir + n) % n;
            if (items.get(selected).enabled.get()) break;
        }
    }

    private void activate(Item it) {
        if (!it.enabled.get()) return;
        if (it.kind == KIND_BUTTON) it.onClick.run();
        else if (it.kind == KIND_TOGGLE) {
            it.toggleFlip.run();
            settingsChanged = true;
        }
    }

    private void nudge(Item it, int dir) {
        if (it.kind == KIND_SLIDER) setSlider(it, it.get.get() + dir * it.step);
        else if (it.kind == KIND_TOGGLE) {
            it.toggleFlip.run();
            settingsChanged = true;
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
        float vw = ui.vw(), vh = ui.vh();
        boolean main = screen == Screen.MAIN;

        // tlo: ciemna nakladka (menu glowne: pas po lewej, reszta - pauza/opcje: cala scena przyciemniona)
        if (main) {
            for (int i = 0; i < 12; i++) {
                ui.rect(i * 50f, 0, 50f, vh, Ui.argb(Math.round(150 * (1f - i / 12f)), 4, 8, 14));
            }
        } else {
            ui.rect(0, 0, vw, vh, Ui.argb(150, 4, 8, 14));
        }

        itemX = main ? 90f : (vw - itemW) / 2f;
        float titleY;
        if (main) {
            titleY = vh * 0.12f;
            ui.textShadow("SUMMIT", itemX, titleY, 88f, TEXT);
            ui.textShadow("B E Y O N D   L I M I T S", itemX + 4f, titleY + 92f, 24f, ACCENT);
            ui.text("wersja 0.2.0", itemX + 4f, titleY + 124f, 12f, DIM);
            firstY = vh * 0.12f + 170f;
        } else {
            String title = screen == Screen.PAUSE ? "PAUZA" : "OPCJE";
            float total = items.size() * (itemH + itemGap);
            titleY = Math.max(24f, (vh - total) / 2f - 80f);
            ui.textCentered(title, vw / 2f, titleY, 46f, TEXT);
            firstY = titleY + 76f;
        }

        for (int i = 0; i < items.size(); i++) drawItem(ui, items.get(i), i, firstY + i * (itemH + itemGap));

        // opis zapisu pod "Wczytaj grę"
        if (main && saveInfo != null) {
            ui.text("Zapis: " + saveInfo, itemX, firstY + items.size() * (itemH + itemGap) + 6f, 12f, DIM);
        }
        if (messageLife > 0f && !message.isEmpty()) {
            ui.textCentered(message, vw / 2f, vh - 60f, 18f, Ui.withAlpha(Ui.argb(255, 255, 210, 120), Math.min(1f, messageLife)));
        }
        ui.textCentered("W/S lub mysz: wybór     Enter lub klik: zatwierdź     Esc: wstecz",
                vw / 2f, vh - 26f, 12f, DIM);
    }

    private void drawItem(Ui ui, Item it, int index, float y) {
        boolean sel = index == selected;
        boolean en = it.enabled.get();
        float x = itemX, w = itemW, h = itemH;
        int bg = sel && en ? Ui.argb(190, 30, 56, 86) : Ui.argb(120, 10, 16, 26);
        ui.rect(x, y, w, h, bg);
        if (sel && en) ui.rect(x, y, 4f, h, ACCENT);
        ui.rectOutline(x, y, w, h, 1f, Ui.argb(sel ? 140 : 60, 190, 215, 240));
        int col = !en ? DIM : (sel ? TEXT : Ui.argb(255, 200, 210, 222));

        if (it.kind == KIND_BUTTON) {
            ui.text(it.label, x + 20f, y + (h - 22f) / 2f, 22f, col);
        } else if (it.kind == KIND_TOGGLE) {
            ui.text(it.label, x + 20f, y + (h - 17f) / 2f, 17f, col);
            boolean on = it.toggleGet.get();
            float bx = x + w - 66f;
            ui.rect(bx, y + 11f, 46f, 20f, on ? Ui.argb(255, 50, 130, 90) : Ui.argb(255, 60, 66, 76));
            ui.rect(on ? bx + 26f : bx + 2f, y + 13f, 18f, 16f, TEXT);
        } else {
            ui.text(it.label, x + 20f, y + (h - 17f) / 2f, 17f, col);
            float tx0 = x + w * 0.52f, tx1 = x + w - 70f;
            float v = it.get.get();
            float t = (v - it.min) / (it.max - it.min);
            ui.rect(tx0, y + h / 2f - 2f, tx1 - tx0, 4f, Ui.argb(140, 255, 255, 255));
            ui.rect(tx0, y + h / 2f - 2f, (tx1 - tx0) * t, 4f, ACCENT);
            ui.disc(tx0 + (tx1 - tx0) * t, y + h / 2f, 7f, sel ? TEXT : Ui.argb(255, 190, 200, 215));
            ui.textRight(it.fmt.apply(v), x + w - 12f, y + (h - 14f) / 2f, 14f, col);
        }
    }
}
