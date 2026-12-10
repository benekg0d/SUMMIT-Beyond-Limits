package game;

import game.items.ItemType;

import java.util.ArrayList;
import java.util.List;

/**
 * HUD wspinacza (0.2.4, uklad wg makiety): pionowy wysokosciomierz po lewej, kompas na gorze, pogoda + wiatr
 * + GPS po prawej, powiadomienia i panel parametrow zyciowych na dole, sloty zapasow po prawej, informacja o
 * wersji w lewym dolnym rogu. Wszystkie wartosci pochodza z istniejacych systemow gry (Vitals, Weather, Player);
 * uklad liczony jest z rozmiaru ekranu, bez sztywnych wspolrzednych.
 */
public class Hud {

    // paleta
    // paleta z makiet (probkowana z przeslanych obrazow)
    private static final int PANEL = Ui.argb(246, 36, 43, 57);
    private static final int PANEL_EDGE = Ui.argb(255, 62, 70, 88);
    private static final int PANEL_DARK = Ui.argb(246, 27, 33, 46);
    private static final int HEADER = Ui.argb(255, 40, 48, 63);
    private static final int SLOT_BG = Ui.argb(255, 26, 32, 44);
    private static final int SLOT_EDGE = Ui.argb(255, 78, 85, 105);
    private static final int TRACK = Ui.argb(255, 58, 66, 82);
    private static final int TEXT = Ui.argb(255, 236, 242, 248);
    private static final int DIM = Ui.argb(255, 150, 165, 182);
    private static final int GOOD = Ui.argb(255, 110, 215, 130);
    private static final int WARN = Ui.argb(255, 245, 190, 70);
    private static final int BAD = Ui.argb(255, 240, 85, 75);
    private static final int ACCENT = Ui.argb(255, 120, 190, 255);
    private static final int WHITE = Ui.argb(255, 255, 255, 255);
    private static final int ORANGE = Ui.argb(255, 255, 150, 50);

    private static final int MAP_N = 51;
        private static final float MAP_SIZE = 150f;
    private static final float M = 12f;                  // margines ekranu

    private final float[][] mapH = new float[MAP_N + 2][MAP_N + 2];
    private int mapAx = Integer.MIN_VALUE, mapAz = Integer.MIN_VALUE;
    private World mapWorld;

    /** Rodzaje powiadomien (kolory jak na makiecie notice_color). */
    public enum Kind { SUCCESS, WARN, ERROR, INFO }

    private static final class Toast {
        final Kind kind; final String title, body; float life;
        Toast(Kind k, String t, String b, float l) { kind = k; title = t; body = b; life = l; }
    }

    private static final float TOAST_LIFE = 4.2f;
    private final List<Toast> toasts = new ArrayList<>();
    private float time;

    // wskazniki wyprawy (tempo wznoszenia, historia wysokosci, postep trasy)
    private static final int HIST_N = 96;
    private final float[] altHist = new float[HIST_N];
    private int histCount, histHead;
    private float histTimer, prevAlt = Float.NaN, climbRate, progressKm, progressTimer;
    private Vitals.Sickness prevSick = Vitals.Sickness.NONE;
    private Weather.Type prevWeather;
    private float mapCell = 12f;
    private int zoomIdx = 2;
    private static final float[] ZOOM_CELLS = {5f, 8f, 12f, 20f, 36f};
    private float mapBottomY;

    public void toast(String text) { toast(Kind.INFO, text, null); }

    public void toast(Kind kind, String title, String body) {
        toasts.add(new Toast(kind, title, body, TOAST_LIFE));
        if (toasts.size() > 4) toasts.remove(0);
    }

    public void toast(Kind kind, String text) { toast(kind, text, null); }

    public void clearToasts() { toasts.clear(); }

    public void zoomMap(int dir) {
        zoomIdx = Math.max(0, Math.min(ZOOM_CELLS.length - 1, zoomIdx + dir));
        mapCell = ZOOM_CELLS[zoomIdx];
        mapAx = Integer.MIN_VALUE;
    }

    // ============================================================ glowna metoda

    public void draw(Ui ui, Session s, Camera cam, Settings st, float dt, DebugInfo dbg) {
        time += dt;
        Weather w = s.weather;
        Vitals v = s.vitals;
        Player p = s.player;
        float alt = p.getAltitudeMeters();
        float vw = ui.vw(), vh = ui.vh();
        trackExpedition(s, alt, dt);

        // --- uklad wg makiety hud_placement: minimapa (prawy gorny), szybki dostep + pasek stanu (dol, srodek)
        float stripW = Math.max(Math.min(vw * 0.61f, 900f), Math.min(vw - 2f * M, 620f));
        float stripH = 46f, stripY = vh - 8f - stripH;
        float quickW = Math.max(Math.min(vw * 0.28f, 470f), 340f);
        float qSlot = (quickW - 16f - 4f * 6f) / 5f;
        float quickH = 28f + qSlot * 0.82f + 10f, quickY = stripY - 3f - quickH;
        float cw = Math.max(380f, Math.min(Math.min(Math.max(vw * 0.54f, 420f), 700f), vw - 2f * (250f + M + 8f)));
        float cx = (vw - cw) / 2f;
        float climbH = 44f, climbY = quickY - 8f - climbH;
        boolean grip = gripVisible(p, v);
        float gripH = 66f, gripY = climbY - 6f - gripH;

        crosshair(ui);
        altimeter(ui, M, M, 250f, 168f, alt);
        weatherWind(ui, M, M + 168f + 8f, 250f, 124f, w, alt, cam.getYaw());
        minimap(ui, s, cam.getYaw(), vw, alt);
        statStrip(ui, s, w, (vw - stripW) / 2f, stripY, stripW, stripH);
        quickBar(ui, (vw - quickW) / 2f, quickY, quickW, quickH, qSlot, s.exp);
        climbing(ui, cx, climbY, cw, climbH, p, v, w);
        if (grip) gripPanel(ui, cx, gripY, cw, gripH, p, v);
        slideHint(ui, p, v);
        vitals(ui, M, M + 168f + 8f + 124f + 8f, 250f, 50f, v, s.isSheltered() ? s.placeLabel() : null);
        expeditionPanel(ui, vw - M - 176f, mapBottomY + 8f, s);
        channelAndHints(ui, s, vw, vh);
        toasts(ui, dt, vw / 2f, M);
        buildInfo(ui, vh);

        if (st.showDebug) debug(ui, s, dbg);
    }

    /** Tempo wznoszenia, historia wysokosci, postep trasy i automatyczne ostrzezenia. */
    private void trackExpedition(Session s, float alt, float dt) {
        if (Float.isNaN(prevAlt)) { prevAlt = alt; }
        if (dt > 0f) {
            float rate = (alt - prevAlt) / dt * 3600f;
            climbRate += (Math.max(-3000f, Math.min(3000f, rate)) - climbRate) * Math.min(1f, dt * 0.4f);
            prevAlt = alt;
        }
        histTimer += dt;
        if (histTimer >= 4f || histCount == 0) {
            histTimer = 0f;
            altHist[histHead] = alt;
            histHead = (histHead + 1) % HIST_N;
            histCount = Math.min(HIST_N, histCount + 1);
        }
        progressTimer -= dt;
        if (progressTimer <= 0f) {
            progressTimer = 0.5f;
            EverestRegion r = s.world.getGenerator().region();
            float px = s.player.getX(), pz = s.player.getZ(), best = Float.MAX_VALUE;
            int bi = 0;
            for (int i = 0; i < r.sampleCount(); i += 2) {
                float dx = r.sampleX(i) - px, dz = r.sampleZ(i) - pz, d = dx * dx + dz * dz;
                if (d < best) { best = d; bi = i; }
            }
            progressKm = r.sampleArc(bi) * EverestRegion.HSCALE / 1000f;
        }
        Vitals.Sickness sk = s.vitals.sickness();
        if (sk.ordinal() > prevSick.ordinal() && sk != Vitals.Sickness.NONE) {
            toast(sk == Vitals.Sickness.MILD ? Kind.WARN : Kind.ERROR, Lang.t("toast.sick.title"), Lang.t("toast.sick.body"));
        }
        prevSick = sk;
        Weather.Type wt = s.weather.getType();
        if (prevWeather != null && wt != prevWeather) {
            toast(Kind.INFO, Lang.t("toast.weather.title"), Lang.enumText("weather", wt, wt.label));
        }
        prevWeather = wt;
    }

    // ============================================================ elementy

    /** Zaokraglony prostokat (kolory nieprzezroczyste). */
    static void rrect(Ui ui, float x, float y, float w, float h, float r, int color) {
        r = Math.min(r, Math.min(w, h) / 2f);
        ui.rect(x + r, y, w - 2f * r, h, color);
        ui.rect(x, y + r, r, h - 2f * r, color);
        ui.rect(x + w - r, y + r, r, h - 2f * r, color);
        ui.disc(x + r, y + r, r, color);
        ui.disc(x + w - r, y + r, r, color);
        ui.disc(x + r, y + h - r, r, color);
        ui.disc(x + w - r, y + h - r, r, color);
    }

    static void rpanel(Ui ui, float x, float y, float w, float h, float r, int bg, int edge) {
        rrect(ui, x, y, w, h, r, edge);
        rrect(ui, x + 1f, y + 1f, w - 2f, h - 2f, Math.max(1f, r - 1f), bg);
    }

    private void panel(Ui ui, float x, float y, float w, float h) {
        rpanel(ui, x, y, w, h, 7f, PANEL, PANEL_EDGE);
    }

    private void crosshair(Ui ui) {
        float cx = ui.vw() / 2f, cy = ui.vh() / 2f;
        ui.disc(cx, cy, 2.2f, Ui.argb(200, 255, 255, 255));
    }

    private void buildInfo(Ui ui, float vh) {
        String s = "SUMMIT: BEYOND LIMITS  v" + Version.GAME + "  |  build " + Version.build();
        ui.textCentered(s, ui.vw() / 2f, 3f, 10f, Ui.argb(120, 190, 205, 225));
    }

    // ---------------------------------------------------------- kompas

    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private void compass(Ui ui, float yaw) {
        float w = Math.min(Math.max(ui.vw() * 0.46f, 360f), 600f), h = 36f;
        float x = ui.vw() / 2f - w / 2f, y = M;
        panel(ui, x, y, w, h);
        float cx = ui.vw() / 2f;
        float range = 75f;                       // stopni po kazdej stronie
        float pxPerDeg = (w / 2f) / range;

        ui.clipBegin(x + 1f, y, w - 2f, h);
        int start = (int) Math.floor((yaw - range) / 5f) * 5;
        for (int d = start; d <= yaw + range; d += 5) {
            float off = d - yaw;
            float px = cx + off * pxPerDeg;
            float fade = 1f - Math.abs(off) / range;
            if (fade <= 0f) continue;
            int deg = ((d % 360) + 360) % 360;
            boolean major = deg % 15 == 0;
            float th = major ? 10f : 5f;
            ui.rect(px - 0.5f, y + h - th - 2f, 1f, th, Ui.withAlpha(TEXT, fade * (major ? 0.9f : 0.5f)));
            if (deg % 45 == 0) {
                String label = DIRS[deg / 45];
                int col = deg == 0 ? BAD : TEXT;
                ui.textCentered(label, px, y + 3f, 16f, Ui.withAlpha(col, fade));
            } else if (deg % 15 == 0) {
                ui.textCentered(String.valueOf(deg), px, y + 7f, 10f, Ui.withAlpha(DIM, fade));
            }
        }
        ui.clipEnd();
        // znacznik srodka i odczyt
        ui.triangle(cx - 5f, y + h + 8f, cx + 5f, y + h + 8f, cx, y + h, ORANGE);
        int heading = Math.round(((yaw % 360) + 360) % 360) % 360;
        ui.textCentered(String.format("%03d°  %s", heading, DIRS[Math.round(heading / 45f) % 8]),
                cx, y + h + 9f, 13f, TEXT);
    }

    // ---------------------------------------------------------- wysokosciomierz (pionowy)

    private static String fmtInt(int n) {
        String s = String.valueOf(Math.abs(n));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) sb.append(' ');
            sb.append(s.charAt(i));
        }
        return (n < 0 ? "-" : "") + sb;
    }

    private static String km(float km) { return String.format("%.1f km", km).replace('.', ','); }

    private static String rateText(float r) { return (r >= 0 ? "+" : "-") + Math.abs(Math.round(r)) + " m/h"; }

    private static void tabHeader(Ui ui, float x, float y, float w, float h) {
        ui.rect(x, y, w, h, Ui.argb(205, 20, 26, 38));
        ui.triangle(x + w * 0.62f, y, x + w * 0.62f + h * 0.6f, y, x + w * 0.62f, y + h, Ui.argb(205, 20, 26, 38));
    }

    /** Wysokosciomierz wg makiety altimeter.png: naglowek, duzy odczyt, wykres wysokosci, tempo i dystans. */
    private void altimeter(Ui ui, float x, float y, float w, float h, float alt) {
        panel(ui, x, y, w, h);
        rrect(ui, x + 1f, y + 1f, w * 0.72f, 26f, 6f, HEADER);
        // ikona gor
        ui.triangle(x + 8f, y + 21f, x + 20f, y + 6f, x + 32f, y + 21f, TEXT);
        ui.triangle(x + 19f, y + 21f, x + 27f, y + 11f, x + 36f, y + 21f, Ui.argb(255, 200, 210, 222));
        ui.text(Lang.t("hud.alt.title"), x + 42f, y + 5f, 14f, TEXT);
        ui.textCentered(fmtInt(Math.round(alt)) + " m", x + w / 2f, y + 29f, 30f, TEXT);

        float gx = x + 40f, gy = y + 68f, gw = w - 50f, gh = h - 68f - 36f;
        float lo = 2000f, hi = 9000f;
        for (int k = 0; k < 4; k++) {
            float m = 9000f - k * 2000f;
            float ly = gy + (hi - m) / (hi - lo) * gh;
            ui.rect(gx, ly, gw, 1f, Ui.argb(50, 190, 205, 225));
            ui.textRight(fmtInt((int) m), gx - 4f, ly - 6f, 9f, DIM);
        }
        ui.textRight("2000", gx - 4f, gy + gh - 6f, 9f, DIM);
        if (histCount > 1) {
            float step = gw / (HIST_N - 1);
            float x0 = gx + gw - (histCount - 1) * step;
            float prevX = 0, prevY = 0;
            for (int i = 0; i < histCount; i++) {
                int idx = ((histHead - histCount + i) % HIST_N + HIST_N) % HIST_N;
                float vv = Math.max(lo, Math.min(hi, altHist[idx]));
                float px = x0 + i * step, py = gy + (hi - vv) / (hi - lo) * gh;
                ui.rect(px - step * 0.5f, py, step + 0.5f, gy + gh - py, Ui.argb(60, 255, 150, 50));
                if (i > 0) ui.line(prevX, prevY, px, py, 1.8f, ORANGE);
                prevX = px; prevY = py;
            }
            ui.disc(prevX, prevY, 3.5f, Ui.argb(255, 255, 255, 255));
            ui.disc(prevX, prevY, 2f, ORANGE);
        }
        // dolny rzad: tempo i dystans trasy
        float by = y + h - 30f;
        rpanel(ui, x + 6f, by, w - 12f, 24f, 5f, PANEL_DARK, Ui.argb(255, 52, 60, 76));
        arrowUp(ui, x + 17f, by + 12f, DIM);
        ui.text(rateText(climbRate), x + 30f, by + 5f, 13f, TEXT);
        arrowBoth(ui, x + w / 2f + 12f, by + 12f, DIM);
        ui.text(km(progressKm), x + w / 2f + 26f, by + 5f, 13f, TEXT);
    }

    private static void arrowUp(Ui ui, float cx, float cy, int c) {
        ui.rect(cx - 1f, cy - 4f, 2f, 10f, c);
        ui.triangle(cx - 5f, cy - 1f, cx + 5f, cy - 1f, cx, cy - 7f, c);
    }

    private static void arrowBoth(Ui ui, float cx, float cy, int c) {
        ui.rect(cx - 7f, cy - 1f, 14f, 2f, c);
        ui.triangle(cx - 10f, cy, cx - 5f, cy - 4f, cx - 5f, cy + 4f, c);
        ui.triangle(cx + 10f, cy, cx + 5f, cy - 4f, cx + 5f, cy + 4f, c);
    }

    private static void pin(Ui ui, float cx, float cy, int c) {
        ui.disc(cx, cy - 2f, 4.5f, c);
        ui.triangle(cx - 4f, cy, cx + 4f, cy, cx, cy + 7f, c);
        ui.disc(cx, cy - 2f, 1.6f, Ui.argb(255, 20, 26, 38));
    }

    private void weatherWind(Ui ui, float x, float y, float pw, float ph, Weather w, float alt, float yaw) {
        panel(ui, x, y, pw, ph);
        float half = ph / 2f;
        ui.rect(x + 8f, y + half, pw - 16f, 1f, Ui.argb(60, 190, 215, 240));

        // --- pogoda
        weatherIcon(ui, x + 32f, y + half / 2f + 2f, w.getType());
        ui.text(Lang.t("hud.weather"), x + 62f, y + 5f, 10f, DIM);
        ui.textShadow(Lang.enumText("weather", w.getType(), w.getType().label), x + 62f, y + 17f, 17f, TEXT);
        int t = Math.round(w.ambientC(alt));
        int f = Math.round(w.feelsLikeC(alt));
        ui.text(Lang.f("hud.temp", t, f), x + 62f, y + 39f, 12f, f < -15 ? BAD : (f < 0 ? WARN : TEXT));
        float pressure = 1013.25f * (float) Math.exp(-alt / 8434f);
        ui.textRight(Math.round(pressure) + " hPa", x + pw - 10f, y + 6f, 10f, DIM);

        // --- wiatr
        float cx = x + 32f, cy = y + half + half / 2f;
        ui.arc(cx, cy, 18f, 1.5f, 0f, 360f, Ui.argb(110, 255, 255, 255));
        float toBearing = w.getWindFromDeg() + 180f;
        float rel = (float) Math.toRadians(toBearing - yaw);
        float dx = (float) Math.sin(rel), dy = -(float) Math.cos(rel);
        float px = -dy, py = dx;
        float tipX = cx + dx * 14f, tipY = cy + dy * 14f;
        float tailX = cx - dx * 12f, tailY = cy - dy * 12f;
        ui.line(tailX, tailY, tipX, tipY, 2.5f, ACCENT);
        ui.triangle(tipX + dx * 4f, tipY + dy * 4f, tipX - dx * 6f + px * 5f, tipY - dy * 6f + py * 5f,
                tipX - dx * 6f - px * 5f, tipY - dy * 6f - py * 5f, ACCENT);
        ui.text(Lang.t("hud.wind"), x + 62f, y + half + 5f, 10f, DIM);
        float kmh = w.getWindSpeedKmh();
        int col = kmh > 70f ? BAD : (kmh > 40f ? WARN : TEXT);
        ui.textShadow(Math.round(kmh) + " km/h", x + 62f, y + half + 16f, 18f, col);
        int from = Math.round(((w.getWindFromDeg() % 360) + 360) % 360);
        float ex = w.getExposure();
        String exposure = ex < 0.6f ? Lang.t("hud.sheltered") : (ex > 1.2f ? Lang.t("hud.exposed") : "");
        ui.text(Lang.f("hud.wind.from", DIRS[Math.round(from / 45f) % 8], Math.round(w.getWindSpeedMs())) + (exposure.isEmpty() ? "" : "  " + exposure),
                x + 62f, y + half + 40f, 11.5f, DIM);
    }

    private void weatherIcon(Ui ui, float cx, float cy, Weather.Type type) {
        int cloud = Ui.argb(255, 205, 215, 228);
        int dark = Ui.argb(255, 150, 160, 176);
        switch (type) {
            case CLEAR: {
                int sun = Ui.argb(255, 255, 214, 90);
                ui.disc(cx, cy, 8f, sun);
                for (int i = 0; i < 8; i++) {
                    float a = (float) (i * Math.PI / 4);
                    ui.line(cx + (float) Math.cos(a) * 11f, cy + (float) Math.sin(a) * 11f,
                            cx + (float) Math.cos(a) * 16f, cy + (float) Math.sin(a) * 16f, 2f, sun);
                }
                break;
            }
            case PARTLY:
                ui.disc(cx + 6f, cy - 6f, 7f, Ui.argb(255, 255, 214, 90));
                cloudShape(ui, cx - 2f, cy + 3f, cloud);
                break;
            case CLOUDY:
                cloudShape(ui, cx, cy, cloud);
                break;
            case SNOW:
                cloudShape(ui, cx, cy - 4f, dark);
                for (int i = -1; i <= 1; i++) ui.disc(cx + i * 8f, cy + 11f + (i == 0 ? 3f : 0f), 2f, Ui.argb(255, 255, 255, 255));
                break;
            default: // BLIZZARD
                cloudShape(ui, cx, cy - 5f, dark);
                for (int i = -1; i <= 1; i++) ui.line(cx + i * 8f, cy + 7f, cx + i * 8f - 6f, cy + 17f, 2f, Ui.argb(255, 255, 255, 255));
                break;
        }
    }

    private void cloudShape(Ui ui, float cx, float cy, int color) {
        ui.disc(cx - 7f, cy + 2f, 6f, color);
        ui.disc(cx + 1f, cy - 3f, 8f, color);
        ui.disc(cx + 9f, cy + 2f, 6f, color);
        ui.rect(cx - 7f, cy + 2f, 16f, 6f, color);
    }

    // ---------------------------------------------------------- GPS

    private static final int RING_DARK = Ui.argb(255, 28, 33, 40);
    private static final int RING_LIGHT = Ui.argb(255, 112, 114, 116);

    /** Kolowa minimapa wg makiety (hud_placement / map.png): pierscien z N-E-S-W, trasa, przyciski zoomu, panel danych. */
    private void minimap(Ui ui, Session s, float yaw, float vw, float alt) {
        float px = s.player.getX(), pz = s.player.getZ();
        refreshMap(s.world, px, pz);
        float R = Math.max(100f, Math.min(vw * 0.098f, 150f));
        float infoW = 128f, infoH = 118f;
        float infoX = vw - M - infoW;
        float cx = infoX + 14f - R, cy = M + R + 10f;
        float half = (MAP_N - 1) / 2f;
        float cellPx = (2f * R * 0.86f) / (MAP_N - 1) * 1.02f;
        float fracX = (px - mapAx * mapCell) / mapCell, fracZ = (pz - mapAz * mapCell) / mapCell;
        float inner = R * 0.86f;
        mapBottomY = cy + R + 10f;

        ui.disc(cx, cy, R, RING_DARK);
        ui.disc(cx, cy, inner, Ui.argb(255, 20, 28, 38));
        float r2 = (inner - 1f) * (inner - 1f);
        for (int i = 0; i < MAP_N; i++) {
            for (int j = 0; j < MAP_N; j++) {
                float rx = cx + ((i - half) - fracX) * cellPx;
                float ry = cy + ((j - half) - fracZ) * cellPx;
                float mx = rx + cellPx / 2f - cx, my = ry + cellPx / 2f - cy;
                if (mx * mx + my * my > r2) continue;
                float h0 = mapH[i + 1][j + 1];
                float shade = 0.5f + (mapH[i][j] - mapH[i + 2][j + 2]) * 0.012f * (12f / mapCell);
                shade = Math.max(0.25f, Math.min(1.15f, shade + 0.25f));
                ui.rect(rx, ry, cellPx + 0.6f, cellPx + 0.6f, mapColor(h0, shade));
            }
        }
        // pierscien wg makiety: ciemny obrys, jasna linia, pomaranczowe znaczniki
        ui.arc(cx, cy, inner + 1.5f, 4f, 0f, 360f, RING_DARK);
        ui.arc(cx, cy, R * 0.915f, Math.max(2.4f, R * 0.02f), 0f, 360f, RING_LIGHT);
        for (int k = 0; k < 4; k++) {
            float c = 45f + 90f * k;
            ui.arc(cx, cy, R * 0.955f, R * 0.045f, c - 8f, c + 8f, ORANGE);
            ui.arc(cx, cy, R * 0.955f, R * 0.03f, c - 33f, c - 29f, ORANGE);
            ui.arc(cx, cy, R * 0.955f, R * 0.03f, c + 29f, c + 33f, ORANGE);
        }

        float pxPerUnit = cellPx / mapCell;
        // trasa Lukla -> C3 (kropkowana)
        EverestRegion r = s.world.getGenerator().region();
        float last = -999f;
        for (int i = 0; i < r.sampleCount(); i++) {
            float tx = cx + (r.sampleX(i) - px) * pxPerUnit, ty = cy + (r.sampleZ(i) - pz) * pxPerUnit;
            if ((tx - cx) * (tx - cx) + (ty - cy) * (ty - cy) > r2) continue;
            if (r.sampleArc(i) - last < 6f / pxPerUnit) continue;
            last = r.sampleArc(i);
            ui.disc(tx, ty, 1.7f, ORANGE);
        }
        for (EverestRegion.Waypoint wp : r.waypoints()) {
            float tx = cx + (wp.x - px) * pxPerUnit, ty = cy + (wp.z - pz) * pxPerUnit;
            if ((tx - cx) * (tx - cx) + (ty - cy) * (ty - cy) > r2) continue;
            ui.disc(tx, ty, 3.6f, Ui.argb(255, 255, 255, 255));
            ui.disc(tx, ty, 2.4f, ORANGE);
        }
        // slad gracza
        for (float[] t : s.trail) {
            float tx = cx + (t[0] - px) * pxPerUnit, ty = cy + (t[1] - pz) * pxPerUnit;
            if ((tx - cx) * (tx - cx) + (ty - cy) * (ty - cy) < r2) ui.rect(tx - 0.8f, ty - 0.8f, 1.6f, 1.6f, Ui.argb(170, 255, 235, 150));
        }
        // ostatni oboz (przy krawedzi - kierunek)
        float bx = cx + (s.lastCampX - px) * pxPerUnit, by = cy + (s.lastCampZ - pz) * pxPerUnit;
        float bd = (float) Math.hypot(bx - cx, by - cy), lim = inner - 8f;
        if (bd > lim) { bx = cx + (bx - cx) / bd * lim; by = cy + (by - cy) / bd * lim; }
        ui.triangle(bx - 5f, by + 4f, bx + 5f, by + 4f, bx, by - 6f, Ui.argb(255, 255, 255, 255));
        ui.triangle(bx - 3.5f, by + 3f, bx + 3.5f, by + 3f, bx, by - 4f, ORANGE);

        // gracz: stozek widzenia + pomaranczowa strzalka
        float yr = (float) Math.toRadians(yaw);
        float dx = (float) Math.sin(yr), dy = -(float) Math.cos(yr);
        float ax = -dy, ay = dx;
        ui.triangle(cx, cy, cx + dx * 34f + ax * 18f, cy + dy * 34f + ay * 18f, cx + dx * 34f - ax * 18f, cy + dy * 34f - ay * 18f, Ui.argb(50, 255, 255, 255));
        ui.triangle(cx + dx * 10f, cy + dy * 10f, cx - dx * 7f + ax * 7f, cy - dy * 7f + ay * 7f, cx - dx * 7f - ax * 7f, cy - dy * 7f - ay * 7f, Ui.argb(255, 255, 255, 255));
        ui.triangle(cx + dx * 8f, cy + dy * 8f, cx - dx * 5f + ax * 5f, cy - dy * 5f + ay * 5f, cx - dx * 5f - ax * 5f, cy - dy * 5f - ay * 5f, ORANGE);

        // skala
        float scaleKm = niceKm(70f / pxPerUnit * EverestRegion.HSCALE / 1000f);
        float scalePx = scaleKm * 1000f / EverestRegion.HSCALE * pxPerUnit;
        ui.rect(cx - scalePx / 2f, cy + inner - 18f, scalePx, 1.5f, TEXT);
        ui.rect(cx - scalePx / 2f, cy + inner - 22f, 1.5f, 5f, TEXT);
        ui.rect(cx + scalePx / 2f - 1.5f, cy + inner - 22f, 1.5f, 5f, TEXT);
        ui.textCentered(km(scaleKm).replace(",0", "").replace(".0", ""), cx, cy + inner - 36f, 10f, TEXT);

        // N E S W
        String[] dirs = {"N", "E", "S", "W"};
        float br = R * 0.078f;
        for (int k = 0; k < 4; k++) {
            float ang = (float) Math.toRadians(k * 90f - 90f);
            float rr = R * (k % 2 == 0 ? 0.86f : 0.82f);
            float bxk = cx + (float) Math.cos(ang) * rr, byk = cy + (float) Math.sin(ang) * rr;
            if (k == 0) {                                    // wypustka nad literą N
                ui.rect(bxk - br * 0.9f, byk - br - R * 0.05f, br * 1.8f, R * 0.07f, RING_DARK);
                ui.arc(cx, cy, R * 0.99f, 2f, -9f, 9f, ORANGE);
            }
            ui.disc(bxk, byk, br + 1.5f, RING_LIGHT);
            ui.disc(bxk, byk, br, Ui.argb(255, 22, 26, 33));
            ui.textCentered(dirs[k], bxk, byk - br * 0.78f, br * 1.5f, WHITE);
        }

        // przyciski zoomu: + , - , centrowanie
        String[] bl = {"+", "-", ""};
        float[] boff = {-R * 0.58f, -R * 0.2f, R * 0.18f};
        for (int k = 0; k < 3; k++) {
            float by2 = cy + boff[k];
            float bx2 = cx - (float) Math.sqrt(Math.max(0f, R * R - boff[k] * boff[k])) - 6f;
            ui.disc(bx2, by2, 14f, RING_LIGHT);
            ui.disc(bx2, by2, 12.5f, Ui.argb(255, 26, 31, 40));
            if (k < 2) {
                ui.line(bx2 - 6f, by2, bx2 + 6f, by2, 2.6f, WHITE);
                if (k == 0) ui.line(bx2, by2 - 6f, bx2, by2 + 6f, 2.6f, WHITE);
            } else {
                ui.arc(bx2, by2, 6f, 2f, 0f, 360f, WHITE);
                ui.rect(bx2 - 0.9f, by2 - 9f, 1.8f, 18f, WHITE);
                ui.rect(bx2 - 9f, by2 - 0.9f, 18f, 1.8f, WHITE);
                ui.disc(bx2, by2, 1.6f, WHITE);
            }
        }

        // panel danych po prawej
        float iy = cy - infoH / 2f - 2f;
        rpanel(ui, infoX, iy, infoW, infoH, 8f, Ui.argb(255, 33, 39, 50), Ui.argb(255, 58, 65, 80));
        double[] ll = EverestRegion.toLatLon(px, pz);
        float row = infoH / 4f;
        for (int k = 1; k < 4; k++) ui.rect(infoX + 8f, iy + k * row, infoW - 16f, 1f, Ui.argb(255, 56, 63, 78));
        ui.triangle(infoX + 8f, iy + 21f, infoX + 17f, iy + 8f, infoX + 26f, iy + 21f, TEXT);
        ui.text(fmtInt(Math.round(alt)) + " m", infoX + 34f, iy + 6f, 15f, TEXT);
        arrowUp(ui, infoX + 17f, iy + row + 14f, DIM);
        ui.text(rateText(climbRate), infoX + 34f, iy + row + 8f, 11.5f, TEXT);
        arrowBoth(ui, infoX + 17f, iy + 2 * row + 14f, DIM);
        ui.text(km(progressKm), infoX + 34f, iy + 2 * row + 8f, 11.5f, TEXT);
        pin(ui, infoX + 17f, iy + 3 * row + 15f, DIM);
        ui.text(String.format("%.4f° %s", Math.abs(ll[0]), ll[0] >= 0 ? "N" : "S").replace('.', ','), infoX + 34f, iy + 3 * row + 5f, 10f, TEXT);
        ui.text(String.format("%.4f° %s", Math.abs(ll[1]), ll[1] >= 0 ? "E" : "W").replace('.', ','), infoX + 34f, iy + 3 * row + 17f, 10f, TEXT);
    }

    private static float niceKm(float raw) {
        float[] steps = {0.1f, 0.2f, 0.5f, 1f, 2f, 2.5f, 5f, 10f};
        float best = steps[0];
        for (float s : steps) if (s <= raw) best = s;
        return best;
    }

    static int mapColor(float h, float shade) {
        float r, g, b;
        // caly teren pokryty sniegiem/lodem: zimne odcienie, ciemniejszy blekit w dolinach i lodospadach
        if (h < 6f)        { r = 0.36f; g = 0.52f; b = 0.28f; }          // doliny: zielen
        else if (h < 40f)  { r = 0.52f; g = 0.50f; b = 0.34f; }          // grunt i kamienie
        else if (h < 74f)  { r = 0.55f; g = 0.54f; b = 0.50f; }          // skaly nad granica lasu
        else if (h < 90f)  { r = 0.70f; g = 0.78f; b = 0.88f; }
        else if (h < 105f) { r = 0.78f; g = 0.87f; b = 0.97f; }
        else if (h < 30f)  { r = 0.62f; g = 0.74f; b = 0.88f; }
        else if (h < 70f)  { r = 0.70f; g = 0.82f; b = 0.94f; }
        else if (h < 105f) { r = 0.78f; g = 0.87f; b = 0.97f; }
        else if (h < 180f) { r = 0.88f; g = 0.93f; b = 0.99f; }
        else               { r = 0.97f; g = 0.98f; b = 1.00f; }
        // poziomice co 20 jednostek
        if ((h % 20f) < 1.6f) { r *= 0.8f; g *= 0.8f; b *= 0.8f; }
        r = Math.min(1f, r * shade);
        g = Math.min(1f, g * shade);
        b = Math.min(1f, b * shade);
        return Ui.argb(255, (int) (r * 255), (int) (g * 255), (int) (b * 255));
    }

    private void refreshMap(World world, float px, float pz) {
        int ax = (int) Math.floor(px / mapCell), az = (int) Math.floor(pz / mapCell);
        if (ax == mapAx && az == mapAz && world == mapWorld) return;
        mapAx = ax;
        mapAz = az;
        mapWorld = world;
        WorldGenerator gen = world.getGenerator();
        int half = (MAP_N - 1) / 2;
        for (int i = 0; i < MAP_N + 2; i++) {
            for (int j = 0; j < MAP_N + 2; j++) {
                float wx = (ax + (i - 1) - half) * mapCell;
                float wz = (az + (j - 1) - half) * mapCell;
                mapH[i][j] = gen.heightAt(wx, wz);
            }
        }
    }

    // ---------------------------------------------------------- parametry zyciowe (dol, srodek)

    /** Dolny panel: miejsce, aklimatyzacja, choroba i sila rak (reszta parametrow jest w gornym pasku). */
    private void vitals(Ui ui, float x, float y, float w, float h, Vitals v, String place) {
        panel(ui, x, y, w, h);
        String title = Lang.t("hud.vitals");
        ui.text(title, x + 12f, y + 6f, 11f, DIM);
        float acc = v.getAcclimatization();
        Vitals.Sickness sick = v.sickness();
        String accText = Lang.f("hud.acclimatization", Math.round(acc * 100f));
        if (place != null) {
            // 0.3.4: nazwa miejsca miesci sie miedzy tytulem a aklimatyzacja (dluzsze teksty, np. po rosyjsku, nachodzily)
            float rightW = ui.textWidth(accText, 11f)
                    + (sick != Vitals.Sickness.NONE ? 12f + ui.textWidth(Lang.enumText("sick", sick, sick.name()), 11f) : 0f);
            float l = x + 12f + ui.textWidth(title, 11f) + 10f, r = x + w - 12f - rightW - 10f;
            String pl = place;
            while (pl.length() > 1 && ui.textWidth(pl, 12f) > r - l) pl = pl.substring(0, pl.length() - 1);
            if (!pl.equals(place)) pl = pl.length() > 1 ? pl.substring(0, pl.length() - 1) + "…" : "";
            float pw = ui.textWidth(pl, 12f);
            if (!pl.isEmpty() && r - l > 16f) ui.textCentered(pl, Math.max(l + pw / 2f, Math.min(r - pw / 2f, x + w / 2f)), y + 5f, 12f, GOOD);
        }
        if (sick != Vitals.Sickness.NONE) {
            int sc = sick == Vitals.Sickness.MILD ? WARN : BAD;
            float a = sick == Vitals.Sickness.MILD ? 1f : 0.65f + 0.35f * (float) Math.sin(time * 6f);
            String st = Lang.enumText("sick", sick, sick.name());
            ui.textRight(st, x + w - 12f, y + 6f, 11f, Ui.withAlpha(sc, a));
            ui.textRight(accText, x + w - 24f - ui.textWidth(st, 11f), y + 6f, 11f, DIM);
        } else {
            ui.textRight(accText, x + w - 12f, y + 6f, 11f, DIM);
        }
        float arms = v.getArms();
        cell(ui, x + 12f, y + 22f, w - 24f, Lang.t("hud.arms"), arms / 100f, Math.round(arms) + "%",
                arms > 50f ? GOOD : (arms > ClimbingSystem.ARMS_WARN ? WARN : BAD), arms < ClimbingSystem.ARMS_WARN);
    }

    // ---------------------------------------------------------- gorny pasek stanu (makieta 0.3.1)

    private static final String[] STAT_KEYS = {"stat.condition", "stat.temp", "stat.oxygen", "stat.hydration", "stat.hunger", "stat.stamina"};
    private static final String[] STAT_ICON = {"stat_condition", "stat_temp", "stat_oxygen", "stat_hydration", "stat_hunger", "stat_stamina"};
    private static final float[] STAT_W = {247f, 177f, 177f, 177f, 183f, 194f};          // proporcje z player_stats.png
    private static final int[] STAT_COL = {Ui.argb(255, 6, 198, 12), Ui.argb(255, 235, 235, 240), Ui.argb(255, 0, 170, 242),
            Ui.argb(255, 0, 170, 242), Ui.argb(255, 255, 131, 0), Ui.argb(255, 136, 42, 226)};

    private void statStrip(Ui ui, Session s, Weather w, float x0, float y, float stripW, float h) {
        Vitals v = s.vitals;
        float alt = s.player.getAltitudeMeters();
        float gapX = 3f, total = 0f;
        for (float f : STAT_W) total += f;
        float unit = (stripW - 5f * gapX) / total;
        float cond = v.condition();
        float[] fr = {cond / 100f, 0f, v.getOxygen() / 100f, v.getHydration() / 100f, v.getCaloriesPct() / 100f, v.getStamina() / 100f};
        float tc = v.getBodyTemp();
        boolean[] crit = {cond < 30f, tc < 34.5f || tc > 39f, v.getOxygen() < 30f, v.getHydration() < 8f, v.getCaloriesPct() < 4f, v.isExhausted()};
        boolean[] warn = {cond < 55f, false, v.getOxygen() < 55f, v.getHydration() < 25f, v.getCaloriesPct() < 20f, v.getStamina() < 25f};
        float x = x0;
        for (int i = 0; i < 6; i++) {
            float cw = STAT_W[i] * unit;
            int col = crit[i] ? BAD : (warn[i] ? WARN : STAT_COL[i]);
            float a = crit[i] ? 0.6f + 0.4f * (float) Math.sin(time * 9f) : 1f;
            rpanel(ui, x, y, cw, h, 6f, PANEL, crit[i] ? Ui.withAlpha(BAD, a) : Ui.argb(255, 44, 51, 64));
            float isz = h - 6f;
            Texture ic = UiAssets.get(STAT_ICON[i]);
            if (ic != null) ui.image(ic, x + 7f, y + (h - isz * 0.86f) / 2f, isz * 43f / 52f, isz * 0.86f, Ui.argb(255, 255, 255, 255));
            float tx = x + 7f + isz * 0.83f + 8f, bw = cw - (tx - x) - 8f;
            float ls = 11.5f;
            String label = Lang.t(STAT_KEYS[i]);
            while (ls > 8f && ui.textWidth(label, ls) > bw) ls -= 0.5f;
            ui.text(label, tx, y + 4f, ls, TEXT);
            if (i == 1) {
                ui.text(Math.round(w.feelsLikeC(alt)) + " °C", tx, y + h * 0.42f, 17f, Ui.withAlpha(tc < 34.5f || tc > 38.5f ? BAD : TEXT, a));
            } else {
                float bh = 11f, by = y + h - bh - 9f;
                rrect(ui, tx, by, bw, bh, 3f, TRACK);
                float fw = bw * Math.max(0f, Math.min(1f, fr[i]));
                if (fw > 1f) rrect(ui, tx, by, fw, bh, 3f, Ui.withAlpha(col, a));
            }
            x += cw + gapX;
        }
    }

    private int lowIsBad(float f, float bad, float warn) {
        return f < bad ? BAD : (f < warn ? WARN : GOOD);
    }

    private void cell(Ui ui, float x, float y, float w, String label, float frac, String value, int color, boolean blink) {
        frac = Math.max(0f, Math.min(1f, frac));
        float a = blink ? 0.55f + 0.45f * (float) Math.sin(time * 9f) : 1f;
        ui.text(label, x, y, 13f, TEXT);
        ui.textRight(value, x + w, y, 13f, blink ? Ui.withAlpha(color, a) : TEXT);
        float by = y + 19f, bh = 11f;
        ui.rect(x, by, w, bh, Ui.argb(130, 255, 255, 255));
        ui.rect(x + 1f, by + 1f, w - 2f, bh - 2f, Ui.argb(205, 12, 18, 26));
        ui.rect(x + 1f, by + 1f, (w - 2f) * frac, bh - 2f, Ui.withAlpha(color, a));
    }

    // ---------------------------------------------------------- status wspinaczki (pasek)

    private void climbing(Ui ui, float x, float y, float pw, float ph, Player p, Vitals v, Weather w) {
        panel(ui, x, y, pw, ph);

        Player.ClimbState st = p.getState();
        int col;
        switch (st) {
            case CLIMBING: case STEEP: case DESCENDING: case STUMBLING: col = WARN; break;
            case EXHAUSTED: case FALLING: case BLOCKED: case SLIDING: col = BAD; break;
            case RESTING: col = ACCENT; break;
            default: col = GOOD;
        }
        ui.text(Lang.t("hud.climb"), x + 12f, y + 4f, 10f, DIM);
        ui.textShadow(Lang.enumText("climb", st, st.label), x + 12f, y + 16f, 20f, col);

        // ryzyko
        int risk = 0;
        if (p.getSlopeTan() > 0.95f) risk++;
        if (p.getSlopeTan() > 1.8f) risk++;
        if (w.getWindSpeedMs() > 14f) risk++;
        if (v.getStamina() < 25f) risk++;
        if (v.getOxygen() < 45f) risk++;
        if (p.getSurface() == SurfaceType.ICE && p.getSlopeTan() > 0.45f) risk++;
        if (v.getArms() < 25f || p.getSlip().getMeter() > 0.5f) risk++;
        String rl = Lang.t(risk <= 1 ? "hud.risk.low" : (risk == 2 ? "hud.risk.mid" : "hud.risk.high"));
        int rc = risk <= 1 ? GOOD : (risk == 2 ? WARN : BAD);
        float rx = x + pw * 0.46f;
        ui.text(Lang.t("hud.risk"), rx, y + 4f, 10f, DIM);
        ui.text(rl, rx, y + 17f, 15f, rc);
        for (int i = 0; i < 4; i++) {
            ui.rect(rx + 84f + i * 14f, y + 21f, 10f, 8f, i < Math.min(4, risk + 1) ? rc : Ui.argb(80, 255, 255, 255));
        }

        // nachylenie (ikona zbocza) i predkosc
        float ix = x + pw - 118f, iy = y + ph - 10f;
        float deg = Math.min(80f, p.getSlopeDegrees());
        float len = 30f;
        float ex = ix + (float) Math.cos(Math.toRadians(deg)) * len;
        float ey = iy - (float) Math.sin(Math.toRadians(deg)) * len;
        ui.line(ix, iy, ix + len, iy, 1.5f, Ui.argb(140, 255, 255, 255));
        ui.line(ix, iy, ex, ey, 3f, col);
        ui.textRight(Math.round(p.getSlopeDegrees()) + "°", x + pw - 12f, y + 4f, 15f, TEXT);
        ui.textRight(String.format("v %.1f m/s", p.getSpeed()), x + pw - 12f, y + 24f, 12f, DIM);
    }

    // ---------------------------------------------------------- chwyty, rece, rownowaga (0.2.3)

    private boolean gripVisible(Player p, Vitals v) {
        return p.getSlopeTan() > 0.45f || p.getSlip().isSliding() || p.getSlip().getMeter() > 0.05f
                || v.getArms() < 99f || Math.abs(p.getBalance().getSwayRight()) > 0.15f
                || p.getClimbing().isActive() || p.isBracing();
    }

    private int qualityColor(float q) {
        return q > 0.6f ? GOOD : (q > 0.3f ? WARN : (q > 0.001f ? BAD : Ui.argb(255, 70, 78, 90)));
    }

    private void gripPanel(Ui ui, float x, float y, float pw, float ph, Player p, Vitals v) {
        panel(ui, x, y, pw, ph);
        SurfaceType sf = p.getSurface();
        ClimbingSystem cl = p.getClimbing();
        SlipSystem sl = p.getSlip();
        BalanceSystem bl = p.getBalance();

        // wiersz 1: podloze i przyczepnosc / podparcie
        ui.text(Lang.enumText("surface", sf, sf.label), x + 12f, y + 4f, 15f, sf.uiColor);
        String right = cl.isActive() ? Lang.f("hud.support", Math.round(cl.getSupport() * 100f))
                                     : Lang.f("hud.traction", Math.round(sf.traction * 100f));
        ui.textRight(right, x + pw - 12f, y + 6f, 12f, cl.isActive() ? qualityColor(cl.getSupport()) : DIM);

        // wiersz 2: rece | rownowaga | slizg
        float col2 = x + pw * 0.36f, col3 = x + pw * 0.68f;
        float arms = v.getArms();
        int ac = arms > 50f ? GOOD : (arms > ClimbingSystem.ARMS_WARN ? WARN : BAD);
        boolean blink = arms < ClimbingSystem.ARMS_WARN && ((int) (time * 3f) % 2 == 0);
        ui.text(Lang.t("hud.hands"), x + 12f, y + 30f, 11f, DIM);
        float bx = x + 56f, bw = pw * 0.36f - 56f - 74f;
        ui.rect(bx, y + 32f, bw, 8f, Ui.argb(70, 255, 255, 255));
        ui.rect(bx + 1f, y + 33f, (bw - 2f) * Math.max(0f, Math.min(1f, arms / 100f)), 6f, blink ? Ui.argb(255, 255, 255, 255) : ac);
        ui.text(Math.round(arms) + (cl.isResting() ? " " + Lang.t("hud.rest") : (cl.getArmDrain() > 0.05f ? " -" + String.format("%.1f", cl.getArmDrain()) + "/s" : "")),
                bx + bw + 6f, y + 30f, 11f, cl.isResting() ? GOOD : DIM);

        ui.text(Lang.t("hud.balance"), col2, y + 30f, 11f, DIM);
        float gx = col2 + 50f, gw = pw * 0.32f - 56f - 10f;
        ui.rect(gx, y + 32f, gw, 8f, Ui.argb(70, 255, 255, 255));
        float mark = gx + gw * 0.5f + Math.max(-1f, Math.min(1f, bl.getSwayRight() / Math.max(0.25f, bl.getLimit()))) * gw * 0.5f;
        float bal = bl.getBalance01();
        ui.rect(gx + gw * 0.5f - 1f, y + 31f, 2f, 10f, Ui.argb(140, 255, 255, 255));
        ui.rect(mark - 3f, y + 31f, 6f, 10f, bal > 0.5f ? GOOD : (bal > 0.2f ? WARN : BAD));

        ui.text(Lang.t("hud.slip"), col3, y + 30f, 11f, DIM);
        float sx = col3 + 44f, sw = pw * 0.32f - 100f, m = Math.max(0f, Math.min(1f, sl.getMeter()));
        ui.rect(sx, y + 32f, sw, 8f, Ui.argb(70, 255, 255, 255));
        ui.rect(sx + 1f, y + 33f, (sw - 2f) * m, 6f, m < 0.4f ? GOOD : (m < 0.75f ? WARN : BAD));

        // chwyty: LR PR / LN PN (kolor = jakosc)
        float cx = x + pw - 64f, cy = y + 50f;
        boolean act = cl.isActive();
        for (int i = 0; i < 4; i++) {
            float dx = (i % 2 == 0 ? 0f : 18f), dy = (i < 2 ? 0f : 0f);
            int c = act ? qualityColor(cl.getContact(i)) : Ui.argb(255, 70, 78, 90);
            ui.disc(cx + dx + (i >= 2 ? 40f : 0f), cy + dy, 5.5f, c);
        }
        ui.text(Lang.t("hud.hands.short"), cx - 28f, cy - 6f, 9f, DIM);
        ui.text(Lang.t("hud.feet.short"), cx + 12f + 18f + 0f, cy - 17f, 9f, DIM);
    }

    /** Duza podpowiedz na srodku ekranu podczas poslizgu i przy wyczerpanych rekach. */
    private void slideHint(Ui ui, Player p, Vitals v) {
        SlipSystem sl = p.getSlip();
        float cy = ui.vh() * 0.58f;
        if (sl.isSliding()) {
            if (sl.isArresting()) {
                ui.textCentered(Lang.t("hud.hint.arrest"), ui.vw() / 2f, cy, 26f, WARN);
            } else if (v.getArms() <= 3f) {
                ui.textCentered(Lang.t("hud.hint.exhausted"), ui.vw() / 2f, cy, 24f, BAD);
            } else if ((int) (time * 4f) % 2 == 0) {
                ui.textCentered(Lang.t("hud.hint.slip"), ui.vw() / 2f, cy, 26f, BAD);
            }
        } else if (v.isArmsExhausted() && p.getClimbing().isActive() && (int) (time * 2f) % 2 == 0) {
            ui.textCentered(Lang.t("hud.hint.hands"), ui.vw() / 2f, cy, 20f, BAD);
        }
    }

    // ---------------------------------------------------------- sloty wyposazenia (prawy dolny rog)

    /** 4 sloty jak na makiecie: woda [Q] i jedzenie [F] to istniejace zapasy gry; sloty 3-4 sa puste (brak takiego wyposazenia). */
    private void slots(Ui ui, float x, float vh, Vitals v) {
        float size = 56f, gap = 8f;
        float y0 = vh - M - 4 * size - 3 * gap;
        for (int i = 0; i < 4; i++) {
            float y = y0 + i * (size + gap);
            boolean used = i < 2;
            ui.rect(x, y, size, size, used ? PANEL : Ui.argb(70, 7, 13, 22));
            ui.rectOutline(x, y, size, size, 1f, used ? PANEL_EDGE : Ui.argb(45, 170, 205, 240));
            if (!used) continue;
            int count = i == 0 ? v.getWaterSips() : v.getFoodBars();
            int max = i == 0 ? Vitals.MAX_SIPS : Vitals.MAX_FOOD;
            int tint = count <= 0 ? BAD : TEXT;
            float cx = x + size / 2f, cy = y + size / 2f - 5f;
            if (i == 0) {                                   // kropla
                int c = count <= 0 ? BAD : Ui.argb(255, 90, 200, 235);
                ui.triangle(cx, cy - 13f, cx - 8f, cy + 2f, cx + 8f, cy + 2f, c);
                ui.disc(cx, cy + 4f, 8f, c);
            } else {                                        // batonik
                int c = count <= 0 ? BAD : Ui.argb(255, 255, 170, 80);
                ui.rect(cx - 12f, cy - 6f, 24f, 14f, c);
                ui.rect(cx - 12f, cy - 6f, 5f, 14f, Ui.argb(120, 255, 255, 255));
                ui.rect(cx + 3f, cy - 6f, 2f, 14f, Ui.argb(90, 0, 0, 0));
            }
            ui.text(i == 0 ? "Q" : "F", x + 5f, y + 3f, 12f, DIM);
            ui.textRight(count + "/" + max, x + size - 5f, y + size - 17f, 13f, tint);
        }
    }

    /** Szybki dostep 1-5 (makieta player_quick_slots): panel z naglowkiem nad paskiem stanu. */
    private void quickBar(Ui ui, float x, float y, float w, float h, float slot, Expedition ex) {
        rpanel(ui, x, y, w, h, 7f, PANEL_DARK, PANEL_EDGE);
        ui.rect(x + 1f, y + 25f, w - 2f, 1f, Ui.argb(255, 44, 51, 66));
        rrect(ui, x + 1f, y + 1f, w * 0.62f, 24f, 6f, HEADER);
        ui.triangle(x + 17f, y + 3f, x + 8f, y + 14f, x + 14f, y + 14f, ORANGE);
        ui.triangle(x + 11f, y + 21f, x + 20f, y + 10f, x + 14f, y + 10f, ORANGE);
        ui.text(Lang.t("hud.quick"), x + 28f, y + 4f, 13f, TEXT);
        float sh = slot * 0.82f, gap = 6f, sy = y + 28f;
        for (int i = 0; i < Expedition.QUICK_SLOTS; i++) {
            float sx = x + 8f + i * (slot + gap);
            ItemType t = ex.quick[i];
            boolean used = t != null;
            rpanel(ui, sx, sy, slot, sh, 6f, SLOT_BG, SLOT_EDGE);
            if (used) {
                int total = ex.pack.count(t);
                Stack st = ex.pack.findLeastCharged(t);
                if (st == null) st = ex.pack.find(t, -1f);
                float ch = st == null ? 0f : st.charge01();
                float isz = Math.min(slot, sh);
                ItemIcons.draw(ui, t, sx + (slot - isz) / 2f, sy + (sh - isz) / 2f, isz, ch, t.stackable() ? total : (t.hasMeter() ? 0 : total), st == null || st.broken());
                if (total == 0) ui.rect(sx, sy, slot, sh, Ui.argb(150, 8, 10, 14));
            }
            rrect(ui, sx + 3f, sy + 3f, 15f, 15f, 4f, Ui.argb(255, 58, 66, 84));
            ui.textCentered(String.valueOf(i + 1), sx + 10.5f, sy + 3.5f, 12f, TEXT);
        }
    }

    /** Tlen z butli, paliwo i ciezar plecaka (0.3.1). */
    private void expeditionPanel(Ui ui, float x, float y, Session s) {
        Expedition ex = s.exp;
        float w = 170f, h = 62f;
        panel(ui, x, y, w, h);
        Stack bottle = ex.pack.findLeastCharged(ItemType.OXYGEN_BOTTLE);
        float o2 = ex.pack.totalCharge(ItemType.OXYGEN_BOTTLE);
        String o2t = ex.o2On ? Lang.f("hud.o2.on", ex.o2Flow, Math.round(bottle == null ? 0f : bottle.charge))
                : (o2 > 0f ? Lang.t("hud.o2.off") : Lang.t("hud.o2.none"));
        ui.text(o2t, x + 8f, y + 5f, 11f, ex.o2On ? ACCENT : DIM);
        float fuel = ex.pack.totalCharge(ItemType.FUEL);
        ui.text(Lang.f("hud.fuel", Math.round(fuel)), x + 8f, y + 22f, 11f, fuel < 15f && ex.pack.count(ItemType.FUEL) > 0 ? WARN : DIM);
        float kg = ex.pack.weightKg(), cap = ex.capacityKg();
        ui.text(String.format("%.1f / %.0f kg", kg, cap), x + 8f, y + 39f, 11f, kg > cap ? BAD : (kg > cap * 0.8f ? WARN : DIM));
    }

    /** Pasek czynnosci (kuchenka, namiot) i podpowiedzi klawiszy w obozie. */
    private void channelAndHints(Ui ui, Session s, float vw, float vh) {
        Expedition ex = s.exp;
        float cx = vw / 2f, y = vh * 0.60f;
        if (ex.channelActive()) {
            float bw = 240f;
            panel(ui, cx - bw / 2f - 10f, y - 8f, bw + 20f, 46f);
            ui.textCentered(Lang.t(ex.channelLabelKey()), cx, y - 3f, 13f, TEXT);
            ui.rect(cx - bw / 2f, y + 18f, bw, 9f, Ui.argb(255, 40, 46, 58));
            ui.rect(cx - bw / 2f, y + 18f, bw * ex.channelProgress(), 9f, ORANGE);
            return;
        }
        String[] lab = new String[1];
        Inventory d = ex.activeDepot(s, lab);
        if (d != null) {
            ui.textCentered(Lang.f("hud.hint.depot", lab[0]), cx, y, 13f, Ui.argb(230, 255, 255, 255));
            if (ex.nearestTent(s.player.getX(), s.player.getZ(), 3.5f) != null) ui.textCentered(Lang.t("hud.hint.packtent"), cx, y + 17f, 12f, DIM);
        }
    }

    // ---------------------------------------------------------- powiadomienia

    private void toasts(Ui ui, float dt, float cx, float topY) {
        for (int i = toasts.size() - 1; i >= 0; i--) {
            Toast t = toasts.get(i);
            t.life -= dt;
            if (t.life <= 0f) toasts.remove(i);
        }
        float y = topY;
        for (Toast t : toasts) {
            float a = Math.min(1f, t.life / 0.6f) * Math.min(1f, (TOAST_LIFE - t.life) / 0.2f + 0.15f);
            int col;
            switch (t.kind) {
                case SUCCESS: col = Ui.argb(255, 50, 190, 70); break;
                case WARN: col = Ui.argb(255, 245, 150, 30); break;
                case ERROR: col = Ui.argb(255, 235, 60, 50); break;
                default: col = Ui.argb(255, 30, 150, 240);
            }
            boolean two = t.body != null && !t.body.isEmpty();
            float tw = Math.max(260f, Math.min(430f, Math.max(ui.textWidth(t.title, 15f), two ? ui.textWidth(t.body, 12.5f) : 0f) + 100f));
            float th = two ? 58f : 42f;
            float x = cx - tw / 2f;
            ui.rect(x - 3f, y - 3f, tw + 6f, th + 6f, Ui.withAlpha(col, a * 0.18f));
            ui.rect(x, y, tw, th, Ui.argb(Math.round(240 * a), 33, 38, 50));
            ui.rect(x, y, 5f, th, Ui.withAlpha(col, a));
            ui.rectGradientH(x + 5f, y, 90f, th, Ui.withAlpha(col, a * 0.28f), Ui.argb(0, 0, 0, 0));
            float ix = x + 26f, iy = y + th / 2f;
            ui.disc(ix, iy, 12f, Ui.withAlpha(col, a));
            int white = Ui.argb(Math.round(255 * a), 255, 255, 255), dark = Ui.argb(Math.round(255 * a), 22, 26, 36);
            switch (t.kind) {
                case SUCCESS:
                    ui.line(ix - 5.5f, iy, ix - 1.5f, iy + 4.5f, 2.6f, dark);
                    ui.line(ix - 1.5f, iy + 4.5f, ix + 6f, iy - 4.5f, 2.6f, dark);
                    break;
                case INFO:
                    ui.disc(ix, iy - 5.5f, 1.9f, dark);
                    ui.rect(ix - 1.6f, iy - 2f, 3.2f, 9f, dark);
                    break;
                default:
                    ui.rect(ix - 1.6f, iy - 7f, 3.2f, 9f, dark);
                    ui.disc(ix, iy + 6f, 1.9f, dark);
            }
            ui.text(t.title, x + 48f, y + (two ? 7f : 11f), 15f, white);
            if (two) ui.text(t.body, x + 48f, y + 30f, 12.5f, Ui.argb(Math.round(215 * a), 205, 213, 224));
            ui.line(x + tw - 20f, y + 10f, x + tw - 12f, y + 18f, 1.6f, Ui.argb(Math.round(160 * a), 220, 226, 235));
            ui.line(x + tw - 12f, y + 10f, x + tw - 20f, y + 18f, 1.6f, Ui.argb(Math.round(160 * a), 220, 226, 235));
            y += th + 8f;
        }
    }

    private void debug(Ui ui, Session s, DebugInfo d) {
        float x = 276f, y = 14f, w = 340f, line = 17f;
        Player p = s.player;
        Weather wt = s.weather;
        String[] rows = {
            String.format("FPS %d   1%% low %d", Math.round(d.fps), Math.round(d.fps1Low)),
            String.format("klatka %.2f ms   p99 %.2f   max %.2f", d.frameAvgMs, d.frameP99Ms, d.frameMaxMs),
            String.format("chunki %d (rysowane %d)   wierzch. %.2f M  ~%d MB", d.chunks, d.chunksDrawn, d.vertices / 1e6, d.vramMb),
            String.format("XYZ %.1f  %.1f  %.1f", p.getX(), p.getY(), p.getZ()),
            String.format("wys. %d m   nachylenie %d°   %s", Math.round(p.getAltitudeMeters()), Math.round(p.getSlopeDegrees()), p.getState().label),
            "seed " + s.seed + "   generator " + Version.WORLD_GEN + "   v" + Version.GAME,
            String.format("wiatr %.1f m/s (ekspoz. x%.2f)  z %d°  podmuch %.2f", wt.getWindSpeedMs(), wt.getExposure(),
                    Math.round(wt.getWindFromDeg()), wt.getGust()),
            String.format("podłoże %s  poślizg %.2f  równow. %.2f", p.getSurface().label, p.getSlip().getMeter(), p.getBalance().getBalance01()),
            String.format("chwyty %.2f (%d/4)  ręce %.0f/%.0f  poślizgów %d  potknięć %d", p.getClimbing().getSupport(), p.getClimbing().goodContacts(),
                    s.vitals.getArms(), s.vitals.getArmsMax(), p.getSlideCount(), p.getStumbleCount()),
            String.format("%s, zmiana za %.0f s", wt.getType().label, wt.getTimeLeft()),
            d.avalanches > 0
                ? String.format("cząstki %d   lawiny %d (głowa %.0f m, %.0f m/s)", d.particles, d.avalanches, d.avDist, d.avSpeed)
                : String.format("cząstki %d   lawiny 0", d.particles),
            "GPU: " + d.gpu
        };
        panel(ui, x, y, w, rows.length * line + 12f);
        for (int i = 0; i < rows.length; i++) {
            ui.text(rows[i], x + 8f, y + 6f + i * line, 12f, i == 0 ? TEXT : (i >= rows.length - 1 ? DIM : TEXT));
        }
    }

    /** Ekran zemdlenia. */
    public void collapse(Ui ui, String reason, float alpha) {
        ui.textCentered(Lang.t("hud.collapse"), ui.vw() / 2f, ui.vh() / 2f - 40f, 46f, Ui.withAlpha(BAD, alpha));
        ui.textCentered(Lang.f("hud.collapse.sub", reason), ui.vw() / 2f, ui.vh() / 2f + 16f, 18f, Ui.withAlpha(TEXT, alpha));
    }
}
