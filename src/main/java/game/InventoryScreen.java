package game;

import game.items.ItemType;

import static org.lwjgl.glfw.GLFW.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Ekran ekwipunku (0.3.1, uklad wg makiety): pasek stanu u gory, po lewej plecak 6x3 z zakladkami kategorii i karta
 * przedmiotu (ZALOZ / UZYJ / UPUSC), po prawej wyposazenie (9 slotow) albo depozyt obozu/namiotu, na dole szybki
 * dostep 1-5. Obsluga myszy (LPM wybor, dwuklik lub PPM = akcja domyslna) i klawiszy 1-5 (przypisanie do szybkiego
 * dostepu). Gra jest zatrzymana, gdy ekran jest otwarty.
 * <p>0.3.4: przeciagnij i upusc (plecak, depozyt, wyposazenie, pasek szybkiego dostepu - takze zamiana slotow paska
 * i usuniecie przypisania przez upuszczenie poza panelem), Shift + klik = szybki transfer plecak/depozyt, przyciski
 * dzielenia stosu (polowa / 1 szt.), sortowanie plecaka i depozytu, liczniki na zakladkach kategorii, filtr
 * przyciemnia tez niepasujace przedmioty w depozycie. Logika operacji: {@link InventoryActions}.
 */
public final class InventoryScreen {

    private static final InventoryActions.Zone NONE = InventoryActions.Zone.NONE, PACK = InventoryActions.Zone.PACK,
            WORN = InventoryActions.Zone.WORN, DEPOT = InventoryActions.Zone.DEPOT, QUICK = InventoryActions.Zone.QUICK;
    private static final float DRAG_START_PX = 6f;

    private static final int PANEL = Ui.argb(205, 14, 20, 30);
    private static final int EDGE = Ui.argb(140, 120, 135, 155);
    private static final int SLOT = Ui.argb(255, 22, 28, 38);
    private static final int SLOT_EDGE = Ui.argb(255, 78, 90, 108);
    private static final int TEXT = Ui.argb(255, 236, 242, 248);
    private static final int DIM = Ui.argb(255, 150, 165, 182);
    private static final int ORANGE = Ui.argb(255, 255, 140, 20);
    private static final int BAD = Ui.argb(255, 240, 85, 75);
    private static final int GOOD = Ui.argb(255, 60, 200, 70);

    private static final ItemType.Cat[] TAB_CATS = {null, ItemType.Cat.CLIMB, ItemType.Cat.CLOTHES, ItemType.Cat.SURVIVAL, ItemType.Cat.FOOD, ItemType.Cat.TOOLS};
    private static final String[] TAB_KEYS = {"inv.tab.all", "inv.tab.climb", "inv.tab.clothes", "inv.tab.survival", "inv.tab.food", "inv.tab.tools"};
    private static final ItemType.Slot[] LEFT_COL = {ItemType.Slot.HELMET, ItemType.Slot.GOGGLES, ItemType.Slot.JACKET, ItemType.Slot.GLOVES};
    private static final ItemType.Slot[] RIGHT_COL = {ItemType.Slot.BACKPACK, ItemType.Slot.HARNESS, ItemType.Slot.BOOTS, ItemType.Slot.CRAMPONS};

    private int tab;
    private InventoryActions.Zone selZone = NONE;
    private int selIdx = -1;
    private boolean depotTab;
    private float time;
    private long lastClickMs;
    private InventoryActions.Zone lastClickZone = NONE;

    // --- przeciaganie (0.3.4)
    private InventoryActions.Zone dragZone = NONE;      // zrodlo wcisniecia LPM (kandydat do przeciagania)
    private int dragIdx = -1;
    private boolean dragging;
    private float pressX, pressY;
    private final float[] sortPackR = new float[4], sortDepotR = new float[4];
    private final float[][] splitR = new float[2][4];
    private int lastClickIdx = -1;

    // --- uklad (liczony co klatke)
    private float x0, W, stripY, stripH, panelsY, leftX, leftW, leftH, rightX, rightW;
    private float tabY, gridX, gridY, slot, gap, detailY, detailH;
    private float quickX, quickY, quickSize;
    private final float[][] tabR = new float[6][4];
    private final float[][] gridR = new float[18][4];
    private final float[][] wornR = new float[9][4];
    private final float[][] depotR = new float[18][4];
    private final float[][] quickR = new float[Expedition.QUICK_SLOTS][4];
    private final float[][] btnR = new float[3][4];
    private int[] view = new int[18];
    private float sil[] = new float[4];

    public void reset() {
        selZone = NONE;
        selIdx = -1;
        lastClickZone = NONE;
        cancelDrag();
    }

    private void cancelDrag() {
        dragZone = NONE;
        dragIdx = -1;
        dragging = false;
    }

    /** Czy trwa przeciaganie (dla podgladu i testow). */
    public boolean isDragging() { return dragging; }

    /** Tylko podglad programowy (tools/UiPreview): ustawia stan przeciagania bez myszy. */
    void previewDrag(InventoryActions.Zone z, int idx) {
        dragZone = z;
        dragIdx = idx;
        dragging = z != NONE;
    }

    public void setDepotTab(boolean on) { depotTab = on; }
    public boolean isDepotTab() { return depotTab; }

    // ============================================================ uklad

    private void layout(float vw, float vh) {
        W = Math.min(vw - 32f, 1240f);
        x0 = (vw - W) / 2f;
        stripY = 12f;
        stripH = 0f;           // pasek stanu przeniesiony do HUD
        panelsY = stripY + stripH + 8f;
        quickSize = Math.max(44f, Math.min(64f, vh * 0.085f));
        float quickH = quickSize + 26f;
        quickY = vh - quickH - 8f;
        float availH = quickY - 8f - panelsY;
        leftW = W * 0.585f;
        gap = 8f;
        detailH = 112f;
        float slotW = (leftW - 24f - 5f * gap) / 6f;
        float slotH = (availH - (42f + 42f + 2f * gap + 12f + detailH + 12f)) / 3f;
        slot = Math.max(46f, Math.min(slotW, slotH));
        leftH = 42f + 42f + 3f * slot + 2f * gap + 12f + detailH + 12f;
        leftX = x0;
        rightX = x0 + leftW + 14f;
        rightW = W - leftW - 14f;

        // zakladki
        tabY = panelsY + 44f;
        float tw = (leftW - 24f - 5f * 6f) / 6f;
        for (int i = 0; i < 6; i++) set(tabR[i], leftX + 12f + i * (tw + 6f), tabY, tw, 30f);
        // siatka
        gridX = leftX + 12f + (leftW - 24f - (6f * slot + 5f * gap)) / 2f;
        gridY = tabY + 42f;
        for (int i = 0; i < 18; i++) set(gridR[i], gridX + (i % 6) * (slot + gap), gridY + (i / 6) * (slot + gap), slot, slot);
        // karta przedmiotu
        detailY = gridY + 3f * slot + 2f * gap + 12f;
        float bx = leftX + leftW - 12f - 170f;
        float bh = (detailH - 12f - 2f * 6f) / 3f;
        for (int i = 0; i < 3; i++) set(btnR[i], bx, detailY + 6f + i * (bh + 6f), 170f, bh);

        // wyposazenie
        float contentTop = panelsY + 52f;
        float contentH = leftH - 52f - 12f;
        float pitch = contentH / 4.5f;
        float es = Math.min(pitch - 22f, rightW * 0.22f);
        for (int i = 0; i < 4; i++) {
            set(wornR[LEFT_COL[i].ordinal()], rightX + 14f, contentTop + 14f + i * pitch, es, es);
            set(wornR[RIGHT_COL[i].ordinal()], rightX + rightW - 14f - es, contentTop + 14f + i * pitch, es, es);
        }
        float axeS = Math.min(es, pitch - 20f);
        set(wornR[ItemType.Slot.AXE.ordinal()], rightX + rightW / 2f - axeS / 2f, contentTop + 14f + 4f * pitch, axeS, axeS);
        set(sil, rightX + 14f + es + 26f, contentTop + 4f, rightW - 2f * (14f + es + 26f), 4f * pitch - 4f);

        // depozyt 6x3
        float ds = Math.max(40f, Math.min(74f, (rightW - 24f - 5f * gap) / 6f));
        float dgx = rightX + (rightW - (6f * ds + 5f * gap)) / 2f, dgy = panelsY + 70f;
        for (int i = 0; i < 18; i++) set(depotR[i], dgx + (i % 6) * (ds + gap), dgy + (i / 6) * (ds + gap), ds, ds);

        // przyciski: sortowanie (naglowki paneli), dzielenie stosu (karta przedmiotu, obok przyciskow akcji)
        set(sortPackR, leftX + 232f, panelsY + 7f, 96f, 26f);
        set(sortDepotR, rightX + rightW - 14f - 96f, panelsY + 40f, 96f, 24f);
        for (int i = 0; i < 2; i++) set(splitR[i], btnR[0][0] - 8f - 96f, btnR[i][1], 96f, btnR[i][3]);

        // szybki dostep
        quickX = vw / 2f - (Expedition.QUICK_SLOTS * (quickSize + 8f) - 8f) / 2f;
        for (int i = 0; i < Expedition.QUICK_SLOTS; i++) set(quickR[i], quickX + i * (quickSize + 8f), quickY + 22f, quickSize, quickSize);
    }

    private static void set(float[] r, float x, float y, float w, float h) {
        r[0] = x; r[1] = y; r[2] = w; r[3] = h;
    }

    private static boolean hit(float[] r, float mx, float my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    private int[] buildView(Expedition ex) {
        int[] v = new int[18];
        java.util.Arrays.fill(v, -1);
        ItemType.Cat f = TAB_CATS[tab];
        int k = 0;
        for (int i = 0; i < ex.pack.size(); i++) {
            Stack s = ex.pack.get(i);
            if (f == null) { v[i] = i; continue; }
            if (s != null && s.type.cat == f && k < 18) v[k++] = i;
        }
        return v;
    }

    // ============================================================ logika

    private Stack selected(Expedition ex, Inventory depot) {
        switch (selZone) {
            case PACK: return selIdx >= 0 && selIdx < ex.pack.size() ? ex.pack.get(selIdx) : null;
            case QUICK: return null;
            case WORN: return selIdx >= 0 && selIdx < ex.worn.length ? ex.worn[selIdx] : null;
            case DEPOT: return depot != null && selIdx >= 0 && selIdx < depot.size() ? depot.get(selIdx) : null;
            default: return null;
        }
    }

    /** Aktualizacja: klikniecia i klawisze. Zwraca true, gdy ekran ma zostac zamkniety. */
    public boolean update(float dt, Input in, float mx, float my, float vw, float vh, Session s, Weather w) {
        time += dt;
        layout(vw, vh);
        Expedition ex = s.exp;
        String[] lbl = new String[1];
        Inventory depot = ex.activeDepot(s, lbl);
        if (depot == null) depotTab = false;
        view = buildView(ex);

        if (in.wasPressed(GLFW_KEY_ESCAPE) || in.wasPressed(GLFW_KEY_I) || in.wasPressed(GLFW_KEY_TAB)) return true;
        if (in.wasPressed(GLFW_KEY_E) && depot != null) depotTab = !depotTab;

        Stack sel = selected(ex, depot);
        if (sel == null) { selZone = NONE; selIdx = -1; }

        // klawisze 1-5: przypisanie wybranego (lub wskazanego) przedmiotu do szybkiego dostepu
        for (int q = 0; q < Expedition.QUICK_SLOTS; q++) {
            if (in.wasPressed(GLFW_KEY_1 + q)) {
                Stack target = sel != null && selZone != WORN ? sel : hovered(ex, depot, mx, my);
                if (target != null) InventoryActions.assignQuick(ex, q, target.type);
            }
        }

        // ---- przeciaganie: start po przesunieciu kursora, upuszczenie po puszczeniu LPM
        boolean leftDown = in.mouseDown(GLFW_MOUSE_BUTTON_LEFT);
        if (dragZone != NONE) {
            if (!dragging && leftDown && Math.hypot(mx - pressX, my - pressY) > DRAG_START_PX && dragSource(ex, depot) != null) dragging = true;
            if (!leftDown) {
                if (dragging) {
                    int[] tgt = new int[1];
                    InventoryActions.Zone tz = targetAt(mx, my, depot, tgt);
                    if (!(tz == dragZone && tgt[0] == dragIdx) && !(tz == NONE && tgt[0] == -2)) {
                        boolean ok = InventoryActions.drop(ex, depot, dragZone, dragIdx, tz, tgt[0]);
                        if (ok && (tz == PACK || tz == DEPOT || tz == WORN)) { selZone = tz; selIdx = tz == PACK && tgt[0] < 0 ? -1 : tgt[0]; }
                        else if (ok) { selZone = NONE; selIdx = -1; }
                    }
                } else if (dragZone == QUICK && selZone == NONE) {
                    ex.useQuick(dragIdx, s, w);                 // zwykle klikniecie slotu paska = uzycie
                }
                cancelDrag();
            }
        }

        boolean left = in.mouseClicked(GLFW_MOUSE_BUTTON_LEFT), right = in.mouseClicked(GLFW_MOUSE_BUTTON_RIGHT);
        if (!left && !right) return false;
        boolean shift = in.isDown(GLFW_KEY_LEFT_SHIFT) || in.isDown(GLFW_KEY_RIGHT_SHIFT);

        // zakladki
        for (int i = 0; i < 6 && left; i++) if (hit(tabR[i], mx, my)) { tab = i; return false; }
        if (left && depot != null) {
            if (hit(tabEquip(), mx, my)) { depotTab = false; return false; }
            if (hit(tabDepot(), mx, my)) { depotTab = true; return false; }
        }
        // sortowanie
        if (left && hit(sortPackR, mx, my)) { ex.pack.sort(); selZone = NONE; selIdx = -1; return false; }
        if (left && depotTab && depot != null && hit(sortDepotR, mx, my)) { depot.sort(); selZone = NONE; selIdx = -1; return false; }
        // przyciski karty i dzielenie stosu
        if (left && sel != null) {
            for (int b = 0; b < 3; b++) if (hit(btnR[b], mx, my)) { runButton(b, s, w, ex, depot, sel); return false; }
            Inventory si = selZone == PACK ? ex.pack : selZone == DEPOT ? depot : null;
            if (si != null && InventoryActions.canSplit(sel)) {
                for (int b = 0; b < 2; b++) {
                    if (!hit(splitR[b], mx, my)) continue;
                    int to = b == 0 ? InventoryActions.splitHalf(si, selIdx) : InventoryActions.splitOne(si, selIdx);
                    if (to < 0) ex.notify(Lang.t(selZone == PACK ? "exp.full.slots" : "exp.depot.full"));
                    return false;
                }
            }
        }
        // szybki dostep
        for (int q = 0; q < Expedition.QUICK_SLOTS; q++) {
            if (!hit(quickR[q], mx, my)) continue;
            if (left && sel != null && selZone != WORN) {
                InventoryActions.assignQuick(ex, q, sel.type);
            } else if (right) {
                ex.quick[q] = null;
            } else if (left) {
                beginPress(QUICK, q, mx, my);                    // uzycie po puszczeniu (albo przeciaganie)
            }
            return false;
        }
        // sloty
        for (int g = 0; g < 18; g++) {
            if (!hit(gridR[g], mx, my) || view[g] < 0) continue;
            if (left && shift && depot != null) { InventoryActions.quickTransfer(ex, depot, PACK, view[g]); selZone = NONE; selIdx = -1; return false; }
            clickSlot(PACK, view[g], left, s, w, ex, depot);
            if (left) beginPress(PACK, view[g], mx, my);
            return false;
        }
        if (!depotTab) {
            for (int k = 0; k < 9; k++) {
                if (hit(wornR[k], mx, my) && ex.worn[k] != null) {
                    clickSlot(WORN, k, left, s, w, ex, depot);
                    if (left) beginPress(WORN, k, mx, my);
                    return false;
                }
            }
        } else if (depot != null) {
            for (int k = 0; k < 18; k++) {
                if (hit(depotR[k], mx, my) && depot.get(k) != null) {
                    if (left && shift) { InventoryActions.quickTransfer(ex, depot, DEPOT, k); selZone = NONE; selIdx = -1; return false; }
                    clickSlot(DEPOT, k, left, s, w, ex, depot);
                    if (left) beginPress(DEPOT, k, mx, my);
                    return false;
                }
            }
        }
        if (left) { selZone = NONE; selIdx = -1; }
        return false;
    }

    private void beginPress(InventoryActions.Zone z, int idx, float mx, float my) {
        dragZone = z;
        dragIdx = idx;
        dragging = false;
        pressX = mx;
        pressY = my;
    }

    /** Przeciagany stos (albo null; dla paska szybkiego dostepu - null, uzyj {@link #dragQuickType}). */
    private Stack dragSource(Expedition ex, Inventory depot) {
        switch (dragZone) {
            case PACK: return ex.pack.get(dragIdx);
            case DEPOT: return depot == null ? null : depot.get(dragIdx);
            case WORN: return dragIdx >= 0 && dragIdx < ex.worn.length ? ex.worn[dragIdx] : null;
            case QUICK: return ex.quick[dragIdx] == null ? null : Stack.of(ex.quick[dragIdx], 1);
            default: return null;
        }
    }

    /** Cel upuszczenia pod kursorem. {@code idxOut[0]}: slot (PACK: -1 = pusta komorka widoku z filtrem). */
    private InventoryActions.Zone targetAt(float mx, float my, Inventory depot, int[] idxOut) {
        idxOut[0] = -1;
        for (int g = 0; g < 18; g++) if (hit(gridR[g], mx, my)) { idxOut[0] = view[g]; return PACK; }
        for (int q = 0; q < Expedition.QUICK_SLOTS; q++) if (hit(quickR[q], mx, my)) { idxOut[0] = q; return QUICK; }
        if (!depotTab) {
            for (int k = 0; k < 9; k++) if (hit(wornR[k], mx, my)) { idxOut[0] = k; return WORN; }
        } else if (depot != null) {
            for (int k = 0; k < 18; k++) if (hit(depotR[k], mx, my)) { idxOut[0] = k; return DEPOT; }
        }
        // poza slotami: w obrebie paneli = anuluj (-2); poza panelami = "nigdzie" (-1, np. usuniecie przypisania paska)
        boolean inPanels = (mx >= leftX && mx <= rightX + rightW && my >= panelsY && my <= panelsY + leftH)
                || (my >= quickY && my <= quickY + quickSize + 30f && mx >= quickR[0][0] - 8f && mx <= quickR[Expedition.QUICK_SLOTS - 1][0] + quickSize + 8f);
        idxOut[0] = inPanels ? -2 : -1;
        return NONE;
    }

    private float[] tabEquip() { return new float[]{rightX + 150f, panelsY + 6f, 120f, 28f}; }
    private float[] tabDepot() { return new float[]{rightX + 150f + 126f, panelsY + 6f, 120f, 28f}; }

    private Stack hovered(Expedition ex, Inventory depot, float mx, float my) {
        for (int g = 0; g < 18; g++) if (hit(gridR[g], mx, my) && view[g] >= 0) return ex.pack.get(view[g]);
        if (depotTab && depot != null) for (int k = 0; k < 18; k++) if (hit(depotR[k], mx, my)) return depot.get(k);
        return null;
    }

    private void clickSlot(InventoryActions.Zone z, int idx, boolean left, Session s, Weather w, Expedition ex, Inventory depot) {
        long now = System.currentTimeMillis();
        boolean dbl = left && z == lastClickZone && idx == lastClickIdx && now - lastClickMs < 320;
        selZone = z;
        selIdx = idx;
        lastClickZone = z;
        lastClickIdx = idx;
        lastClickMs = now;
        if (dbl || !left) {
            Stack sel = selected(ex, depot);
            if (sel != null) runButton(0, s, w, ex, depot, sel);
        }
    }

    /** Etykiety przyciskow karty dla wybranego stosu: [0] glowny, [1] uzyj, [2] upusc (null = niedostepny). */
    private String[] buttonLabels(Expedition ex, Inventory depot, Stack sel) {
        String[] l = new String[3];
        if (sel == null) return l;
        switch (selZone) {
            case PACK:
                if (depotTab && depot != null) l[0] = "inv.btn.store";
                else if (sel.type.slot != null) l[0] = "inv.btn.equip";
                else if (sel.type.use != ItemType.Use.NONE) l[0] = "inv.btn.use";
                if (sel.type.use != ItemType.Use.NONE && !"inv.btn.use".equals(l[0])) l[1] = "inv.btn.use";
                l[2] = "inv.btn.drop";
                break;
            case WORN:
                l[0] = "inv.btn.unequip";
                break;
            case DEPOT:
                l[0] = "inv.btn.take";
                break;
            default:
                break;
        }
        return l;
    }

    private void runButton(int b, Session s, Weather w, Expedition ex, Inventory depot, Stack sel) {
        String[] l = buttonLabels(ex, depot, sel);
        if (l[b] == null) return;
        switch (l[b]) {
            case "inv.btn.equip": ex.equip(selIdx); selZone = NONE; selIdx = -1; break;
            case "inv.btn.use": ex.use(sel, s, w); break;
            case "inv.btn.drop": ex.drop(selIdx, s); selZone = NONE; selIdx = -1; break;
            case "inv.btn.unequip": ex.unequip(ItemType.Slot.values()[selIdx]); selZone = NONE; selIdx = -1; break;
            case "inv.btn.store": ex.store(selIdx, depot); selZone = NONE; selIdx = -1; break;
            case "inv.btn.take": ex.take(depot, selIdx); selZone = NONE; selIdx = -1; break;
            default: break;
        }
    }

    // ============================================================ rysowanie

    public void draw(Ui ui, Session s, Weather w, float mx, float my) {
        layout(ui.vw(), ui.vh());
        Expedition ex = s.exp;
        Vitals v = s.vitals;
        String[] lbl = new String[1];
        Inventory depot = ex.activeDepot(s, lbl);
        if (depot == null) depotTab = false;
        view = buildView(ex);
        Stack sel = selected(ex, depot);
        float vw = ui.vw(), vh = ui.vh();

        ui.rect(0f, 0f, vw, vh, Ui.argb(150, 4, 8, 14));

        // ------------------------------------------------ lewy panel: ekwipunek
        panel(ui, leftX, panelsY, leftW, leftH);
        header(ui, leftX, panelsY, 220f, Lang.t("inv.title"), true);
        float kg = ex.pack.weightKg(), cap = ex.capacityKg();
        String wt = String.format("%.1f / %.0f kg", kg, cap);
        ui.textRight(wt, leftX + leftW - 18f, panelsY + 10f, 19f, kg > cap ? BAD : TEXT);
        smallButton(ui, sortPackR, Lang.t("inv.sort"), mx, my, true);
        for (int i = 0; i < 6; i++) {
            float[] r = tabR[i];
            boolean on = tab == i, hv = hit(r, mx, my);
            ui.rect(r[0], r[1], r[2], r[3], on ? ORANGE : (hv ? Ui.argb(255, 62, 72, 88) : Ui.argb(255, 46, 55, 70)));
            ui.rectOutline(r[0], r[1], r[2], r[3], 1f, on ? ORANGE : SLOT_EDGE);
            int n = InventoryActions.countIn(ex.pack, TAB_CATS[i]);
            String label = Lang.t(TAB_KEYS[i]);
            String cnt = String.valueOf(n);
            float lw = ui.textWidth(label, 13f), cw = ui.textWidth(cnt, 11f) + 8f;
            float lx = r[0] + (r[2] - lw - (i > 0 ? cw + 4f : 0f)) / 2f;
            ui.text(label, lx, r[1] + 7f, 13f, on ? Ui.argb(255, 255, 255, 255) : TEXT);
            if (i > 0) {                                                       // licznik stosow kategorii (0.3.4)
                float bx = lx + lw + 4f;
                ui.rect(bx, r[1] + 7f, cw, 16f, on ? Ui.argb(120, 0, 0, 0) : Ui.argb(255, 30, 36, 48));
                ui.text(cnt, bx + 4f, r[1] + 8f, 11f, n == 0 ? DIM : (on ? Ui.argb(255, 255, 255, 255) : TEXT));
            }
        }
        for (int g = 0; g < 18; g++) {
            float[] r = gridR[g];
            Stack st = view[g] >= 0 ? ex.pack.get(view[g]) : null;
            boolean isSel = selZone == PACK && st != null && selIdx == view[g];
            slotBox(ui, r, isSel, hit(r, mx, my) && st != null);
            if (st != null) ItemIcons.draw(ui, st, r[0], r[1], r[2]);
            if (st != null) quickBadge(ui, ex, st.type, r);
            if (dragging && dragZone == PACK && st != null && view[g] == dragIdx) ui.rect(r[0], r[1], r[2], r[3], Ui.argb(160, 10, 14, 20));
        }
        detailCard(ui, ex, depot, sel, mx, my);

        // ------------------------------------------------ prawy panel: wyposazenie / depozyt
        panel(ui, rightX, panelsY, rightW, leftH);
        // przy depozycie zakladki WYPOSAZENIE / DEPOZYT pelnia role tytulu (dlugi tytul nachodzil na zakladki)
        header(ui, rightX, panelsY, 140f, depot != null ? "" : Lang.t(depotTab ? "inv.depot" : "inv.equipment"), false);
        if (depot != null) {
            tabButton(ui, tabEquip(), Lang.t("inv.equipment"), !depotTab, mx, my);
            tabButton(ui, tabDepot(), Lang.t("inv.depot"), depotTab, mx, my);
        }
        if (!depotTab) drawWorn(ui, ex, mx, my);
        else { drawDepot(ui, depot, lbl[0], mx, my); smallButton(ui, sortDepotR, Lang.t("inv.sort"), mx, my, true); }

        // ------------------------------------------------ szybki dostep
        float qx = quickR[0][0];
        ui.rect(qx - 4f, quickY, 150f, 22f, Ui.argb(230, 24, 30, 40));
        ui.triangle(qx + 4f, quickY + 18f, qx + 14f, quickY + 4f, qx + 12f, quickY + 18f, ORANGE);
        ui.text(Lang.t("inv.quick"), qx + 20f, quickY + 4f, 13f, TEXT);
        for (int q = 0; q < Expedition.QUICK_SLOTS; q++) {
            drawQuick(ui, ex, q, quickR[q], hit(quickR[q], mx, my));
            if (dragging && dragZone == QUICK && dragIdx == q) ui.rect(quickR[q][0], quickR[q][1], quickR[q][2], quickR[q][3], Ui.argb(160, 10, 14, 20));
        }

        // podpowiedz miedzy panelami a paskiem szybkiego dostepu (dluzsza od 0.3.4 - po prawej nachodzila na pasek)
        float hy = panelsY + leftH + Math.max(2f, (quickY - panelsY - leftH - 11f) / 2f - 1f);
        ui.textCentered(Lang.t("inv.hint"), vw / 2f, hy, 11f, DIM);
        if (dragging) drawDrag(ui, ex, depot, mx, my);
    }

    /** Przeciagany przedmiot pod kursorem + podswietlenie celu (zielone = mozna, czerwone = nie pasuje). */
    private void drawDrag(Ui ui, Expedition ex, Inventory depot, float mx, float my) {
        Stack st = dragSource(ex, depot);
        if (st == null) return;
        int[] tgt = new int[1];
        InventoryActions.Zone tz = targetAt(mx, my, depot, tgt);
        float[] r = null;
        boolean ok = true;
        if (tz == PACK) { for (int g = 0; g < 18; g++) if (hit(gridR[g], mx, my)) r = gridR[g]; ok = dragZone != QUICK; }
        else if (tz == DEPOT) { r = depotR[tgt[0]]; ok = dragZone != QUICK; }
        else if (tz == QUICK) { r = quickR[tgt[0]]; ok = dragZone != WORN; }
        else if (tz == WORN) { r = wornR[tgt[0]]; ok = dragZone != QUICK && st.type.slot != null && st.type.slot.ordinal() == tgt[0]; }
        if (r != null) ui.rectOutline(r[0] - 2f, r[1] - 2f, r[2] + 4f, r[3] + 4f, 3f, ok ? GOOD : BAD);
        else if (dragZone == QUICK && tgt[0] == -1) ui.textCentered(Lang.t("inv.quick.clear"), mx, my + slot * 0.45f + 4f, 12f, BAD);
        float sz = slot * 0.9f;
        ui.rect(mx - sz / 2f, my - sz / 2f, sz, sz, Ui.argb(170, 22, 28, 38));
        ui.rectOutline(mx - sz / 2f, my - sz / 2f, sz, sz, 1.5f, ORANGE);
        ItemIcons.draw(ui, st, mx - sz / 2f, my - sz / 2f, sz);
    }

    private void smallButton(Ui ui, float[] r, String text, float mx, float my, boolean enabled) {
        boolean hv = enabled && hit(r, mx, my);
        ui.rect(r[0], r[1], r[2], r[3], !enabled ? Ui.argb(70, 60, 66, 78) : hv ? Ui.argb(255, 72, 82, 100) : Ui.argb(255, 46, 55, 70));
        ui.rectOutline(r[0], r[1], r[2], r[3], 1f, hv ? ORANGE : SLOT_EDGE);
        ui.textCentered(text, r[0] + r[2] / 2f, r[1] + (r[3] - 13f) / 2f - 1f, 13f, enabled ? TEXT : DIM);
    }

    private void panel(Ui ui, float x, float y, float w, float h) {
        ui.rect(x, y, w, h, PANEL);
        ui.rectOutline(x, y, w, h, 1.5f, EDGE);
    }

    private void header(Ui ui, float x, float y, float w, String title, boolean pack) {
        ui.rect(x, y, w, 40f, Ui.argb(235, 26, 32, 44));
        ui.rect(x + 12f, y + 8f, 22f, 24f, ORANGE);
        if (pack) {
            ui.rect(x + 16f, y + 6f, 14f, 6f, ORANGE);
            ui.rect(x + 17f, y + 20f, 12f, 8f, Ui.argb(255, 26, 32, 44));
        } else {
            ui.arc(x + 23f, y + 22f, 9f, 5f, 180f, 360f, Ui.argb(255, 26, 32, 44));
        }
        ui.textShadow(title, x + 44f, y + 6f, 24f, TEXT);
    }

    private void tabButton(Ui ui, float[] r, String text, boolean on, float mx, float my) {
        ui.rect(r[0], r[1], r[2], r[3], on ? ORANGE : (hit(r, mx, my) ? Ui.argb(255, 62, 72, 88) : Ui.argb(255, 46, 55, 70)));
        ui.rectOutline(r[0], r[1], r[2], r[3], 1f, on ? ORANGE : SLOT_EDGE);
        ui.textCentered(text, r[0] + r[2] / 2f, r[1] + 6f, 13f, on ? Ui.argb(255, 255, 255, 255) : TEXT);
    }

    private void slotBox(Ui ui, float[] r, boolean selected, boolean hover) {
        ui.rect(r[0], r[1], r[2], r[3], hover ? Ui.argb(255, 34, 42, 56) : SLOT);
        if (selected) {
            float pulse = 0.75f + 0.25f * (float) Math.sin(time * 6f);
            ui.rectOutline(r[0], r[1], r[2], r[3], 3f, Ui.withAlpha(ORANGE, pulse));
        } else {
            ui.rectOutline(r[0], r[1], r[2], r[3], 1.5f, SLOT_EDGE);
        }
    }

    private void quickBadge(Ui ui, Expedition ex, ItemType t, float[] r) {
        for (int q = 0; q < Expedition.QUICK_SLOTS; q++) {
            if (ex.quick[q] == t) {
                ui.rect(r[0] + 3f, r[1] + 3f, 17f, 17f, Ui.argb(230, 40, 48, 64));
                ui.text(String.valueOf(q + 1), r[0] + 7f, r[1] + 4f, 13f, ORANGE);
                return;
            }
        }
    }

    private void drawQuick(Ui ui, Expedition ex, int q, float[] r, boolean hover) {
        slotBox(ui, r, false, hover);
        ui.rect(r[0] + 3f, r[1] + 3f, 17f, 17f, Ui.argb(230, 40, 48, 64));
        ui.text(String.valueOf(q + 1), r[0] + 8f, r[1] + 4f, 13f, TEXT);
        ItemType t = ex.quick[q];
        if (t == null) return;
        int total = ex.pack.count(t);
        Stack st = ex.pack.findLeastCharged(t);
        if (st == null) st = ex.pack.find(t, -1f);
        float ch = st == null ? 0f : st.charge01();
        ItemIcons.draw(ui, t, r[0], r[1], r[2], ch, total > 1 && t.stackable() ? total : (t.hasMeter() ? 0 : total), st == null || st.broken());
        if (total == 0) ui.rect(r[0], r[1], r[2], r[3], Ui.argb(150, 8, 10, 14));
    }

    private void drawWorn(Ui ui, Expedition ex, float mx, float my) {
        // sylwetka + linie laczace
        ui.rect(sil[0], sil[1], sil[2], sil[3], Ui.argb(255, 22, 28, 38));
        ui.rectOutline(sil[0], sil[1], sil[2], sil[3], 1.5f, SLOT_EDGE);
        for (int i = 0; i < 4; i++) {
            float[] a = wornR[LEFT_COL[i].ordinal()], b = wornR[RIGHT_COL[i].ordinal()];
            ui.line(a[0] + a[2], a[1] + a[3] / 2f, sil[0], a[1] + a[3] / 2f, 1.2f, Ui.argb(255, 90, 102, 120));
            ui.line(sil[0] + sil[2], b[1] + b[3] / 2f, b[0], b[1] + b[3] / 2f, 1.2f, Ui.argb(255, 90, 102, 120));
        }
        for (ItemType.Slot sl : ItemType.Slot.values()) {
            float[] r = wornR[sl.ordinal()];
            Stack st = ex.worn[sl.ordinal()];
            ui.text(Lang.t("slot." + sl.name()), r[0], r[1] - 15f, 12f, TEXT);
            slotBox(ui, r, selZone == WORN && selIdx == sl.ordinal(), hit(r, mx, my) && st != null);
            if (st != null) ItemIcons.draw(ui, st, r[0], r[1], r[2]);
            if (dragging && dragZone == WORN && dragIdx == sl.ordinal()) ui.rect(r[0], r[1], r[2], r[3], Ui.argb(160, 10, 14, 20));
        }
    }

    private void drawDepot(Ui ui, Inventory depot, String label, float mx, float my) {
        if (depot == null) return;
        ui.text(label == null ? "" : label, rightX + 16f, panelsY + 46f, 15f, ORANGE);
        for (int k = 0; k < 18; k++) {
            float[] r = depotR[k];
            Stack st = depot.get(k);
            slotBox(ui, r, selZone == DEPOT && selIdx == k, hit(r, mx, my) && st != null);
            if (st != null) ItemIcons.draw(ui, st, r[0], r[1], r[2]);
            boolean filtered = st != null && !Inventory.matches(st, TAB_CATS[tab]);         // filtr kategorii (0.3.4)
            if (filtered || (dragging && dragZone == DEPOT && dragIdx == k)) ui.rect(r[0], r[1], r[2], r[3], Ui.argb(160, 10, 14, 20));
        }
        ui.text(String.format("%.1f kg", depot.weightKg()), rightX + 16f, depotR[17][1] + depotR[17][3] + 10f, 13f, DIM);
    }

    private void detailCard(Ui ui, Expedition ex, Inventory depot, Stack sel, float mx, float my) {
        float x = leftX + 12f, y = detailY, w = leftW - 24f, h = detailH;
        ui.rect(x, y, w, h, Ui.argb(255, 18, 24, 34));
        ui.rectOutline(x, y, w, h, 1.5f, SLOT_EDGE);
        float box = h - 20f;
        ui.rect(x + 10f, y + 10f, box, box, SLOT);
        ui.rectOutline(x + 10f, y + 10f, box, box, 1f, SLOT_EDGE);
        Inventory splitInv = selZone == PACK ? ex.pack : selZone == DEPOT ? depot : null;
        boolean splittable = sel != null && splitInv != null && InventoryActions.canSplit(sel);
        float tx = x + 10f + box + 14f, tw = w - box - 24f - 170f - 28f - (splittable ? 104f : 0f);
        if (sel == null) {
            ui.text(Lang.t("inv.select"), tx, y + 14f, 18f, DIM);
            ui.text(Lang.t("inv.select.hint"), tx, y + 40f, 13f, DIM);
            return;
        }
        ItemIcons.draw(ui, sel, x + 10f, y + 10f, box);
        ui.textShadow(sel.type.nameText(), tx, y + 8f, 22f, TEXT);
        float wkg = sel.weight();
        ui.text(String.format("%.2f kg", wkg), tx, y + 38f, 14f, TEXT);
        if (sel.type.hasMeter()) {
            boolean content = sel.type.chargeType != game.items.ChargeType.NONE;
            String k = content ? "inv.charge" : "inv.durability";
            String val = content && sel.type.maxCharge <= 10f ? Math.round(sel.charge) + "/" + Math.round(sel.type.maxCharge)
                    : Math.round(sel.charge01() * 100f) + "%";
            ui.text(Lang.f(k, val), tx + 70f, y + 38f, 14f, sel.broken() ? BAD : TEXT);
            float bw = Math.min(tw - 70f, 200f);
            ui.rect(tx + 70f, y + 58f, bw, 6f, Ui.argb(255, 60, 66, 76));
            ui.rect(tx + 70f, y + 58f, bw * sel.charge01(), 6f, sel.charge01() > 0.3f ? DIM : BAD);
        }
        if (sel.count > 1) ui.text("x" + sel.count, tx + 70f, y + 38f, 14f, DIM);
        List<String> lines = wrap(ui, sel.type.descText(), tw, 13f);
        for (int i = 0; i < Math.min(3, lines.size()); i++) ui.text(lines.get(i), tx, y + 70f + i * 14f, 12.5f, DIM);

        if (splittable) {
            smallButton(ui, splitR[0], Lang.t("inv.split.half"), mx, my, true);
            smallButton(ui, splitR[1], Lang.t("inv.split.one"), mx, my, true);
        }
        String[] l = buttonLabels(ex, depot, sel);
        for (int b = 0; b < 3; b++) {
            float[] r = btnR[b];
            if (l[b] == null) {
                ui.rect(r[0], r[1], r[2], r[3], Ui.argb(70, 60, 66, 78));
                continue;
            }
            boolean primary = b == 0;
            int bg = primary ? (hit(r, mx, my) ? Ui.argb(255, 255, 165, 60) : ORANGE) : (hit(r, mx, my) ? Ui.argb(255, 72, 82, 100) : Ui.argb(255, 56, 64, 80));
            ui.rect(r[0], r[1], r[2], r[3], bg);
            ui.textCentered(Lang.t(l[b]), r[0] + r[2] / 2f, r[1] + (r[3] - 15f) / 2f, 15f, primary ? Ui.argb(255, 255, 255, 255) : TEXT);
        }
    }

    private static List<String> wrap(Ui ui, String text, float maxW, float size) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String t = line.length() == 0 ? word : line + " " + word;
            if (ui.textWidth(t, size) > maxW && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(t);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }
}
