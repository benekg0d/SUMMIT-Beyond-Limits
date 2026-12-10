package game;

import static org.lwjgl.glfw.GLFW.*;

/** Pelnoekranowa mapa regionu Khumbu (makieta map_eq.png): zakladki, teren, trasa z etykietami, zoom. */
public final class MapScreen {
    private static final int PANEL = Ui.argb(235, 18, 24, 36);
    private static final int EDGE = Ui.argb(140, 130, 145, 165);
    private static final int TEXT = Ui.argb(255, 236, 242, 248);
    private static final int DIM = Ui.argb(255, 150, 165, 182);
    private static final int ORANGE = Ui.argb(255, 255, 140, 20);
    private static final int WHITE = Ui.argb(255, 255, 255, 255);

    private static final String[] TAB_KEYS = {"map.tab.map", "map.tab.goals", "map.tab.missions", "map.tab.camps", "map.tab.points", "map.tab.filters"};

    // teren (cache)
    private static final int GW = 150;
    private World cachedWorld;
    private int gh;
    private int[] terrain;
    private float minX, minZ, spanX, spanZ;

    private int tab;
    private int zoom = 1;
    private boolean fRoute = true, fTrail = true, fLabels = true;

    // uklad (co klatke)
    private float wx, wy, ww, wh, mx, my, mw, mh, ppu, cenX, cenZ;
    private final float[][] tabR = new float[6][4];
    private final float[][] btnR = new float[3][4];          // +, -, centruj
    private final float[] closeR = new float[4];
    private final float[][] filtR = new float[3][4];

    public void open() { tab = 0; zoom = 1; }

    private static void set(float[] r, float x, float y, float w, float h) { r[0] = x; r[1] = y; r[2] = w; r[3] = h; }
    private static boolean hit(float[] r, float x, float y) { return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]; }

    // ------------------------------------------------------------ teren

    private void buildTerrain(World world) {
        EverestRegion r = world.getGenerator().region();
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, z0 = Float.MAX_VALUE, z1 = -Float.MAX_VALUE;
        for (EverestRegion.Waypoint w : r.waypoints()) {
            x0 = Math.min(x0, w.x); x1 = Math.max(x1, w.x); z0 = Math.min(z0, w.z); z1 = Math.max(z1, w.z);
        }
        float padX = Math.max(60f, (x1 - x0) * 0.16f), padZ = Math.max(60f, (z1 - z0) * 0.16f);
        float pad = Math.max(padX, padZ);
        minX = x0 - pad; minZ = z0 - pad; spanX = (x1 - x0) + 2 * pad; spanZ = (z1 - z0) + 2 * pad;
        float aspect = 1.4f;                                  // ~ proporcje okna mapy
        if (spanX < spanZ * aspect) { float nx = spanZ * aspect; minX -= (nx - spanX) / 2f; spanX = nx; }
        else if (spanZ < spanX / aspect) { float nz = spanX / aspect; minZ -= (nz - spanZ) / 2f; spanZ = nz; }
        gh = Math.max(40, Math.round(GW * spanZ / spanX));
        terrain = new int[GW * gh];
        WorldGenerator gen = world.getGenerator();
        float[][] h = new float[GW + 2][gh + 2];
        for (int i = 0; i < GW + 2; i++)
            for (int j = 0; j < gh + 2; j++)
                h[i][j] = gen.heightAt(minX + (i - 1 + 0.5f) / GW * spanX, minZ + (j - 1 + 0.5f) / gh * spanZ);
        float cell = spanX / GW;
        for (int i = 0; i < GW; i++) {
            for (int j = 0; j < gh; j++) {
                float shade = 0.95f + (h[i][j] - h[i + 2][j + 2]) * 0.55f / Math.max(1f, cell);
                shade = Math.max(0.55f, Math.min(1.3f, shade));
                terrain[j * GW + i] = palette(WorldGenerator.altitudeMeters(h[i + 1][j + 1]), shade);
            }
        }
        cachedWorld = world;
    }

    /** Paleta mapy: zielone doliny, ciemne skaly, jasne szczyty (jak na makiecie). */
    private static int palette(float altM, float shade) {
        float[][] st = {{2400f, 0.18f, 0.32f, 0.22f}, {3600f, 0.27f, 0.40f, 0.25f}, {4600f, 0.33f, 0.38f, 0.31f},
                {5400f, 0.24f, 0.32f, 0.42f}, {6400f, 0.40f, 0.50f, 0.63f}, {7800f, 0.80f, 0.87f, 0.95f}};
        float r, g, b;
        if (altM <= st[0][0]) { r = st[0][1]; g = st[0][2]; b = st[0][3]; }
        else if (altM >= st[st.length - 1][0]) { r = st[st.length - 1][1]; g = st[st.length - 1][2]; b = st[st.length - 1][3]; }
        else {
            int k = 0;
            while (altM > st[k + 1][0]) k++;
            float t = (altM - st[k][0]) / (st[k + 1][0] - st[k][0]);
            r = st[k][1] + (st[k + 1][1] - st[k][1]) * t; g = st[k][2] + (st[k + 1][2] - st[k][2]) * t; b = st[k][3] + (st[k + 1][3] - st[k][3]) * t;
        }
        return Ui.argb(255, Math.min(255, (int) (r * shade * 255)), Math.min(255, (int) (g * shade * 255)), Math.min(255, (int) (b * shade * 255)));
    }

    // ------------------------------------------------------------ aktualizacja

    /** Zwraca true, gdy mapa ma sie zamknac. */
    public boolean update(Input in, float cx, float cy, float vw, float vh, Session s) {
        layout(vw, vh, s);
        if (in.wasPressed(GLFW_KEY_ESCAPE) || in.wasPressed(GLFW_KEY_M)) return true;
        if (in.wasPressed(GLFW_KEY_EQUAL) || in.wasPressed(GLFW_KEY_KP_ADD)) zoom = Math.min(4, zoom + 1);
        if (in.wasPressed(GLFW_KEY_MINUS) || in.wasPressed(GLFW_KEY_KP_SUBTRACT)) zoom = Math.max(1, zoom - 1);
        if (!in.mouseClicked(GLFW_MOUSE_BUTTON_LEFT)) return false;
        if (hit(closeR, cx, cy)) return true;
        for (int i = 0; i < 6; i++) if (hit(tabR[i], cx, cy)) tab = i;
        if (hit(btnR[0], cx, cy)) zoom = Math.min(4, zoom + 1);
        if (hit(btnR[1], cx, cy)) zoom = Math.max(1, zoom - 1);
        if (hit(btnR[2], cx, cy)) zoom = 1;
        if (tab == 5) {
            if (hit(filtR[0], cx, cy)) fRoute = !fRoute;
            if (hit(filtR[1], cx, cy)) fTrail = !fTrail;
            if (hit(filtR[2], cx, cy)) fLabels = !fLabels;
        }
        return false;
    }

    private void layout(float vw, float vh, Session s) {
        if (cachedWorld != s.world) buildTerrain(s.world);
        ww = Math.min(vw - 40f, 1000f);
        wh = Math.min(vh - 40f, 680f);
        wx = (vw - ww) / 2f;
        wy = (vh - wh) / 2f;
        set(closeR, wx + ww - 44f, wy + 6f, 36f, 34f);
        float sbW = 150f;
        for (int i = 0; i < 6; i++) set(tabR[i], wx + 14f, wy + 60f + i * 52f, sbW - 14f, 46f);
        mx = wx + sbW + 4f; my = wy + 54f; mw = ww - sbW - 4f - 12f; mh = wh - 54f - 12f;
        float base = Math.min(mw / spanX, mh / spanZ);
        ppu = base * zoom;
        if (zoom == 1) {
            cenX = minX + spanX / 2f; cenZ = minZ + spanZ / 2f;
        } else {
            float hw = mw / ppu / 2f, hh = mh / ppu / 2f;
            cenX = clamp(s.player.getX(), minX + hw, minX + spanX - hw);
            cenZ = clamp(s.player.getZ(), minZ + hh, minZ + spanZ - hh);
            if (hw * 2 > spanX) cenX = minX + spanX / 2f;
            if (hh * 2 > spanZ) cenZ = minZ + spanZ / 2f;
        }
        for (int k = 0; k < 3; k++) set(btnR[k], mx + mw - 48f, my + 12f + k * 48f + (k == 2 ? 6f : 0f), 38f, 38f);
        for (int k = 0; k < 3; k++) set(filtR[k], mx + 14f, my + mh - 150f + k * 42f, 210f, 34f);
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
    private float sx(float x) { return mx + mw / 2f + (x - cenX) * ppu; }
    private float sy(float z) { return my + mh / 2f + (z - cenZ) * ppu; }

    // ------------------------------------------------------------ rysowanie

    public void draw(Ui ui, Session s, float yaw, float cx, float cy) {
        float vw = ui.vw(), vh = ui.vh();
        layout(vw, vh, s);
        ui.rect(0f, 0f, vw, vh, Ui.argb(170, 4, 8, 14));
        ui.rect(wx, wy, ww, wh, PANEL);
        ui.rectOutline(wx, wy, ww, wh, 1.5f, EDGE);

        // naglowek
        ui.rect(wx, wy, ww, 48f, Ui.argb(255, 22, 29, 42));
        mapIcon(ui, wx + 14f, wy + 9f);
        ui.text(Lang.t("map.title"), wx + 58f, wy + 10f, 24f, TEXT);
        float cxm = closeR[0] + closeR[2] / 2f, cym = closeR[1] + closeR[3] / 2f;
        ui.line(cxm - 7f, cym - 7f, cxm + 7f, cym + 7f, 2.2f, hit(closeR, cx, cy) ? ORANGE : TEXT);
        ui.line(cxm + 7f, cym - 7f, cxm - 7f, cym + 7f, 2.2f, hit(closeR, cx, cy) ? ORANGE : TEXT);

        // zakladki
        ui.rect(wx + 6f, wy + 54f, 158f, wh - 66f, Ui.argb(235, 22, 29, 42));
        for (int i = 0; i < 6; i++) {
            float[] r = tabR[i];
            boolean sel = i == tab, hov = hit(r, cx, cy);
            if (sel) ui.rect(r[0], r[1], r[2], r[3], ORANGE);
            else if (hov) ui.rect(r[0], r[1], r[2], r[3], Ui.argb(255, 40, 48, 64));
            int c = sel ? WHITE : TEXT;
            tabIcon(ui, i, r[0] + 22f, r[1] + r[3] / 2f, c);
            ui.text(Lang.t(TAB_KEYS[i]), r[0] + 44f, r[1] + 13f, 18f, c);
            if (i < 5 && !sel) ui.rect(r[0], r[1] + r[3] + 3f, r[2], 1f, Ui.argb(50, 190, 205, 225));
        }

        // teren
        ui.clipBegin(mx, my, mw, mh);
        ui.rect(mx, my, mw, mh, Ui.argb(255, 20, 28, 38));
        float cwid = spanX / GW * ppu, chei = spanZ / gh * ppu;
        for (int i = 0; i < GW; i++) {
            float px = sx(minX + (float) i / GW * spanX);
            if (px + cwid < mx || px > mx + mw) continue;
            for (int j = 0; j < gh; j++) {
                float py = sy(minZ + (float) j / gh * spanZ);
                if (py + chei < my || py > my + mh) continue;
                ui.rect(px, py, cwid + 0.7f, chei + 0.7f, terrain[j * GW + i]);
            }
        }
        EverestRegion r = s.world.getGenerator().region();
        EverestRegion.Waypoint[] wps = r.waypoints();
        float px0 = s.player.getX(), pz0 = s.player.getZ();

        // trasa
        if (fRoute && tab != 3 && tab != 4) {
            float lastArc = -1e9f;
            float minGap = 7f / ppu;
            for (int i = 0; i < r.sampleCount(); i++) {
                if (r.sampleArc(i) - lastArc < minGap) continue;
                lastArc = r.sampleArc(i);
                ui.disc(sx(r.sampleX(i)), sy(r.sampleZ(i)), 2.6f, Ui.argb(255, 255, 160, 40));
            }
        }
        // slad gracza
        if (fTrail && tab != 3 && tab != 4) {
            for (float[] t : s.trail) ui.rect(sx(t[0]) - 1f, sy(t[1]) - 1f, 2f, 2f, Ui.argb(150, 255, 240, 160));
        }

        // cel (zakladka Cele): najblizszy nieodwiedzony punkt trasy
        EverestRegion.Waypoint goal = null;
        if (tab == 1) goal = nextGoal(r, px0, pz0);

        // znaczniki
        placed.clear();
        for (EverestRegion.Waypoint w : wps) {
            if (w.kind == EverestRegion.Kind.TRAIL) continue;
            float x = sx(w.x), y = sy(w.z);
            placed.add(new float[]{x - 11f, y - 11f, 22f, 22f});
        }
        for (EverestRegion.Waypoint w : wps) {
            boolean named = w.kind != EverestRegion.Kind.TRAIL;
            boolean show = named && (tab == 0 || tab == 2 || tab == 5 || (tab == 3 && w.kind == EverestRegion.Kind.CAMP)
                    || (tab == 4 && w.kind == EverestRegion.Kind.VILLAGE) || (tab == 1 && w == goal));
            if (!show) continue;
            float x = sx(w.x), y = sy(w.z);
            if (x < mx || x > mx + mw || y < my || y > my + mh) continue;
            boolean camp = w.kind == EverestRegion.Kind.CAMP;
            if (camp) tentMarker(ui, x, y, 1f); else { ui.disc(x, y, 7f, WHITE); ui.disc(x, y, 4.6f, ORANGE); }
            if (fLabels || w == goal) label(ui, x, y, w);
        }
        // namioty gracza
        if (tab == 0 || tab == 3 || tab == 5) {
            for (Expedition.Tent t : s.exp.tents) tentMarker(ui, sx(t.x), sy(t.z), 0.75f);
        }
        // gracz
        float px = sx(px0), py = sy(pz0);
        float yr = (float) Math.toRadians(yaw);
        float dx = (float) Math.sin(yr), dy = -(float) Math.cos(yr), ax = -dy, ay = dx;
        ui.triangle(px + dx * 14f, py + dy * 14f, px - dx * 10f + ax * 10f, py - dy * 10f + ay * 10f, px - dx * 10f - ax * 10f, py - dy * 10f - ay * 10f, WHITE);
        ui.triangle(px + dx * 11f, py + dy * 11f, px - dx * 7f + ax * 7f, py - dy * 7f + ay * 7f, px - dx * 7f - ax * 7f, py - dy * 7f - ay * 7f, ORANGE);
        ui.clipEnd();
        ui.rectOutline(mx, my, mw, mh, 1.5f, EDGE);

        // przyciski zoomu
        String[] bl = {"+", "-", null};
        for (int k = 0; k < 3; k++) {
            float[] b = btnR[k];
            ui.rect(b[0], b[1], b[2], b[3], hit(b, cx, cy) ? Ui.argb(240, 50, 60, 80) : Ui.argb(235, 22, 29, 42));
            ui.rectOutline(b[0], b[1], b[2], b[3], 1f, EDGE);
            float bx = b[0] + b[2] / 2f, by = b[1] + b[3] / 2f;
            if (bl[k] != null) { ui.line(bx - 7f, by, bx + 7f, by, 2.4f, TEXT); if (k == 0) ui.line(bx, by - 7f, bx, by + 7f, 2.4f, TEXT); }
            else { ui.arc(bx, by, 8f, 2f, 0f, 360f, TEXT); ui.rect(bx - 1f, by - 12f, 2f, 24f, TEXT); ui.rect(bx - 12f, by - 1f, 24f, 2f, TEXT); }
        }
        // skala
        float km = 5f;
        float scPx = km * 1000f / EverestRegion.HSCALE * ppu;
        while (scPx > 190f && km > 0.5f) { km /= 2f; scPx /= 2f; }
        while (scPx < 70f) { km *= 2f; scPx *= 2f; }
        float sbx = mx + mw - 18f - Math.max(scPx, 90f), sby = my + mh - 16f - 34f;
        ui.rect(sbx - 10f, sby, Math.max(scPx, 90f) + 20f, 34f, Ui.argb(225, 22, 29, 42));
        ui.rect(sbx, sby + 26f, scPx, 2f, TEXT);
        ui.rect(sbx, sby + 21f, 2f, 7f, TEXT);
        ui.rect(sbx + scPx - 2f, sby + 21f, 2f, 7f, TEXT);
        ui.textCentered(String.format("%s km", km == Math.floor(km) ? String.valueOf((int) km) : String.valueOf(km)).replace('.', ','), sbx + scPx / 2f, sby + 3f, 15f, TEXT);

        // panele zakladek
        if (tab == 1) goalCard(ui, s, goal);
        if (tab == 2) infoCard(ui, Lang.t("map.tab.missions"), Lang.t("map.missions.none"));
        if (tab == 5) filters(ui, cx, cy);
    }

    private EverestRegion.Waypoint nextGoal(EverestRegion r, float px, float pz) {
        // najblizszy punkt trasy -> pierwsza nazwana lokalizacja dalej niz gracz
        float best = Float.MAX_VALUE; int bi = 0;
        for (int i = 0; i < r.sampleCount(); i += 2) {
            float dx = r.sampleX(i) - px, dz = r.sampleZ(i) - pz, d = dx * dx + dz * dz;
            if (d < best) { best = d; bi = i; }
        }
        float arc = r.sampleArc(bi);
        for (EverestRegion.Waypoint w : r.waypoints()) {
            if (w.kind == EverestRegion.Kind.TRAIL) continue;
            float wa = arcOf(r, w);
            if (wa > arc + 8f) return w;
        }
        return r.waypoints()[r.waypoints().length - 1];
    }

    private static float arcOf(EverestRegion r, EverestRegion.Waypoint w) {
        float best = Float.MAX_VALUE; int bi = 0;
        for (int i = 0; i < r.sampleCount(); i++) {
            float dx = r.sampleX(i) - w.x, dz = r.sampleZ(i) - w.z, d = dx * dx + dz * dz;
            if (d < best) { best = d; bi = i; }
        }
        return r.sampleArc(bi);
    }

    private void goalCard(Ui ui, Session s, EverestRegion.Waypoint g) {
        if (g == null) return;
        float dist = (float) Math.hypot(g.x - s.player.getX(), g.z - s.player.getZ()) * EverestRegion.HSCALE / 1000f;
        float dAlt = g.altM - s.player.getAltitudeMeters();
        infoCard(ui, Lang.t("map.goal.next"), Lang.opt("map.pt." + g.key, g.key) + " - " + Math.round(g.altM) + " m\n"
                + String.format("%.1f km  |  %+d m", dist, Math.round(dAlt)).replace('.', ','));
    }

    private void infoCard(Ui ui, String title, String body) {
        float x = mx + 14f, y = my + 14f, w = 300f;
        String[] lines = body.split("\n");
        float h = 40f + lines.length * 22f;
        ui.rect(x, y, w, h, Ui.argb(235, 22, 29, 42));
        ui.rectOutline(x, y, w, h, 1f, EDGE);
        ui.rect(x, y, 4f, h, ORANGE);
        ui.text(title, x + 14f, y + 8f, 15f, ORANGE);
        for (int i = 0; i < lines.length; i++) ui.text(lines[i], x + 14f, y + 32f + i * 22f, 15f, TEXT);
    }

    private void filters(Ui ui, float cx, float cy) {
        boolean[] on = {fRoute, fTrail, fLabels};
        String[] keys = {"map.f.route", "map.f.trail", "map.f.labels"};
        for (int k = 0; k < 3; k++) {
            float[] r = filtR[k];
            ui.rect(r[0], r[1], r[2], r[3], hit(r, cx, cy) ? Ui.argb(240, 50, 60, 80) : Ui.argb(235, 22, 29, 42));
            ui.rectOutline(r[0], r[1], r[2], r[3], 1f, EDGE);
            ui.rect(r[0] + 8f, r[1] + 8f, 18f, 18f, on[k] ? ORANGE : Ui.argb(255, 40, 48, 64));
            if (on[k]) { ui.line(r[0] + 11f, r[1] + 17f, r[0] + 16f, r[1] + 23f, 2.4f, WHITE); ui.line(r[0] + 16f, r[1] + 23f, r[0] + 24f, r[1] + 11f, 2.4f, WHITE); }
            ui.text(Lang.t(keys[k]), r[0] + 36f, r[1] + 8f, 16f, TEXT);
        }
    }

    private final java.util.List<float[]> placed = new java.util.ArrayList<>();

    /** Etykieta w pierwszym wolnym miejscu wokol znacznika (bez nakladania); gdy brak miejsca - pomijana. */
    private void label(Ui ui, float x, float y, EverestRegion.Waypoint w) {
        String name = Lang.opt("map.pt." + w.key, w.key);
        String alt = Math.round(w.altM) + " m";
        float tw = Math.max(ui.textWidth(name, 15f), ui.textWidth(alt, 13f)) + 14f, th = 38f;
        float[][] cand = {{12f, -th / 2f}, {-12f - tw, -th / 2f}, {12f, -th - 6f}, {-12f - tw, -th - 6f}, {12f, 8f}, {-12f - tw, 8f}};
        for (float[] c : cand) {
            float lx = x + c[0], ly = y + c[1];
            boolean free = lx >= mx && lx + tw <= mx + mw && ly >= my && ly + th <= my + mh;
            for (float[] p : placed) if (free && lx < p[0] + p[2] && lx + tw > p[0] && ly < p[1] + p[3] && ly + th > p[1]) free = false;
            if (!free) continue;
            placed.add(new float[]{lx, ly, tw, th});
            ui.rect(lx, ly, tw, th, Ui.argb(215, 18, 24, 34));
            ui.rectOutline(lx, ly, tw, th, 1f, Ui.argb(90, 150, 165, 185));
            ui.text(name, lx + 7f, ly + 3f, 15f, TEXT);
            ui.text(alt, lx + 7f, ly + 20f, 13f, DIM);
            return;
        }
    }

    private void tentMarker(Ui ui, float x, float y, float k) {
        ui.disc(x, y, 13f * k, Ui.argb(255, 255, 255, 255));
        ui.disc(x, y, 11f * k, ORANGE);
        ui.triangle(x - 7f * k, y + 5f * k, x + 7f * k, y + 5f * k, x, y - 7f * k, WHITE);
        ui.triangle(x - 2.2f * k, y + 5f * k, x + 2.2f * k, y + 5f * k, x, y - 1f * k, ORANGE);
    }

    private void mapIcon(Ui ui, float x, float y) {
        ui.rect(x, y + 3f, 30f, 26f, WHITE);
        ui.rect(x + 8f, y + 3f, 2.5f, 26f, Ui.argb(255, 22, 29, 42));
        ui.rect(x + 19f, y + 3f, 2.5f, 26f, Ui.argb(255, 22, 29, 42));
    }

    private void tabIcon(Ui ui, int i, float cx, float cy, int c) {
        switch (i) {
            case 0: ui.arc(cx, cy, 8f, 2f, 0f, 360f, c); ui.disc(cx, cy, 3f, c); break;
            case 1: ui.disc(cx, cy - 2f, 6f, c); ui.triangle(cx - 6f, cy, cx + 6f, cy, cx, cy + 10f, c); break;
            case 2: ui.rect(cx - 9f, cy - 8f, 18f, 16f, c); ui.rect(cx - 1f, cy - 8f, 2f, 16f, Ui.argb(255, 30, 36, 50)); break;
            case 3: ui.triangle(cx - 10f, cy + 8f, cx + 10f, cy + 8f, cx, cy - 9f, c); break;
            case 4: ui.disc(cx, cy - 3f, 6f, c); ui.triangle(cx - 5f, cy, cx + 5f, cy, cx, cy + 9f, c); break;
            default: ui.rect(cx - 9f, cy - 6f, 18f, 2f, c); ui.rect(cx - 9f, cy + 4f, 18f, 2f, c); ui.disc(cx - 3f, cy - 5f, 3f, c); ui.disc(cx + 4f, cy + 5f, 3f, c);
        }
    }
}
